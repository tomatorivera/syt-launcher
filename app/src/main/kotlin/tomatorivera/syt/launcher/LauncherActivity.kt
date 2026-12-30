package tomatorivera.syt.launcher

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.view.ViewTreeObserver
import android.widget.Toast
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
                    onOpenNotification = ::openNotification,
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

    /**
     * Opens what a notification points at or, if that is no longer possible, its app. Nothing is checked here: the
     * control service acts on whatever comes to the front, as for any other way of getting there. Once seen it
     * leaves the list.
     */
    private fun openNotification(item: FilteredItem) {
        val link = notificationsViewModel.linkOf(item.key)
        val opened = link != null && send(link, item.packageName) || item.app != null && openApp(item.app)
        if (opened) {
            notificationsViewModel.opened(item)
        } else {
            val message = getString(R.string.filtered_app_gone, item.appLabel)
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    /** False if the app has cancelled [link]. */
    private fun send(link: PendingIntent, packageName: String): Boolean =
        try {
            link.send(this, 0, null, null, null, null, startFromVisibleScreen())
            true
        } catch (e: PendingIntent.CanceledException) {
            // Expected: some apps cancel the link when the notification goes.
            DiagnosticLog.current.info(LogComponent.Launcher, "The link of a notification of $packageName was cancelled", e)
            false
        }

    // From Android 14 whoever sends a link has to say it lets it open a screen; this one is on screen to do it.
    private fun startFromVisibleScreen(): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
        } else {
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        }
        return ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
    }

    /** False if it couldn't be opened. */
    private fun openApp(app: InstalledApp): Boolean {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.packageName, app.activityName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            DiagnosticLog.current.error(LogComponent.Launcher, "Could not open ${app.packageName}", e)
            false
        } catch (e: SecurityException) {
            DiagnosticLog.current.error(LogComponent.Launcher, "Not allowed to open ${app.packageName}", e)
            false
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
