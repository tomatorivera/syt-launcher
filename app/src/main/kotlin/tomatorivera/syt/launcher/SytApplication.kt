package tomatorivera.syt.launcher

import android.app.Application
import java.io.File
import java.time.Clock
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.LauncherInstalledApps
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.diagnostics.CrashHandler
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** The only place where the app's pieces are wired together. */
open class SytApplication : Application() {
    /** Opened on first use, so starting the app doesn't wait for the database. */
    val ruleRepository: RuleRepository by lazy { RuleRepository(SytDatabase.open(this).ruleDao()) }

    open val installedApps: InstalledApps by lazy { LauncherInstalledApps(this) }

    override fun onCreate() {
        super.onCreate()
        val log = DiagnosticLog(
            directory = File(filesDir, "log"),
            crashDirectory = File(filesDir, "crashes"),
            preferences = getSharedPreferences("diagnostics", MODE_PRIVATE),
            clock = Clock.systemDefaultZone(),
            tag = BuildConfig.LOG_TAG,
        )
        DiagnosticLog.install(log)
        CrashHandler.install(log)
        log.info(LogComponent.App, "App started, version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    }
}
