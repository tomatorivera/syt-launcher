package tomatorivera.syt.launcher

import android.app.Application
import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import tomatorivera.syt.launcher.data.AppIconCache
import tomatorivera.syt.launcher.data.AppListCache
import tomatorivera.syt.launcher.data.readAppIcon
import tomatorivera.syt.launcher.data.BlockedAttemptRepository
import tomatorivera.syt.launcher.data.FavoriteRepository
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.LauncherInstalledApps
import tomatorivera.syt.launcher.data.ManualBlockRepository
import tomatorivera.syt.launcher.data.NotificationRepository
import tomatorivera.syt.launcher.data.NotificationRetentionStore
import tomatorivera.syt.launcher.data.PermissionWizardStore
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.data.WallpaperStore
import tomatorivera.syt.launcher.diagnostics.CrashHandler
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Target

/** The app's single typed access point, for anything that has a [Context]. */
private const val MAX_ICON_BYTES = 8L * 1024 * 1024

val Context.sytApplication: SytApplication get() = applicationContext as SytApplication

/** The only place where the app's pieces are wired together. */
open class SytApplication : Application() {
    /** Opened on first use, so starting the app doesn't wait for the database. */
    private val database: SytDatabase by lazy { SytDatabase.open(this) }

    val ruleRepository: RuleRepository by lazy {
        RuleRepository(database.ruleDao()) { alarmScheduler.reschedule(RescheduleReason.RulesChanged) }
    }

    val manualBlockRepository: ManualBlockRepository by lazy {
        ManualBlockRepository(database.manualBlockDao()) { alarmScheduler.reschedule(RescheduleReason.ManualBlockChanged) }
    }

    val reasonRepository: ReasonRepository by lazy { ReasonRepository(database.reasonDao()) }

    val notificationRetention: NotificationRetentionStore by lazy { NotificationRetentionStore(this) }

    val notificationRepository: NotificationRepository by lazy {
        NotificationRepository(database.notificationDao(), clock) { notificationRetention.days.value }
    }

    val favoriteRepository: FavoriteRepository by lazy { FavoriteRepository(database.favoriteDao()) }

    val wallpaperStore: WallpaperStore by lazy {
        val preferences = getSharedPreferences("wallpaper", MODE_PRIVATE)
        WallpaperStore(File(filesDir, "wallpaper.jpg"), preferences, contentResolver, DiagnosticLog.current)
    }

    /** What the engine evaluates, again after every change to any of its parts. */
    val restrictions: Flow<Restrictions> by lazy {
        combine(
            ruleRepository.rules,
            manualBlockRepository.manualBlocks,
            reasonRepository.prompts,
            reasonRepository.minLength,
            notificationRepository.levels,
            ::Restrictions,
        )
    }

    /** How long a loosening change waits (RF-85: much shorter in the test build). */
    open val changeDelay: Duration = Duration.ofMinutes(BuildConfig.CHANGE_DELAY_MINUTES)

    /** The single point through which the user's changes to the configuration go. */
    val configChanges: ConfigChanges by lazy {
        ConfigChanges(
            database,
            ruleRepository,
            reasonRepository,
            manualBlockRepository,
            notificationRepository,
            { appListCache.apps.filterNotNull().first().mapTo(mutableSetOf()) { Target.App(it.packageName) } },
            clock,
            changeDelay,
        ) { alarmScheduler.reschedule(it) }
    }

    // The due pending changes are applied and the ended manual blocks deleted whenever the alarm is set again, which
    // happens when the alarm for them fires, when the phone restarts and when the control service connects.
    val alarmScheduler: AlarmScheduler by lazy {
        AlarmScheduler(this, clock) { now ->
            configChanges.applyDueAt(now)
            manualBlockRepository.deleteEnded(LocalDateTime.ofInstant(now, clock.zone))
            ScheduledState(restrictions.first(), configChanges.pending.first())
        }
    }

    /** The control service while it is connected, for whatever needs to ask it to look at the foreground app again. */
    var controlService: ControlService?
        get() = connectedControlService.value
        set(value) {
            connectedControlService.value = value
        }

    private val connectedControlService = MutableStateFlow<ControlService?>(null)

    /** [controlService] now and every time it connects or disconnects. */
    val controlServiceChanges: Flow<ControlService?> = connectedControlService

    /** Whether Android has the notification listener connected. */
    var isNotificationListenerConnected: Boolean
        get() = notificationListenerConnected.value
        set(value) {
            notificationListenerConnected.value = value
        }

    private val notificationListenerConnected = MutableStateFlow(false)

    /** [isNotificationListenerConnected] now and every time it changes. */
    val notificationListenerChanges: Flow<Boolean> = notificationListenerConnected

    val blockedAttempts: BlockedAttemptRepository by lazy { BlockedAttemptRepository(database.blockedAttemptDao()) }

    /** Follows the phone's time zone as it changes: the slots are in local time. */
    open val clock: Clock = SystemZoneClock

    val permissionWizardStore: PermissionWizardStore by lazy { PermissionWizardStore(this) }

    val essentialApps: EssentialApps by lazy { EssentialApps(this) }

    val doNotDisturb: DoNotDisturb by lazy { DoNotDisturb(this) }

    /** How the nodes of Chrome's window are searched; the tests replace it, as they do [installedApps]. */
    open val chromeNodeSearch: (AccessibilityNodeInfo, String) -> List<AccessibilityNodeInfo> = ChromeAddressBar.PLATFORM_FIND_BY_ID

    val chromeAddressBar: ChromeAddressBar by lazy { ChromeAddressBar(chromeNodeSearch) }

    /** Where the day's usage is counted: one task at a time, off the main thread. The tests run it in place. */
    @OptIn(ExperimentalCoroutinesApi::class)
    open val dayUsageDispatcher: CoroutineDispatcher by lazy { Dispatchers.IO.limitedParallelism(1) }

    lateinit var dayUsageTracker: DayUsageTracker
        private set

    open val installedApps: InstalledApps by lazy { LauncherInstalledApps(this) }

    /** The installed apps, kept in memory for the launcher. */
    val appListCache: AppListCache by lazy {
        AppListCache(installedApps, DiagnosticLog.current).also {
            // Watching starts before the first read, so no change falls between them.
            watchInstalledApps(it::reload)
            it.reload()
        }
    }

    open val appIconDispatcher: CoroutineDispatcher by lazy { Dispatchers.IO.limitedParallelism(2) }

    val appIcons: AppIconCache by lazy {
        val maxBytes = minOf(Runtime.getRuntime().maxMemory() / 16, MAX_ICON_BYTES).toInt()
        AppIconCache(maxBytes, appIconDispatcher) { packageManager.readAppIcon(it) }.also {
            watchInstalledApps(it::clear)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val log = DiagnosticLog(
            directory = File(filesDir, "log"),
            crashDirectory = File(filesDir, "crashes"),
            preferences = getSharedPreferences("diagnostics", MODE_PRIVATE),
            clock = clock,
            tag = BuildConfig.LOG_TAG,
        )
        DiagnosticLog.install(log)
        CrashHandler.install(log)
        startDayUsageCount()
        log.info(LogComponent.App, "App started, version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    }

    /** Starts counting for this process. The tests call it again to stand for a new process. */
    internal fun startDayUsageCount() {
        dayUsageTracker = DayUsageTracker(this, clock, dayUsageDispatcher).also { it.start() }
    }
}
