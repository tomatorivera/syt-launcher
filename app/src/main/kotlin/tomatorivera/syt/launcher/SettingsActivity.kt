package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File
import java.time.Clock
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.AppInfo
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.NotificationListenerStatus
import tomatorivera.syt.launcher.diagnostics.ReportFiles
import tomatorivera.syt.launcher.rules.DeleteManualBlock
import tomatorivera.syt.launcher.rules.MIN_REASON_LENGTH_RANGE
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.Target

class SettingsActivity : ComponentActivity() {
    companion object {
        /** Opens the screen generating the diagnostic report, for the crash notice of the launcher. */
        const val EXTRA_SHOW_REPORT = "show_report"
    }

    private val viewModel: SettingsViewModel by viewModels {
        viewModelFactory {
            initializer {
                SettingsViewModel(
                    log = DiagnosticLog.current,
                    appInfo = currentAppInfo(),
                    reportFiles = ReportFiles(File(cacheDir, ReportFiles.DIRECTORY_NAME), Clock.systemDefaultZone()),
                    restrictionsFlow = sytApplication.restrictions,
                    alarms = sytApplication.alarmScheduler,
                    pendingChanges = sytApplication.configChanges.pending,
                    undoWindows = sytApplication.configChanges.undoWindows,
                    essentialApps = sytApplication.essentialApps,
                    isControlServiceEnabled = { isControlServiceEnabled(this@SettingsActivity) },
                    isIgnoringBatteryOptimizations = { isIgnoringBatteryOptimizations(this@SettingsActivity) },
                    isHomeScreen = { isHomeScreen(this@SettingsActivity) },
                    notificationLevels = sytApplication.notificationRepository.levels,
                    readNotices = { pendingNotices(this@SettingsActivity, DiagnosticLog.current, it) },
                    notificationListener = {
                        NotificationListenerStatus(
                            accessGranted = isNotificationAccessGranted(this@SettingsActivity),
                            connected = sytApplication.isNotificationListenerConnected,
                        )
                    },
                    doNotDisturbActive = { sytApplication.doNotDisturb.read() },
                    chromeAddressBarRead = { sytApplication.chromeAddressBar.lastReadWorked },
                )
            }
        }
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

    private val notificationLevelsViewModel: NotificationLevelsViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.notificationLevelsViewModel() } }
    }

    private val reasonTargetsPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            AppPickerActivity.targetsIn(result.data)?.let(reasonPromptsViewModel::onTargetsPicked)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not when recreated: the report was asked for once, and the view model keeps it.
        if (savedInstanceState == null) showReportIfAsked(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.shareRequests.collect(::startShare) }
        }
        setContent {
            SytTheme {
                SettingsScreen(
                    viewModel,
                    rulesViewModel,
                    changesViewModel,
                    manualBlocksViewModel,
                    reasonPromptsViewModel,
                    onPickReasonTargets = { reasonTargetsPicker.launch(AppPickerActivity.intent(this, it)) },
                    favoritesViewModel,
                    wallpaperViewModel,
                    notificationLevelsViewModel,
                    onCopy = ::copyReport,
                    onShare = viewModel::shareReport,
                    onEditRule = ::editRule,
                    onEditManualBlock = ::editManualBlock,
                    onOpenAppInfo = ::openAppInfo,
                    onOpenAccessibility = ::openAccessibilitySettings,
                    onRequestBatteryExclusion = ::requestBatteryExclusion,
                    onChooseHomeScreen = ::openHomeSettings,
                    onOpenNotificationAccess = ::openNotificationAccessSettings,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        showReportIfAsked(intent)
    }

    private fun showReportIfAsked(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_SHOW_REPORT, false)) viewModel.generateReport()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPlatformState()
        applyDueChanges()
    }

    // In case the alarm for a pending change didn't arrive, or arrives late.
    private fun applyDueChanges() {
        lifecycleScope.launch { sytApplication.configChanges.applyDue() }
    }

    private fun openSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            viewModel.onSettingsOpenFailed(e)
        }
    }

    private fun openAppInfo() =
        openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    private fun openAccessibilitySettings() = openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    private fun openNotificationAccessSettings() = openSettings(notificationAccessSettings(this))

    private fun openHomeSettings() = openSettings(Intent(Settings.ACTION_HOME_SETTINGS))

    private fun requestBatteryExclusion() = openSettings(batteryExclusionRequest(this))

    private fun editRule(id: Long) {
        startActivity(Intent(this, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id))
    }

    private fun editManualBlock(id: Long) {
        startActivity(Intent(this, ManualBlockActivity::class.java).putExtra(ManualBlockActivity.EXTRA_BLOCK_ID, id))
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
        if (!viewModel.canCopy(text)) return
        try {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText(getString(R.string.settings_report_title), text))
            viewModel.onReportCopied(text)
        } catch (e: RuntimeException) {
            viewModel.onCopyFailed(e)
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
            viewModel.onReportShared(file)
        } catch (e: IllegalArgumentException) {
            viewModel.onShareFailed(e)
        } catch (e: ActivityNotFoundException) {
            viewModel.onShareFailed(e)
        }
    }
}

