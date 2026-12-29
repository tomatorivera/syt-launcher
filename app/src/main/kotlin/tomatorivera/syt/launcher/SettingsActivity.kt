package tomatorivera.syt.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.DeleteManualBlock
import tomatorivera.syt.launcher.rules.MIN_REASON_LENGTH_RANGE
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.NotificationLevels
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

class SettingsActivity : ComponentActivity() {
    // Read again each time Settings comes back to the foreground.
    private var notices by mutableStateOf(emptyList<Notice>())
    private var homeScreen by mutableStateOf(false)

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
        viewModelFactory {
            initializer {
                val app = sytApplication
                ChangesViewModel(
                    app.configChanges,
                    app.ruleRepository,
                    app.installedApps,
                    app.clock,
                    announce = { app.announceChanges(it, app.clock.zone) },
                )
            }
        }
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

    private val wallpaperViewModel: WallpaperViewModel by viewModels {
        viewModelFactory {
            initializer { WallpaperViewModel(sytApplication.wallpaperStore, DiagnosticLog.current) }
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

    private val reasonTargetsPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            AppPickerActivity.targetsIn(result.data)?.let(reasonPromptsViewModel::onTargetsPicked)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readNoticesAsLevelsChange()
        offerPermissionWizard()
        setContent {
            SytTheme {
                SettingsScreen(
                    notices,
                    homeScreen,
                    rulesViewModel,
                    changesViewModel,
                    manualBlocksViewModel,
                    reasonPromptsViewModel,
                    onPickReasonTargets = { reasonTargetsPicker.launch(AppPickerActivity.intent(this, it)) },
                    favoritesViewModel,
                    wallpaperViewModel,
                    notificationLevelsViewModel,
                    onOpenCrashReport = ::openCrashReport,
                    onEditRule = ::editRule,
                    onEditManualBlock = ::editManualBlock,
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
        applyDueChanges()
    }

    // In case the alarm for a pending change didn't arrive, or arrives late.
    private fun applyDueChanges() {
        lifecycleScope.launch { sytApplication.configChanges.applyDue() }
    }

    private fun openCrashReport() =
        startActivity(Intent(this, DiagnosticsActivity::class.java).putExtra(DiagnosticsActivity.EXTRA_SHOW_REPORT, true))

    private fun editRule(id: Long) {
        startActivity(Intent(this, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id))
    }

    private fun editManualBlock(id: Long) {
        startActivity(Intent(this, ManualBlockActivity::class.java).putExtra(ManualBlockActivity.EXTRA_BLOCK_ID, id))
    }
}

@Composable
private fun SettingsScreen(
    notices: List<Notice>,
    homeScreen: Boolean,
    rulesViewModel: RulesViewModel,
    changesViewModel: ChangesViewModel,
    manualBlocksViewModel: ManualBlocksViewModel,
    reasonPromptsViewModel: ReasonPromptsViewModel,
    onPickReasonTargets: (Set<Target>) -> Unit,
    favoritesViewModel: FavoritesViewModel,
    wallpaperViewModel: WallpaperViewModel,
    notificationLevelsViewModel: NotificationLevelsViewModel,
    onOpenCrashReport: () -> Unit,
    onEditRule: (Long) -> Unit,
    onEditManualBlock: (Long) -> Unit,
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
            HomeScreenSection(homeScreen) { onOpenPermission(SystemPermission.HomeScreen) }
            FavoritesSection(favoritesViewModel)
            PendingChangesSection(changesViewModel)
            UndoSection(changesViewModel)
            WallpaperSection(wallpaperViewModel)
            RulesSection(rulesViewModel, onEditRule)
            ManualBlocksSection(manualBlocksViewModel, changesViewModel, onEditManualBlock)
            ReasonPromptsSection(reasonPromptsViewModel, onPickReasonTargets)
            NotificationsSection(notificationLevelsViewModel)
            HistorySection()
            DiagnosticsSection()
        }
    }
}

@Composable
private fun RulesSection(viewModel: RulesViewModel, onEditRule: (Long) -> Unit) {
    val rules by viewModel.rules.collectAsState()
    val locked by viewModel.lockedRules.collectAsState()
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    Text(
        text = stringResource(R.string.settings_rules),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    Text(stringResource(R.string.settings_rules_browsers_note), style = MaterialTheme.typography.bodySmall)
    // While loading it shows the empty message too, so the screen below doesn't jump when the rules arrive.
    val loaded = rules.orEmpty()
    if (loaded.isEmpty()) Text(stringResource(R.string.settings_rules_empty))
    loaded.forEach { rule ->
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onEditRule(rule.id) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(rule.name)
                Text(stringResource(rule.type.label), style = MaterialTheme.typography.bodySmall)
                val resources = LocalResources.current
                val time = rememberTimeFormatter()
                rule.slots.forEach { Text(it.summary(resources, time), style = MaterialTheme.typography.bodySmall) }
                if (rule.id in locked) {
                    Text(stringResource(R.string.settings_rule_pending), color = MaterialTheme.colorScheme.error)
                }
            }
            TextButton(onClick = { deleting = rule.id }, enabled = rule.id !in locked) {
                Text(stringResource(R.string.settings_delete_rule))
            }
            Switch(checked = rule.isActive, onCheckedChange = { viewModel.setActive(rule, it) }, enabled = rule.id !in locked)
        }
    }
    OutlinedButton(onClick = { onEditRule(Rule.NEW_ID) }) { Text(stringResource(R.string.settings_new_rule)) }
    loaded.firstOrNull { it.id == deleting }?.let { rule ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.settings_delete_rule_title)) },
            text = { Text(stringResource(R.string.settings_delete_rule_message, rule.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    viewModel.delete(rule)
                }) { Text(stringResource(R.string.settings_delete_rule_confirm)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
}

/**
 * The manual blocks in progress, each with its end and a way to extend it, and the way to start one. A block can only
 * be cancelled inside the undo window of its creation.
 */
@Composable
private fun ManualBlocksSection(viewModel: ManualBlocksViewModel, changes: ChangesViewModel, onEdit: (Long) -> Unit) {
    val blocks by viewModel.manualBlocks.collectAsState()
    val windows by changes.undoWindows.collectAsState()
    val now = countdownNow(changes::now, ticking = windows.isNotEmpty())
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    Text(
        text = stringResource(R.string.settings_manual_blocks),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    val loaded = blocks.orEmpty()
    if (loaded.isEmpty()) Text(stringResource(R.string.settings_manual_blocks_empty))
    loaded.forEach { block ->
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(block.targets.map { resources.targetText(it, viewModel.labels) }.sorted().joinToString())
                Text(untilText(block.end, viewModel.isToday(block.end), resources, time), style = MaterialTheme.typography.bodySmall)
            }
            windows.firstOrNull { it.isOpenAt(now) && it.revert == DeleteManualBlock(block.id) }?.let { window ->
                TextButton(onClick = { changes.undo(window) }) { Text(stringResource(R.string.settings_cancel_manual_block)) }
            }
            TextButton(onClick = { onEdit(block.id) }) { Text(stringResource(R.string.settings_extend_manual_block)) }
        }
    }
    OutlinedButton(onClick = { onEdit(ManualBlock.NEW_ID) }) { Text(stringResource(R.string.settings_new_manual_block)) }
}

/** The targets that require a reason and the minimum length of one. */
@Composable
private fun ReasonPromptsSection(viewModel: ReasonPromptsViewModel, onPickTargets: (Set<Target>) -> Unit) {
    val targets by viewModel.targets.collectAsState()
    val locked by viewModel.lockedTargets.collectAsState()
    val minLengthLocked by viewModel.minLengthLocked.collectAsState()
    val resources = LocalResources.current
    Text(
        text = stringResource(R.string.settings_reason_prompts),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    val loaded = targets.orEmpty()
    if (loaded.isEmpty()) Text(stringResource(R.string.settings_reason_prompts_empty))
    loaded.forEach { target ->
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(resources.targetText(target, viewModel.labels))
                if (target in locked) Text(stringResource(R.string.settings_rule_pending), color = MaterialTheme.colorScheme.error)
            }
            TextButton(onClick = { viewModel.unmark(target) }, enabled = target !in locked) { Text(stringResource(R.string.settings_remove_reason_prompt)) }
        }
    }
    // Not until the targets are read: the picker starts from them, and picking replaces them.
    OutlinedButton(onClick = { onPickTargets(loaded.toSet()) }, enabled = targets != null) {
        Text(stringResource(R.string.settings_pick_reason_targets))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = viewModel.minLengthText,
            onValueChange = viewModel::onMinLengthTextChange,
            label = { Text(stringResource(R.string.settings_min_reason_length)) },
            isError = viewModel.minLengthRejected,
            supportingText = {
                if (viewModel.minLengthRejected) {
                    Text(
                        stringResource(
                            R.string.settings_min_reason_length_error,
                            MIN_REASON_LENGTH_RANGE.first,
                            MIN_REASON_LENGTH_RANGE.last,
                        ),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            enabled = !minLengthLocked,
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = viewModel::saveMinLength, enabled = !minLengthLocked) { Text(stringResource(R.string.settings_save_min_reason_length)) }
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
