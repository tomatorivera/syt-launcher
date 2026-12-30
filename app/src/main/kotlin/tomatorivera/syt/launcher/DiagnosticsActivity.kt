package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge
import java.time.Clock
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.AppInfo
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.PermissionReport
import tomatorivera.syt.launcher.diagnostics.ReportFiles

/** Why something isn't blocking (RF-65 to RF-68): permissions, current blocks, the log and the report. */
class DiagnosticsActivity : ComponentActivity() {
    companion object {
        /** Opens the screen generating the diagnostic report, for the crash notices. */
        const val EXTRA_SHOW_REPORT = "show_report"
    }

    private val viewModel: DiagnosticsViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                DiagnosticsViewModel(
                    readPermissions = { permissionStatuses(app) },
                    restrictionsFlow = app.restrictions,
                    readEssentials = app.essentialApps::refresh,
                    doNotDisturbActive = app.doNotDisturb::read,
                    installedApps = app.installedApps,
                    clock = app.clock,
                    readLog = DiagnosticLog.current::readAllLines,
                )
            }
        }
    }

    private val reportViewModel: ReportViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                ReportViewModel(
                    log = DiagnosticLog.current,
                    appInfo = currentAppInfo(),
                    reportFiles = ReportFiles(File(cacheDir, ReportFiles.DIRECTORY_NAME), Clock.systemDefaultZone()),
                    restrictionsFlow = app.restrictions,
                    alarms = app.alarmScheduler,
                    pendingChanges = app.configChanges.pending,
                    undoWindows = app.configChanges.undoWindows,
                    essentialApps = app.essentialApps,
                    readPermissions = {
                        permissionStatuses(app).map {
                            PermissionReport(app.getString(it.permission.title), app.getString(it.state.label))
                        }
                    },
                    doNotDisturbActive = app.doNotDisturb::read,
                    chromeAddressBarRead = { app.chromeAddressBar.lastReadWorked },
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        // Not when recreated: the report was asked for once, and the view model keeps it.
        if (savedInstanceState == null) showReportIfAsked(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { reportViewModel.shareRequests.collect(::startShare) }
        }
        // A service can connect after the screen is already showing it as not connected.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                merge(sytApplication.controlServiceChanges, sytApplication.notificationListenerChanges)
                    .collect { viewModel.refresh() }
            }
        }
        setContent {
            SytTheme {
                DiagnosticsScreen(
                    viewModel,
                    reportViewModel,
                    onOpenPermission = { openSystemSettings(it.settingsIntent(this)) },
                    onOpenAppInfo = { openSystemSettings(appInfoIntent(this)) },
                    onOpenWizard = { startActivity(Intent(this, PermissionWizardActivity::class.java)) },
                    onCopy = ::copyReport,
                    onBack = ::finish,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        showReportIfAsked(intent)
    }

    private fun showReportIfAsked(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_SHOW_REPORT, false)) reportViewModel.generateReport()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private fun currentAppInfo() = AppInfo(
        appName = getString(R.string.app_name),
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        isTestBuild = BuildConfig.DEBUG,
        buildDate = BuildConfig.BUILD_DATE,
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        androidVersion = Build.VERSION.RELEASE,
        apiLevel = Build.VERSION.SDK_INT,
    )

    private fun copyReport(text: String) {
        if (!reportViewModel.canCopy(text)) return
        try {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText(getString(R.string.settings_report_title), text))
            reportViewModel.onReportCopied(text)
        } catch (e: RuntimeException) {
            reportViewModel.onCopyFailed(e)
        }
    }

    private fun startShare(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, getString(R.string.settings_report_share)))
            reportViewModel.onReportShared(file)
        } catch (e: IllegalArgumentException) {
            reportViewModel.onShareFailed(e)
        } catch (e: ActivityNotFoundException) {
            reportViewModel.onShareFailed(e)
        }
    }
}