@Composable
private fun SettingsScreen(
    viewModel: SettingsViewModel,
    rulesViewModel: RulesViewModel,
    changesViewModel: ChangesViewModel,
    manualBlocksViewModel: ManualBlocksViewModel,
    reasonPromptsViewModel: ReasonPromptsViewModel,
    onPickReasonTargets: (Set<Target>) -> Unit,
    favoritesViewModel: FavoritesViewModel,
    wallpaperViewModel: WallpaperViewModel,
    notificationLevelsViewModel: NotificationLevelsViewModel,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onEditRule: (Long) -> Unit,
    onEditManualBlock: (Long) -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onRequestBatteryExclusion: () -> Unit,
    onChooseHomeScreen: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
) {
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            viewModel.notices.forEach { notice ->
                when (notice) {
                    Notice.ControlServiceOff -> ControlServiceNotice(onOpenAppInfo, onOpenAccessibility)
                    Notice.NotificationAccessOff -> NotificationAccessNotice(onOpenNotificationAccess)
                    Notice.BatteryOptimized -> BatteryOptimizationNotice(onRequestBatteryExclusion)
                    Notice.Crash -> Text(
                        text = stringResource(R.string.settings_crash_notice),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().clickable(onClick = viewModel::generateReport),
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
            HomeScreenSection(viewModel.homeScreen, onChooseHomeScreen)
            FavoritesSection(favoritesViewModel)
            PendingChangesSection(changesViewModel)
            UndoSection(changesViewModel)
            WallpaperSection(wallpaperViewModel)
            RulesSection(rulesViewModel, onEditRule)
            ManualBlocksSection(manualBlocksViewModel, changesViewModel, onEditManualBlock)
            ReasonPromptsSection(reasonPromptsViewModel, onPickReasonTargets)
            NotificationsSection(notificationLevelsViewModel)
            HistorySection()
            Text(
                text = stringResource(R.string.settings_diagnostics),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            LabeledRow(stringResource(R.string.settings_verbose_mode)) {
                Switch(checked = viewModel.verbose, onCheckedChange = viewModel::onVerboseChange)
            }
            LabeledRow(stringResource(R.string.settings_full_log)) {
                Checkbox(checked = viewModel.includeFullLog, onCheckedChange = viewModel::onIncludeFullLogChange)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = viewModel::generateReport, enabled = !viewModel.generatingReport) {
                    Text(stringResource(R.string.settings_generate_report))
                }
                OutlinedButton(onClick = { confirmingClear = true }) {
                    Text(stringResource(R.string.settings_clear_log))
                }
                if (viewModel.generatingReport) CircularProgressIndicator()
            }
            viewModel.message?.let { Text(text = stringResource(it), color = MaterialTheme.colorScheme.error) }
            viewModel.report?.let { report -> ReportPreview(report, onCopy, onShare) }
            CrashTestButton()
        }
    }
    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text(stringResource(R.string.settings_clear_log_title)) },
            text = { Text(stringResource(R.string.settings_clear_log_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingClear = false
                    viewModel.clearLog()
                }) { Text(stringResource(R.string.settings_clear_log_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingClear = false }) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }
}

@Composable
private fun LabeledRow(label: String, control: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, modifier = Modifier.weight(1f))
        control()
    }
}

/** Shows the start of the report (a full log can be megabytes); copy and share use the whole text. */
@Composable
private fun ReportPreview(report: String, onCopy: (String) -> Unit, onShare: (String) -> Unit) {
    // The report appears at the bottom, out of sight when it was asked for from the top or from the launcher.
    val title = remember { BringIntoViewRequester() }
    LaunchedEffect(report) { title.bringIntoView() }
    Text(
        text = stringResource(R.string.settings_report_title),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.bringIntoViewRequester(title),
    )
    Text(
        text = report.take(PREVIEW_CHARACTERS),
        style = MaterialTheme.typography.bodySmall,
    )
    if (report.length > PREVIEW_CHARACTERS) {
        Text(
            text = stringResource(R.string.settings_report_truncated, PREVIEW_CHARACTERS, report.length),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { onCopy(report) }) { Text(stringResource(R.string.settings_report_copy)) }
        Button(onClick = { onShare(report) }) { Text(stringResource(R.string.settings_report_share)) }
    }
}

private const val PREVIEW_CHARACTERS = 4000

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
                rule.slots.forEach { Text(it.summary(resources), style = MaterialTheme.typography.bodySmall) }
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
                Text(untilText(block.end, viewModel.isToday(block.end), resources), style = MaterialTheme.typography.bodySmall)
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
