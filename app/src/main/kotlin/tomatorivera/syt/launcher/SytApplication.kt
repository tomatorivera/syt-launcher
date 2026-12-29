package tomatorivera.syt.launcher

import android.app.Application
import android.view.accessibility.AccessibilityNodeInfo
import android.content.Context
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import tomatorivera.syt.launcher.data.AppListCache
import tomatorivera.syt.launcher.data.BlockedAttemptRepository
import tomatorivera.syt.launcher.data.FavoriteRepository
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.LauncherInstalledApps
import tomatorivera.syt.launcher.data.ManualBlockRepository
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.diagnostics.CrashHandler
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.Restrictions

/** The app's single typed access point, for anything that has a [Context]. */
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

    val favoriteRepository: FavoriteRepository by lazy { FavoriteRepository(database.favoriteDao()) }

    /** What the engine evaluates, again after every change to any of its parts. */
    val restrictions: Flow<Restrictions> by lazy {
        combine(
            ruleRepository.rules,
            manualBlockRepository.manualBlocks,
            reasonRepository.prompts,
            reasonRepository.minLength,
            ::Restrictions,
        )
    }

    /** How long a loosening change waits (RF-85: much shorter in the test build). */
    open val changeDelay: Duration = Duration.ofMinutes(BuildConfig.CHANGE_DELAY_MINUTES)

    /** The single point through which the user's changes to the configuration go. */
    val configChanges: ConfigChanges by lazy {
        ConfigChanges(database, ruleRepository, reasonRepository, manualBlockRepository, clock, changeDelay) {
            alarmScheduler.reschedule(it)
        }
    }

    // The due pending changes are applied and the ended manual blocks deleted whenever the alarm is set again, which
    // happens when the alarm for them fires, when the phone restarts and when the control service connects.
    val alarmScheduler: AlarmScheduler by lazy {
        AlarmScheduler(this, clock) {
            configChanges.applyDue()
            manualBlockRepository.deleteEnded(LocalDateTime.now(clock))
            ScheduledState(restrictions.first(), configChanges.pending.first())
        }
    }

    /** The control service while it is connected, for whatever needs to ask it to look at the foreground app again. */
    @Volatile
    var controlService: ControlService? = null

    val blockedAttempts: BlockedAttemptRepository by lazy { BlockedAttemptRepository(database.blockedAttemptDao()) }

    /** Follows the phone's time zone as it changes: the slots are in local time. */
    open val clock: Clock = SystemZoneClock

    val essentialApps: EssentialApps by lazy { EssentialApps(this) }

    val doNotDisturb: DoNotDisturb by lazy { DoNotDisturb(this) }

    /** How the nodes of Chrome's window are searched; the tests replace it, as they do [installedApps]. */
    open val chromeNodeSearch: (AccessibilityNodeInfo, String) -> List<AccessibilityNodeInfo> = ChromeAddressBar.PLATFORM_FIND_BY_ID

    val chromeAddressBar: ChromeAddressBar by lazy { ChromeAddressBar(chromeNodeSearch) }

    open val installedApps: InstalledApps by lazy { LauncherInstalledApps(this) }

    /** The installed apps, kept in memory for the launcher. */
    val appListCache: AppListCache by lazy {
        AppListCache(installedApps, DiagnosticLog.current).also {
            // Watching starts before the first read, so no change falls between them.
            watchInstalledApps(it::reload)
            it.reload()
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
        log.info(LogComponent.App, "App started, version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    }
}
