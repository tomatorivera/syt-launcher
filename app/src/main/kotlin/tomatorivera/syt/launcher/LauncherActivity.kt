package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** The home screen: the time and the list of apps, over the system's wallpaper. */
class LauncherActivity : ComponentActivity() {
    private val viewModel: LauncherViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                LauncherViewModel(
                    apps = app.appListCache.apps,
                    favoriteRepository = app.favoriteRepository,
                    restrictions = app.restrictions,
                    doNotDisturb = app.doNotDisturb.states(),
                    reevaluations = app.alarmScheduler.reevaluations,
                    essentialApps = app.essentialApps::refresh,
                    ownPackage = app.packageName,
                    clock = app.clock,
                    minuteTicks = app.minuteTicks(),
                    is24HourFormat = { DateFormat.is24HourFormat(app) },
                    usageTotals = app.dayUsageTracker.usage,
                    countUsage = app.dayUsageTracker::observe,
                    readNotices = {
                        pendingNotices(app, DiagnosticLog.current, app.notificationRepository.levels.first())
                    },
                    wallpapers = app.wallpaperStore.wallpaper,
                )
            }
        }
    }

    // Nothing of it is read until its page is shown.
    private val notificationsViewModel: FilteredNotificationsViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.filteredNotificationsViewModel() } }
    }

    // How many times the home button was pressed while this instance was already there; the screen follows it.
    private var homeRequests by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        val startedAt = SystemClock.uptimeMillis()
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.observe() } }
        setContent {
            SytTheme {
                LauncherScreen(
                    viewModel,
                    notificationsViewModel,
                    homeRequests,
                    onOpenApp = ::openApp,
                    onOpenAppInfo = ::openAppInfo,
                    onOpenSettings = ::openSettings,
                    onOpenNotice = ::openNotice,
                )
            }
        }
        logFirstFrame("created", startedAt)
    }

    override fun onNewIntent(intent: Intent) {
        val startedAt = SystemClock.uptimeMillis()
        super.onNewIntent(intent)
        homeRequests++
        logFirstFrame("home button", startedAt)
    }

    // Also after the home button and after closing a dialog that didn't stop the launcher.
    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private fun openPermission(permission: SystemPermission) =
        openSystemSettings(permission.settingsIntent(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun openNotice(notice: Notice) {
        when (notice) {
            Notice.Crash -> openCrashReport()
            Notice.ControlServiceOff -> openPermission(SystemPermission.Accessibility)
            Notice.NotificationAccessOff -> openPermission(SystemPermission.Notifications)
            Notice.BatteryOptimized -> openPermission(SystemPermission.Battery)
        }
    }

    // CLEAR_TOP and SINGLE_TOP so the report is asked for even if Diagnóstico is already open.
    private fun openCrashReport() = startActivity(
        Intent(this, DiagnosticsActivity::class.java)
            .putExtra(DiagnosticsActivity.EXTRA_SHOW_REPORT, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )

    /** How long it took from [startedAt] to the next frame on screen (RNF-01), in the log in verbose mode. */
    private fun logFirstFrame(how: String, startedAt: Long) {
        val view = window.decorView
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                view.viewTreeObserver.removeOnPreDrawListener(this)
                // Posted so it runs after this frame has been drawn.
                view.post {
                    val millis = SystemClock.uptimeMillis() - startedAt
                    DiagnosticLog.current.debug(LogComponent.Launcher, "Launcher shown in $millis ms ($how)")
                }
                return true
            }
        })
        view.invalidate()
    }

    private fun openApp(app: InstalledApp) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.packageName, app.activityName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            DiagnosticLog.current.error(LogComponent.Launcher, "Could not open ${app.packageName}", e)
        } catch (e: SecurityException) {
            DiagnosticLog.current.error(LogComponent.Launcher, "Not allowed to open ${app.packageName}", e)
        }
    }

    private fun openAppInfo(app: InstalledApp) {
        val uri = Uri.fromParts("package", app.packageName, null)
        openSystemSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // In its own task: in the launcher's, the home button would destroy it with whatever was being edited.
    private fun openSettings() =
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
