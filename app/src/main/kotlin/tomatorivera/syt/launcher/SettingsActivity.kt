package tomatorivera.syt.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.NotificationLevels
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SectionLabel
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge

class SettingsActivity : ComponentActivity() {
    // Read again each time Settings comes back to the foreground.
    private var notices by mutableStateOf(emptyList<Notice>())
    private var homeScreen by mutableStateOf(false)
    private var missingPermissionCount by mutableIntStateOf(0)

    // Empty until they are read, off the main thread.
    private var levels = NotificationLevels()

    private val notificationLevelsViewModel: NotificationLevelsViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.notificationLevelsViewModel() } }
    }

    private val rulesViewModel: RulesViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                RulesViewModel(app.ruleRepository, app.configChanges) { app.announceChanges(it, app.clock.zone) }
            }
        }
    }

    private val changesViewModel: ChangesViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.changesViewModel() } }
    }

    private val manualBlocksViewModel: ManualBlocksViewModel by viewModels {
        viewModelFactory {
            initializer { ManualBlocksViewModel(sytApplication.manualBlockRepository, sytApplication.installedApps, sytApplication.clock) }
        }
    }

    private val favoritesViewModel: FavoritesViewModel by viewModels {
        viewModelFactory {
            initializer { FavoritesViewModel(sytApplication.favoriteRepository, sytApplication.appListCache.apps) }
        }
    }

    private val reasonPromptsViewModel: ReasonPromptsViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                ReasonPromptsViewModel(
                    app.reasonRepository,
                    app.installedApps,
                    app.configChanges,
                    announce = { app.announceChanges(it, app.clock.zone) },
                )
            }
        }
    }

    // For how many blocked attempts this week has.
    private val historyViewModel: HistoryViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.historyViewModel() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        readNoticesAsLevelsChange()
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { historyViewModel.observe() } }
        offerPermissionWizard()
        setContent {
            SytTheme {
                SettingsScreen(
                    notices,
                    homeScreen,
                    missingPermissionCount,
                    rulesViewModel,
                    changesViewModel,
                    manualBlocksViewModel,
                    reasonPromptsViewModel,
                    favoritesViewModel,
                    notificationLevelsViewModel,
                    historyViewModel,
                    onOpenCrashReport = ::openCrashReport,
                    onOpenAppInfo = { openSystemSettings(appInfoIntent(this)) },
                    onOpenPermission = { openSystemSettings(it.settingsIntent(this)) },
                    onBack = ::finish,
                )
            }
        }
    }

    // By itself only the first time Settings is opened, and only if some permission is missing.
    private fun offerPermissionWizard() {
        val store = sytApplication.permissionWizardStore
        if (store.wasOffered) return
        store.markOffered()
        if (missingPermissions(this).isNotEmpty()) startActivity(Intent(this, PermissionWizardActivity::class.java))
    }

    private fun readNoticesAsLevelsChange() {
        lifecycleScope.launch {
            sytApplication.notificationRepository.levels.collect {
                levels = it
                notices = pendingNotices(this@SettingsActivity, DiagnosticLog.current, it)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        notices = pendingNotices(this, DiagnosticLog.current, levels)
        homeScreen = isHomeScreen(this)
        missingPermissionCount = missingPermissions(this).size
        applyDueChanges()
    }

    // In case the alarm for a pending change didn't arrive, or arrives late.
    private fun applyDueChanges() {
        lifecycleScope.launch { sytApplication.configChanges.applyDue() }
    }

    private fun openCrashReport() =
        startActivity(Intent(this, DiagnosticsActivity::class.java).putExtra(DiagnosticsActivity.EXTRA_SHOW_REPORT, true))
}

@Composable
private fun SettingsScreen(
    notices: List<Notice>,
    homeScreen: Boolean,
    missingPermissions: Int,
    rulesViewModel: RulesViewModel,
    changesViewModel: ChangesViewModel,
    manualBlocksViewModel: ManualBlocksViewModel,
    reasonPromptsViewModel: ReasonPromptsViewModel,
    favoritesViewModel: FavoritesViewModel,
    notificationLevelsViewModel: NotificationLevelsViewModel,
    historyViewModel: HistoryViewModel,
    onOpenCrashReport: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenPermission: (SystemPermission) -> Unit,
    onBack: () -> Unit,
) {
    SytScreen(
        bottom = { Hint(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)) },
    ) {
        BackBar(onBack)
        ScreenTitle(stringResource(R.string.settings_title), Modifier.padding(top = 12.dp, bottom = 12.dp))
        Notices(notices, onOpenCrashReport, onOpenAppInfo, onOpenPermission)
        PendingChanges(changesViewModel)
        UndoableChanges(changesViewModel)
        SectionLabel(stringResource(R.string.settings_section_blocking))
        RulesRow(rulesViewModel)
        ManualBlocksRow(manualBlocksViewModel)
        ReasonPromptsRow(reasonPromptsViewModel)
        SectionLabel(stringResource(R.string.settings_section_launcher))
        FavoritesRow(favoritesViewModel)
        WallpaperRow()
        HomeScreenRow(homeScreen) { onOpenPermission(SystemPermission.HomeScreen) }
        SectionLabel(stringResource(R.string.settings_section_activity))
        NotificationLevelsRow(notificationLevelsViewModel)
        RetentionRow(notificationLevelsViewModel)
        HistoryRow(historyViewModel)
        DiagnosticsRow(missingPermissions)
    }
}
