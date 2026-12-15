package tomatorivera.syt.launcher

import android.app.Application
import android.content.Context
import java.io.File
import java.time.Clock
import kotlinx.coroutines.flow.first
import tomatorivera.syt.launcher.data.BlockedAttemptRepository
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.LauncherInstalledApps
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.diagnostics.CrashHandler
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** The app's single typed access point, for anything that has a [Context]. */
val Context.sytApplication: SytApplication get() = applicationContext as SytApplication

/** The only place where the app's pieces are wired together. */
open class SytApplication : Application() {
    /** Opened on first use, so starting the app doesn't wait for the database. */
    private val database: SytDatabase by lazy { SytDatabase.open(this) }

    val ruleRepository: RuleRepository by lazy {
        RuleRepository(database.ruleDao()) { alarmScheduler.reschedule(RescheduleReason.RulesChanged) }
    }

    val alarmScheduler: AlarmScheduler by lazy {
        AlarmScheduler(this, clock) { ruleRepository.restrictions.first() }
    }

    /** The control service while it is connected, for whatever needs to ask it to look at the foreground app again. */
    @Volatile
    var controlService: ControlService? = null

    val blockedAttempts: BlockedAttemptRepository by lazy { BlockedAttemptRepository(database.blockedAttemptDao()) }

    /** Follows the phone's time zone as it changes: the slots are in local time. */
    open val clock: Clock = SystemZoneClock

    val essentialApps: EssentialApps by lazy { EssentialApps(this) }

    open val installedApps: InstalledApps by lazy { LauncherInstalledApps(this) }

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
