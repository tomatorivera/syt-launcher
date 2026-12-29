package tomatorivera.syt.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.rules.RETENTION_DAY_OPTIONS
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.NotificationLevels
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

class SettingsActivity : ComponentActivity() {
    // Read again each time Settings comes back to the foreground.
    private var notices by mutableStateOf(emptyList<Notice>())
    private var homeScreen by mutableStateOf(false)
    private var missingPermissionCount by mutableStateOf(0)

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
        enableEdgeToEdge()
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
private fun RulesRow(viewModel: RulesViewModel) {
    val rules by viewModel.rules.collectAsState()
    val context = LocalContext.current
    val active = rules.orEmpty().count { it.isActive }
    SettingsRow(
        R.drawable.ic_shield,
        stringResource(R.string.settings_rules),
        pluralStringResource(R.plurals.settings_rules_active, active, active),
    ) { context.startActivity(Intent(context, RulesActivity::class.java)) }
}

@Composable
private fun ManualBlocksRow(viewModel: ManualBlocksViewModel) {
    val blocks by viewModel.manualBlocks.collectAsState()
    val context = LocalContext.current
    val time = rememberTimeFormatter()
    val loaded = blocks.orEmpty()
    val state = when (loaded.size) {
        0 -> null
        1 -> loaded.single().end.format(time)
        else -> stringResource(R.string.settings_manual_blocks_count, loaded.size)
    }
    SettingsRow(R.drawable.ic_ban, stringResource(R.string.settings_manual_blocks), state) {
        context.startActivity(Intent(context, ManualBlockActivity::class.java))
    }
}

@Composable
private fun ReasonPromptsRow(viewModel: ReasonPromptsViewModel) {
    val targets by viewModel.targets.collectAsState()
    val context = LocalContext.current
    val summary = LocalResources.current.targetsSummary(targets.orEmpty())
    SettingsRow(R.drawable.ic_message_circle_question_mark, stringResource(R.string.settings_reason_prompts), summary) {
        context.startActivity(Intent(context, ReasonPromptsActivity::class.java))
    }
}

@Composable
private fun FavoritesRow(viewModel: FavoritesViewModel) {
    val favorites by viewModel.favorites.collectAsState()
    val context = LocalContext.current
    SettingsRow(R.drawable.ic_star, stringResource(R.string.settings_favorites), favorites.size.toString()) {
        context.startActivity(Intent(context, FavoritesActivity::class.java))
    }
}

@Composable
private fun WallpaperRow() {
    val context = LocalContext.current
    val wallpaper by context.sytApplication.wallpaperStore.wallpaper.collectAsState()
    val state = if (wallpaper.image != null) R.string.settings_wallpaper_row_own else R.string.settings_wallpaper_row_system
    SettingsRow(R.drawable.ic_image, stringResource(R.string.settings_wallpaper), stringResource(state)) {
        context.startActivity(Intent(context, WallpaperActivity::class.java))
    }
}

@Composable
private fun HomeScreenRow(isHomeScreen: Boolean, onChoose: () -> Unit) {
    val state = if (isHomeScreen) R.string.settings_home_screen_active else R.string.settings_home_screen_inactive
    SettingsRow(R.drawable.ic_house, stringResource(R.string.settings_home_screen), stringResource(state), onChoose)
}

@Composable
private fun NotificationLevelsRow(viewModel: NotificationLevelsViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val summary = state?.let { current ->
        if (current.isInitialChoiceMade) {
            current.apps.count { it.level == NotificationLevel.Normal }.toString()
        } else {
            stringResource(R.string.settings_notifications_choice_pending)
        }
    }
    SettingsRow(R.drawable.ic_bell, stringResource(R.string.settings_notifications_row), summary) {
        context.startActivity(Intent(context, NotificationLevelsActivity::class.java))
    }
}

/** How long filtered notifications are kept, chosen right here. */
@Composable
private fun RetentionRow(viewModel: NotificationLevelsViewModel) {
    val retentionDays by viewModel.retentionDays.collectAsState()
    var choosing by rememberSaveable { mutableStateOf(false) }
    val days = pluralStringResource(R.plurals.settings_notifications_retention_days, retentionDays, retentionDays)
    SettingsRow(R.drawable.ic_trash_2, stringResource(R.string.settings_notifications_retention_row), days) { choosing = true }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.settings_notifications_retention)) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    RETENTION_DAY_OPTIONS.forEach { option ->
                        ItemRow(
                            title = pluralStringResource(R.plurals.settings_notifications_retention_days, option, option),
                            modifier = Modifier.selectable(selected = option == retentionDays, role = Role.RadioButton) {
                                choosing = false
                                viewModel.setRetentionDays(option)
                            },
                            minHeight = 48.dp,
                        ) { RadioButton(selected = option == retentionDays, onClick = null) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
}

@Composable
private fun HistoryRow(viewModel: HistoryViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val attempts = state?.history?.attempts?.sumOf { it.count }
    SettingsRow(R.drawable.ic_history, stringResource(R.string.history_title), attempts?.toString()) {
        context.startActivity(Intent(context, HistoryActivity::class.java))
    }
}

@Composable
private fun DiagnosticsRow(missing: Int) {
    val context = LocalContext.current
    val state = if (missing > 0) stringResource(R.string.settings_diagnostics_missing, missing) else null
    SettingsRow(R.drawable.ic_activity, stringResource(R.string.settings_diagnostics), state) {
        context.startActivity(Intent(context, DiagnosticsActivity::class.java))
    }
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
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            notices.forEach { notice ->
                when (notice) {
                    Notice.ControlServiceOff ->
                        ControlServiceNotice(onOpenAppInfo) { onOpenPermission(SystemPermission.Accessibility) }
                    Notice.NotificationAccessOff ->
                        NotificationAccessNotice { onOpenPermission(SystemPermission.Notifications) }
                    Notice.BatteryOptimized -> BatteryOptimizationNotice { onOpenPermission(SystemPermission.Battery) }
                    Notice.Crash -> Text(
                        text = stringResource(R.string.settings_crash_notice),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCrashReport),
                    )
                }
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
            )
            PendingChangesSection(changesViewModel)
            UndoSection(changesViewModel)
            RulesRow(rulesViewModel)
            ManualBlocksRow(manualBlocksViewModel)
            ReasonPromptsRow(reasonPromptsViewModel)
            FavoritesRow(favoritesViewModel)
            WallpaperRow()
            HomeScreenRow(homeScreen) { onOpenPermission(SystemPermission.HomeScreen) }
            NotificationLevelsRow(notificationLevelsViewModel)
            RetentionRow(notificationLevelsViewModel)
            HistoryRow(historyViewModel)
            DiagnosticsRow(missingPermissions)
        }
    }
}

/** Warns that the control service is off, so nothing is being blocked. */
@Composable
private fun ControlServiceNotice(onOpenAppInfo: () -> Unit, onOpenAccessibility: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.settings_service_off),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(text = stringResource(R.string.settings_service_restricted_hint), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onOpenAppInfo) { Text(stringResource(R.string.settings_service_restricted)) }
            Button(onClick = onOpenAccessibility) { Text(stringResource(R.string.settings_service_enable)) }
        }
    }
}

@Composable
private fun BatteryOptimizationNotice(onRequest: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.settings_battery_optimized),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(text = stringResource(R.string.settings_battery_hint), style = MaterialTheme.typography.bodySmall)
        Button(onClick = onRequest) { Text(stringResource(R.string.settings_battery_request)) }
    }
}
