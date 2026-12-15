package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.Clock
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.diagnostics.AppInfo
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.diagnostics.ReportData
import tomatorivera.syt.launcher.diagnostics.buildReport

/** State of the Settings screen. It decides nothing: it shows the log's state and forwards the user's actions. */
class SettingsViewModel(
    private val log: DiagnosticLog,
    private val appInfo: AppInfo,
    private val reportDirectory: File,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    var verbose by mutableStateOf(log.isVerbose)
        private set

    var hasUnseenCrash by mutableStateOf(log.hasUnseenCrash)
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
        viewModelScope.launch {
            val full = includeFullLog
            report = withContext(ioDispatcher) {
                val text = buildReport(
                    ReportData(
                        appInfo = appInfo,
                        verbose = log.isVerbose,
                        lastCrash = log.readLastCrash(),
                        logLines = if (full) log.readAllLines() else log.readLastLines(REPORT_LINES),
                        fullLog = full,
                    ),
                )
                log.markCrashesSeen()
                text
            }
            hasUnseenCrash = false
            generatingReport = false
        }
    }

    fun onReportCopied(text: String) {
        log.info(LogComponent.Settings, "Report copied (${text.length} characters)")
    }

    /** Saves the report as a `.txt` in the cache and hands the file to [onReady]. */
    fun shareReport(text: String, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val file = withContext(ioDispatcher) { writeReportFile(text) } ?: return@launch
            log.info(LogComponent.Settings, "Report shared (${text.length} characters)")
            onReady(file)
        }
    }

    fun clearLog() {
        viewModelScope.launch {
            withContext(ioDispatcher) { log.clear() }
            report = null
            hasUnseenCrash = false
            log.info(LogComponent.Settings, "Log cleared")
        }
    }

    private fun writeReportFile(text: String): File? =
        try {
            reportDirectory.mkdirs()
            File(reportDirectory, "syt-reporte-${FILE_TIME.format(clock.instant().atZone(clock.zone))}.txt")
                .also { it.writeText(text) }
        } catch (e: java.io.IOException) {
            log.error(LogComponent.Settings, "Could not write the report file", e)
            null
        }

    private companion object {
        const val REPORT_LINES = 500
        val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
    }
}
