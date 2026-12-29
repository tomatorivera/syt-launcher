package tomatorivera.syt.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SectionLabel
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytLazyScreen
import tomatorivera.syt.launcher.ui.SytSwitch
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.TargetIcon



/** The test tag of the checkbox of the report with the full log. */
const val FULL_LOG_TAG = "full_log"

/** The test tag of the list of the Diagnostics screen. */
const val DIAGNOSTICS_LIST_TAG = "diagnostics_list"

/** The test tag of the entry of [permission]. */
fun permissionTag(permission: SystemPermission) = "permission_${permission.name}"

// The header, the permissions, the current blocks and the log's controls come before it. The log goes after it.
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
    onBack: () -> Unit,
) {
    val list = rememberLazyListState()
    val report = reportViewModel.report
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    // The report can be asked for from a crash notice, with the screen showing its top.
    LaunchedEffect(report) { if (report != null) list.animateScrollToItem(REPORT_PREVIEW_INDEX) }
    SytLazyScreen(
        Modifier.testTag(DIAGNOSTICS_LIST_TAG),
        state = list,
        bottom = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 2) {
                SytButton(
                    stringResource(R.string.settings_generate_report),
                    { reportViewModel.generateReport() },
                    Modifier.weight(1f),
                    icon = R.drawable.ic_file_text,
                    kind = SytButtonKind.Outlined,
                    enabled = !reportViewModel.generatingReport,
                )
                SytButton(
                    stringResource(R.string.settings_clear_log),
                    { confirmingClear = true },
                    Modifier.weight(1f),
                    icon = R.drawable.ic_trash_2,
                    kind = SytButtonKind.Outlined,
                )
            }
        },
    ) {
        item {
            BackBar(onBack) {
                SytIconButton(
                    R.drawable.ic_share_2,
                    stringResource(R.string.diagnostics_share_report),
                    { report?.let(reportViewModel::shareReport) ?: reportViewModel.generateReport(thenShare = true) },
                    tint = SytColors.Blue,
                    iconSize = 22.dp,
                )
            }
            ScreenTitle(stringResource(R.string.settings_diagnostics), Modifier.padding(top = 12.dp))
        }
        item {
            Column {
                Permissions(viewModel.permissions, onOpenPermission, onOpenAppInfo)
                TextButton(onClick = onOpenWizard, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.diagnostics_open_wizard))
                }
            }
        }
        item {
            Column {
                viewModel.current?.let { Blocks(it) }
                if (viewModel.currentFailed) {
                    SectionLabel(stringResource(R.string.diagnostics_blocks))
                    Text(stringResource(R.string.diagnostics_blocks_failed), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item { Column { LogControls(reportViewModel) } }
        if (report != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ReportPreview(report, onCopy, reportViewModel::shareReport)
                    reportViewModel.message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        logViewer(viewModel)
    }
    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text(stringResource(R.string.settings_clear_log_title)) },
            text = { Text(stringResource(R.string.settings_clear_log_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingClear = false
                    reportViewModel.clearLog(viewModel::refresh)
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
private fun Permissions(permissions: List<PermissionStatus>, onOpen: (SystemPermission) -> Unit, onOpenAppInfo: () -> Unit) {
    SectionLabel(stringResource(R.string.diagnostics_permissions))
    permissions.forEach { (permission, state) ->
        Column(modifier = Modifier.fillMaxWidth().testTag(permissionTag(permission))) {
            val openLabel = stringResource(R.string.permission_open_setting)
            val isActive = state == PermissionState.Active
            ItemRow(
                title = stringResource(permission.title),
                modifier = Modifier.clickable(onClickLabel = openLabel, role = Role.Button) { onOpen(permission) },
                minHeight = 52.dp,
                leading = { SytIcon(permission.icon) },
                details = {
                    if (!isActive) Hint(stringResource(state.label), color = MaterialTheme.colorScheme.error)
                    Hint(stringResource(permission.purpose))
                },
            ) {
                if (isActive) {
                    SytIcon(R.drawable.ic_check, description = stringResource(state.label))
                } else {
                    val action = if (state == PermissionState.Missing) R.string.permission_activate else R.string.permission_open_setting
                    TextButton(onClick = { onOpen(permission) }) { Text(stringResource(action)) }
                }
            }
            if (permission.isRestrictedSetting && state == PermissionState.Missing) {
                Hint(stringResource(R.string.settings_service_restricted_hint))
                TextButton(onClick = onOpenAppInfo, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.settings_service_restricted))
                }
            }
        }
    }
}

@Composable
private fun Blocks(current: CurrentBlocks) {
    val resources = LocalResources.current
    SectionLabel(stringResource(R.string.diagnostics_rules))
    if (current.rules.isEmpty()) Hint(stringResource(R.string.diagnostics_rules_empty))
    current.rules.forEach { (rule, onlyEssentialTargets) ->
        ItemRow(
            title = rule.name,
            leading = { SytIcon(rule.type.icon) },
            details = {
                Hint(stringResource(rule.type.label))
                if (onlyEssentialTargets) Hint(stringResource(R.string.diagnostics_rule_only_essentials))
            },
        )
    }
    SectionLabel(stringResource(R.string.diagnostics_blocks))
    if (current.blocks.isEmpty()) Hint(stringResource(R.string.diagnostics_blocks_empty))
    current.blocks
        .map { Triple(it.target, resources.targetText(it.target, current.labels), it.causes) }
        .sortedBy { it.second.lowercase() }
        .forEach { (target, name, causes) ->
            val causeNames = causes.joinToString {
                when (it) {
                    is BlockCause.OfRule -> it.name
                    is BlockCause.ByManualBlock -> resources.getString(R.string.cause_manual_block)
                }
            }
            ItemRow(
                title = name,
                leading = { TargetIcon(target) },
                details = { Hint(stringResource(R.string.diagnostics_block_cause, causeNames)) },
            )
        }
}

@Composable
private fun LogControls(viewModel: ReportViewModel) {
    SectionLabel(stringResource(R.string.diagnostics_report))
    ItemRow(
        title = stringResource(R.string.settings_verbose_mode),
        leading = { SytIcon(R.drawable.ic_file_text) },
    ) { SytSwitch(viewModel.verbose, viewModel::onVerboseChange) }
    ItemRow(title = stringResource(R.string.settings_full_log), minHeight = 48.dp) {
        Checkbox(
            checked = viewModel.includeFullLog,
            onCheckedChange = viewModel::onIncludeFullLogChange,
            modifier = Modifier.testTag(FULL_LOG_TAG),
        )
    }
    if (viewModel.generatingReport) CircularProgressIndicator()
    CrashTestButton()
}

/** Shows the start of the report (a full log can be megabytes); copy and share use the whole text. */
@Composable
private fun ReportPreview(report: String, onCopy: (String) -> Unit, onShare: (String) -> Unit) {
    SectionLabel(stringResource(R.string.settings_report_title))
    Text(text = report.take(PREVIEW_CHARACTERS), color = SytColors.Secondary, style = SytType.Caption)
    if (report.length > PREVIEW_CHARACTERS) {
        Hint(stringResource(R.string.settings_report_truncated, PREVIEW_CHARACTERS, report.length))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SytButton(stringResource(R.string.settings_report_copy), { onCopy(report) }, Modifier.weight(1f))
        SytButton(stringResource(R.string.settings_report_share), { onShare(report) }, Modifier.weight(1f))
    }
}
