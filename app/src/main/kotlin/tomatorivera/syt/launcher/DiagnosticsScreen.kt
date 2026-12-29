package tomatorivera.syt.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.rules.BlockCause

/** The test tag of the checkbox of the report with the full log. */
const val FULL_LOG_TAG = "full_log"

/** The test tag of the list of the Diagnostics screen. */
const val DIAGNOSTICS_LIST_TAG = "diagnostics_list"

/** The test tag of the entry of [permission]. */
fun permissionTag(permission: SystemPermission) = "permission_${permission.name}"

// The header, the permissions, the current blocks and the report's controls come before it. The log goes after it.
private const val REPORT_PREVIEW_INDEX = 4

private const val PREVIEW_CHARACTERS = 4000

@Composable
fun DiagnosticsScreen(
    viewModel: DiagnosticsViewModel,
    reportViewModel: ReportViewModel,
    onOpenPermission: (SystemPermission) -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenWizard: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val list = rememberLazyListState()
    val report = reportViewModel.report
    // The report can be asked for from a crash notice, with the screen showing its top.
    LaunchedEffect(report) { if (report != null) list.animateScrollToItem(REPORT_PREVIEW_INDEX) }
    Surface(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.safeDrawingPadding().padding(horizontal = 24.dp).testTag(DIAGNOSTICS_LIST_TAG),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.settings_diagnostics),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
            item {
                Section {
                    Permissions(viewModel.permissions, onOpenPermission, onOpenAppInfo)
                    OutlinedButton(onClick = onOpenWizard) { Text(stringResource(R.string.diagnostics_open_wizard)) }
                }
            }
            item {
                Section {
                    viewModel.current?.let { Blocks(it) }
                    if (viewModel.currentFailed) {
                        SectionTitle(R.string.diagnostics_blocks)
                        Text(stringResource(R.string.diagnostics_blocks_failed), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item { Section { ReportControls(reportViewModel, onCleared = viewModel::refresh) } }
            if (report != null) {
                item {
                    Section {
                        ReportPreview(report, onCopy, reportViewModel::shareReport)
                        reportViewModel.message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            logViewer(viewModel)
        }
    }
}

@Composable
private fun Section(content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun SectionTitle(title: Int) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Composable
private fun Permissions(permissions: List<PermissionStatus>, onOpen: (SystemPermission) -> Unit, onOpenAppInfo: () -> Unit) {
    SectionTitle(R.string.diagnostics_permissions)
    permissions.forEach { (permission, state) ->
        Column(modifier = Modifier.fillMaxWidth().testTag(permissionTag(permission))) {
            Text(stringResource(permission.title), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(state.label),
                color = if (state == PermissionState.Active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Text(stringResource(permission.purpose), style = MaterialTheme.typography.bodySmall)
            PermissionButtons(permission, state, onOpen, onOpenAppInfo)
        }
    }
}

/** The way to the Android setting of [permission], with the restricted settings step when it is needed. */
@Composable
fun PermissionButtons(
    permission: SystemPermission,
    state: PermissionState,
    onOpen: (SystemPermission) -> Unit,
    onOpenAppInfo: () -> Unit,
) {
    if (permission.isRestrictedSetting && state == PermissionState.Missing) {
        Text(stringResource(R.string.settings_service_restricted_hint), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onOpenAppInfo) { Text(stringResource(R.string.settings_service_restricted)) }
    }
    OutlinedButton(onClick = { onOpen(permission) }) { Text(stringResource(R.string.permission_open_setting)) }
}

@Composable
private fun Blocks(current: CurrentBlocks) {
    val resources = LocalResources.current
    SectionTitle(R.string.diagnostics_rules)
    if (current.rules.isEmpty()) Text(stringResource(R.string.diagnostics_rules_empty))
    current.rules.forEach { (rule, onlyEssentialTargets) ->
        Column {
            Text(rule.name)
            Text(stringResource(rule.type.label), style = MaterialTheme.typography.bodySmall)
            if (onlyEssentialTargets) {
                Text(stringResource(R.string.diagnostics_rule_only_essentials), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    SectionTitle(R.string.diagnostics_blocks)
    if (current.blocks.isEmpty()) Text(stringResource(R.string.diagnostics_blocks_empty))
    current.blocks
        .map { resources.targetText(it.target, current.labels) to it.causes }
        .sortedBy { it.first.lowercase() }
        .forEach { (name, causes) ->
            val causeNames = causes.joinToString {
                when (it) {
                    is BlockCause.OfRule -> it.name
                    is BlockCause.ByManualBlock -> resources.getString(R.string.cause_manual_block)
                }
            }
            Column {
                Text(name)
                Text(stringResource(R.string.diagnostics_block_cause, causeNames), style = MaterialTheme.typography.bodySmall)
            }
        }
}

@Composable
private fun ReportControls(viewModel: ReportViewModel, onCleared: () -> Unit) {
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    SectionTitle(R.string.diagnostics_report)
    LabeledRow(stringResource(R.string.settings_verbose_mode)) {
        Switch(checked = viewModel.verbose, onCheckedChange = viewModel::onVerboseChange)
    }
    LabeledRow(stringResource(R.string.settings_full_log)) {
        Checkbox(
            checked = viewModel.includeFullLog,
            onCheckedChange = viewModel::onIncludeFullLogChange,
            modifier = Modifier.testTag(FULL_LOG_TAG),
        )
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
    CrashTestButton()
    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text(stringResource(R.string.settings_clear_log_title)) },
            text = { Text(stringResource(R.string.settings_clear_log_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingClear = false
                    viewModel.clearLog(onCleared)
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
    Text(
        text = stringResource(R.string.settings_report_title),
        style = MaterialTheme.typography.titleSmall,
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
