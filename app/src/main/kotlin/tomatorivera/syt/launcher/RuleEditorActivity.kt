package tomatorivera.syt.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.RuleError
import tomatorivera.syt.launcher.rules.RuleType
import tomatorivera.syt.launcher.rules.TimeSlot

/** Creates a rule, or edits the one whose id comes in [EXTRA_RULE_ID]. */
class RuleEditorActivity : ComponentActivity() {
    private val viewModel: RuleEditorViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                RuleEditorViewModel(
                    ruleId = intent.getLongExtra(EXTRA_RULE_ID, Rule.NEW_ID),
                    repository = app.ruleRepository,
                    installedApps = app.installedApps,
                    essentialApps = app.essentialApps,
                    log = DiagnosticLog.current,
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SytTheme {
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    val picked = result.data?.getStringArrayExtra(AppPickerActivity.EXTRA_PACKAGES)
                    if (picked != null) viewModel.onPackagesPicked(picked.toSet())
                }
                LaunchedEffect(viewModel.saved) { if (viewModel.saved) finish() }
                RuleEditorScreen(
                    viewModel,
                    onPickApps = {
                        picker.launch(
                            Intent(this, AppPickerActivity::class.java)
                                .putExtra(AppPickerActivity.EXTRA_PACKAGES, viewModel.packages.toTypedArray()),
                        )
                    },
                    onCancel = ::finish,
                )
            }
        }
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
    }
}

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")


@Composable
private fun RuleEditorScreen(viewModel: RuleEditorViewModel, onPickApps: () -> Unit, onCancel: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Pair<Int, Boolean>?>(null) }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.editor_title), style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                value = viewModel.name,
                onValueChange = viewModel::onNameChange,
                label = { Text(stringResource(R.string.editor_name)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.editor_type), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RuleType.entries.forEach { type ->
                    FilterChip(
                        selected = viewModel.type == type,
                        onClick = { viewModel.onTypeChange(type) },
                        label = { Text(stringResource(type.label)) },
                    )
                }
            }

            Text(stringResource(R.string.editor_apps), style = MaterialTheme.typography.titleMedium)
            viewModel.packages.map { viewModel.labels[it] ?: it }.sorted().forEach { Text(it) }
            OutlinedButton(onClick = onPickApps) { Text(stringResource(R.string.editor_choose_apps)) }

            if (viewModel.type != RuleType.DoNotDisturb) {
                Text(stringResource(R.string.editor_slots), style = MaterialTheme.typography.titleMedium)
                val resources = LocalResources.current
                val dayNames = stringArrayResource(R.array.day_abbreviations)
                viewModel.slots.forEachIndexed { index, scheduled ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { editing = index to true }) { Text(scheduled.slot.start.format(TIME_FORMAT)) }
                            Text("–")
                            OutlinedButton(onClick = { editing = index to false }) { Text(scheduled.slot.end.format(TIME_FORMAT)) }
                            TextButton(onClick = { viewModel.removeSlot(index) }) { Text(stringResource(R.string.editor_remove_slot)) }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            DayOfWeek.entries.forEach { day ->
                                FilterChip(
                                    selected = day in scheduled.days,
                                    onClick = { viewModel.toggleDay(index, day) },
                                    label = { Text(dayNames[day.ordinal]) },
                                )
                            }
                        }
                        Text(scheduled.summary(resources), style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedButton(onClick = viewModel::addSlot) { Text(stringResource(R.string.editor_add_slot)) }
            } else {
                Text(stringResource(R.string.editor_do_not_disturb_hint))
            }

            viewModel.errors.forEach { error ->
                Text(errorText(error), color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = viewModel::save) { Text(stringResource(R.string.editor_save)) }
                OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) }
            }
        }
    }
    editing?.let { (index, isStart) ->
        val scheduled = viewModel.slots.getOrNull(index)
        if (scheduled == null) {
            editing = null
        } else {
            TimeDialog(
                initial = if (isStart) scheduled.slot.start else scheduled.slot.end,
                onDismiss = { editing = null },
                onConfirm = { time ->
                    val slot = scheduled.slot
                    viewModel.setSlot(index, if (isStart) TimeSlot(time, slot.end) else TimeSlot(slot.start, time))
                    editing = null
                },
            )
        }
    }
}

@Composable
internal fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onConfirm: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Column(modifier = Modifier.verticalScroll(rememberScrollState())) { TimePicker(state) } },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) {
                Text(stringResource(R.string.editor_time_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

@Composable
private fun errorText(error: RuleError): String =
    when (error) {
        RuleError.MissingName -> stringResource(R.string.error_missing_name)
        RuleError.NoTargets -> stringResource(R.string.error_no_targets)
        RuleError.NoSlots -> stringResource(R.string.error_no_slots)
        is RuleError.SlotStartEqualsEnd -> stringResource(R.string.error_slot_start_equals_end, error.index + 1)
        is RuleError.EssentialTargets -> stringResource(R.string.error_essential_targets)
        is RuleError.SlotWithoutDays -> stringResource(R.string.error_slot_without_days, error.index + 1)
    }
