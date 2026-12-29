package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.diagnostics.AppInfo
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.diagnostics.NotificationListenerStatus
import tomatorivera.syt.launcher.diagnostics.ReportData
import tomatorivera.syt.launcher.diagnostics.ReportFiles
import tomatorivera.syt.launcher.diagnostics.buildReport
import tomatorivera.syt.launcher.diagnostics.summarize
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.UndoWindow

/** State of the Settings screen. It decides nothing: it shows the log's state and forwards the user's actions. */
class SettingsViewModel(
    private val log: DiagnosticLog,
    private val appInfo: AppInfo,
    private val reportFiles: ReportFiles,
    private val restrictionsFlow: Flow<Restrictions>,
    private val alarms: AlarmScheduler,
    private val pendingChanges: Flow<List<PendingChange>>,
    private val undoWindows: Flow<List<UndoWindow>>,
    private val essentialApps: EssentialApps,
    private val isControlServiceEnabled: () -> Boolean,
    private val isIgnoringBatteryOptimizations: () -> Boolean,
    private val isHomeScreen: () -> Boolean,
    notificationLevels: Flow<Map<Target.App, NotificationLevel>>,
    private val readNotices: (Map<Target.App, NotificationLevel>) -> List<Notice>,
    private val notificationListener: () -> NotificationListenerStatus,
    private val doNotDisturbActive: () -> Boolean,
    private val chromeAddressBarRead: () -> Boolean?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    // Empty until they are read, off the main thread.
    private var levels = emptyMap<Target.App, NotificationLevel>()

    /** What the user has to attend to; read again each time Settings comes back to the foreground. */
    var notices by mutableStateOf(readNotices(levels))
        private set

    init {
        viewModelScope.launch {
            notificationLevels.collect {
                levels = it
                notices = readNotices(it)
            }
        }
    }

    var homeScreen by mutableStateOf(isHomeScreen())
        private set

    fun refreshPlatformState() {
        notices = readNotices(levels)
        homeScreen = isHomeScreen()
    }

    var verbose by mutableStateOf(log.isVerbose)
        private set

    var includeFullLog by mutableStateOf(false)
        private set

    var generatingReport by mutableStateOf(false)
        private set

    /** The last generated report, or null if none is being shown. */
    var report by mutableStateOf<String?>(null)
        private set

    fun onVerboseChange(enabled: Boolean) {
        log.isVerbose = enabled
        verbose = enabled
        log.info(LogComponent.Settings, "Verbose mode ${if (enabled) "enabled" else "disabled"}")
    }

    fun onIncludeFullLogChange(enabled: Boolean) {
        includeFullLog = enabled
    }

    fun generateReport() {
        if (generatingReport) return
        generatingReport = true
        report = null
        message = null
        viewModelScope.launch {
            val full = includeFullLog
            val restrictions = restrictionsFlow.first()
            val summary = summarize(restrictions.rules)
            val pending = pendingChanges.first()
            val undoable = undoWindows.first().count { it.isOpenAt(alarms.now()) }
            val nextReevaluation = alarms.nextReevaluation(restrictions, pending)
            val serviceActive = isControlServiceEnabled()
            val essentials = withContext(ioDispatcher) { essentialApps.refresh() }
            report = withContext(ioDispatcher) {
                val text = buildReport(
                    ReportData(
                        appInfo = appInfo,
                        verbose = log.isVerbose,
                        controlServiceActive = serviceActive,
                        exactAlarmsAllowed = alarms.canScheduleExactAlarms,
                        batteryOptimizationIgnored = isIgnoringBatteryOptimizations(),
                        doNotDisturbActive = doNotDisturbActive(),
                        nextReevaluation = nextReevaluation,
                        rules = summary,
                        domainTargets = restrictions.domains.size,
                        chromeAddressBarRead = chromeAddressBarRead(),
                        manualBlockEnds = restrictions.manualBlocks.map { it.end },
                        pendingChangeDues = pending.map { LocalDateTime.ofInstant(it.dueAt, ZoneId.systemDefault()) },
                        undoableChangeCount = undoable,
                        reasonPromptCount = restrictions.reasonPrompts.size,
                        minReasonLength = restrictions.minReasonLength,
                        notificationListener = notificationListener(),
                        notificationLevels = restrictions.notificationLevels.values.groupingBy { it }.eachCount(),
                        essentialPackages = essentials.filterIsInstance<Target.App>().map { it.packageName }.toSet(),
                        lastCrash = log.readLastCrash(),
                        logLines = if (full) log.readAllLines() else log.readLastLines(REPORT_LINES),
                        fullLog = full,
                    ),
                )
                log.markCrashesSeen()
                text
            }
            notices = notices - Notice.Crash
            generatingReport = false
        }
    }

    /** A short message for the user about the last copy or share attempt, or null. */
    var message by mutableStateOf<Int?>(null)
        private set

    private val shareFiles = Channel<File>(Channel.BUFFERED)

    /** Report files ready to be shared. Each one is delivered once, to whichever Activity is collecting. */
    val shareRequests = shareFiles.receiveAsFlow()

    /** Whether [text] fits on the clipboard; if not, tells the user to use Share instead. */
    fun canCopy(text: String): Boolean {
        val fits = text.length <= MAX_CLIPBOARD_CHARACTERS
        message = if (fits) null else R.string.settings_report_copy_too_big
        return fits
    }

    fun onReportCopied(text: String) {
        log.info(LogComponent.Settings, "Report copied (${text.length} characters)")
    }

    fun onCopyFailed(error: RuntimeException) {
        log.error(LogComponent.Settings, "Could not copy the report", error)
        message = R.string.settings_report_copy_failed
    }

    /** Saves the report as a `.txt` in the cache and queues it in [shareRequests]. */
    fun shareReport(text: String) {
        message = null
        viewModelScope.launch {
            val file = withContext(ioDispatcher) { writeReportFile(text) }
            if (file == null) {
                message = R.string.settings_report_share_failed
                return@launch
            }
            shareFiles.send(file)
        }
    }

    fun onReportShared(file: File) {
        log.info(LogComponent.Settings, "Report shared (${file.length()} bytes)")
    }

    fun onShareFailed(error: Exception) {
        log.error(LogComponent.Settings, "Could not share the report", error)
        message = R.string.settings_report_share_failed
    }

    fun onSettingsOpenFailed(error: ActivityNotFoundException) {
        log.error(LogComponent.Settings, "Could not open an Android settings screen", error)
        message = R.string.settings_open_failed
    }

    fun clearLog() {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                log.clear()
                reportFiles.deleteAll()
            }
            report = null
            message = null
            notices = notices - Notice.Crash
            log.info(LogComponent.Settings, "Log cleared")
        }
    }

    private fun writeReportFile(text: String): File? =
        try {
            reportFiles.write(text)
        } catch (e: IOException) {
            log.error(LogComponent.Settings, "Could not write the report file", e)
            null
        }

    private companion object {
        const val REPORT_LINES = 500

        // The clipboard goes through Binder, whose transactions are limited to about 1 MB (2 bytes per character).
        const val MAX_CLIPBOARD_CHARACTERS = 100_000
    }
}
