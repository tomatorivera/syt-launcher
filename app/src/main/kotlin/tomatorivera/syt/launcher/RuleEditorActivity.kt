package tomatorivera.syt.launcher

import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.DayOfWeek
import java.time.LocalTime
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.RuleError
import tomatorivera.syt.launcher.rules.RuleType
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.SectionLabel
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge
import tomatorivera.syt.launcher.ui.rememberTimeFormatter
import tomatorivera.syt.launcher.ui.toEdge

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
                    changes = app.configChanges,
                    announce = { app.announceChanges(it, app.clock.zone) },
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent {
            SytTheme {
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    AppPickerActivity.targetsIn(result.data)?.let(viewModel::onTargetsPicked)
                }
                LaunchedEffect(viewModel.saved) { if (viewModel.saved) finish() }
                RuleEditorScreen(
                    viewModel,
                    onPickApps = {
                        picker.launch(AppPickerActivity.intent(this, viewModel.targets))
                    },
                    onBack = ::finish,
                )
            }
        }
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
    }
}

@Composable
private fun RuleEditorScreen(viewModel: RuleEditorViewModel, onPickApps: () -> Unit, onBack: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    SytScreen(
        bottom = {
            viewModel.errors.forEach { error ->
                Text(errorText(error), Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.error)
            }
            if (viewModel.locked) {
                Text(
                    stringResource(R.string.editor_pending_change),
                    Modifier.padding(bottom = 8.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            SytButton(
                stringResource(R.string.editor_save),
                viewModel::save,
                icon = R.drawable.ic_check,
                kind = SytButtonKind.Accent,
                enabled = !viewModel.locked,
            )
        },
    ) {
        BackBar(onBack) {
            if (!viewModel.isNew) {
                SytIconButton(
                    R.drawable.ic_trash_2,
                    stringResource(R.string.settings_delete_rule),
                    { deleting = true },
                    iconSize = 22.dp,
                    enabled = !viewModel.locked,
                )
            }
        }
        NameField(viewModel.name, viewModel::onNameChange)
        TypeSelector(viewModel.type, viewModel::onTypeChange)
        TargetsSection(viewModel.targets, viewModel.labels, onPickApps)

        if (viewModel.type != RuleType.DoNotDisturb) {
            SectionLabel(stringResource(R.string.editor_slots))
            viewModel.slots.forEachIndexed { index, scheduled ->
                Slot(
                    scheduled,
                    onEditTime = { isStart -> editing = index to isStart },
                    onToggleDay = { viewModel.toggleDay(index, it) },
                    onRemove = { viewModel.removeSlot(index) },
                )
            }
            TextButton(onClick = viewModel::addSlot, contentPadding = PaddingValues(0.dp)) {
                SytIcon(R.drawable.ic_plus, Modifier.padding(end = 10.dp), tint = SytColors.Blue, size = 20.dp)
                Text(stringResource(R.string.editor_add_slot), style = SytType.BodyStrong)
            }
        } else {
            Hint(stringResource(R.string.editor_do_not_disturb_hint), Modifier.padding(top = 32.dp))
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.settings_delete_rule_title)) },
            text = { Text(stringResource(R.string.settings_delete_rule_message, viewModel.storedName)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    viewModel.delete()
                }) { Text(stringResource(R.string.settings_delete_rule_confirm)) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.settings_cancel)) } },
        )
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

/** The name of the rule, written where the title of the screen goes. */
@Composable
private fun NameField(name: String, onNameChange: (String) -> Unit) {
    val style = SytType.Title
    BasicTextField(
        value = name,
        onValueChange = onNameChange,
        textStyle = style.copy(color = SytColors.Text),
        cursorBrush = SolidColor(SytColors.Blue),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp),
        decorationBox = { field ->
            Box {
                if (name.isEmpty()) Text(stringResource(R.string.editor_name), style = style, color = SytColors.Blocked)
                field()
            }
        },
    )
}

@Composable
private fun TypeSelector(selected: RuleType, onSelect: (RuleType) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(SytColors.Surface, RoundedCornerShape(12.dp))
            .padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RuleType.entries.sortedBy { it.order }.forEach { type ->
            val isSelected = type == selected
            val full = stringResource(type.label)
            val color = if (isSelected) SytColors.Text else SytColors.Tertiary
            Column(
                Modifier.weight(1f).fillMaxHeight()
                    .background(if (isSelected) SytColors.Track else Color.Transparent, RoundedCornerShape(8.dp))
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(type) }
                    .semantics { contentDescription = full }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SytIcon(type.icon, tint = color)
                Text(stringResource(type.shortLabel), color = color, style = SytType.Small, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Slot(
    scheduled: ScheduledSlot,
    onEditTime: (isStart: Boolean) -> Unit,
    onToggleDay: (DayOfWeek) -> Unit,
    onRemove: () -> Unit,
) {
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    val start = scheduled.slot.start.format(time)
    val end = scheduled.slot.end.format(time)
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val timeStyle = slotTimeStyle(start, end, maxWidth - SLOT_ARROW - SLOT_GAP * 2)
                // With a large font the end still goes under the start.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(SLOT_GAP),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val changeStart = stringResource(R.string.editor_change_start)
                    Text(start, Modifier.clickable(onClickLabel = changeStart, role = Role.Button) { onEditTime(true) }, style = timeStyle)
                    SytIcon(R.drawable.ic_arrow_right, tint = SytColors.Tertiary, size = SLOT_ARROW)
                    val changeEnd = stringResource(R.string.editor_change_end)
                    Text(end, Modifier.clickable(onClickLabel = changeEnd, role = Role.Button) { onEditTime(false) }, style = timeStyle)
                }
            }
            SytIconButton(R.drawable.ic_x, stringResource(R.string.editor_remove_slot), onRemove, Modifier.toEdge())
        }
        val letters = stringArrayResource(R.array.day_letters)
        val names = stringArrayResource(R.array.day_names)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            DayOfWeek.entries.forEach { day ->
                val isOn = day in scheduled.days
                Box(
                    Modifier.padding(vertical = 2.dp).defaultMinSize(44.dp, 44.dp)
                        .background(if (isOn) SytColors.Text else SytColors.Surface, CircleShape)
                        .toggleable(value = isOn, role = Role.Checkbox) { onToggleDay(day) }
                        .semantics { contentDescription = names[day.ordinal] },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        letters[day.ordinal],
                        Modifier.clearAndSetSemantics {},
                        color = if (isOn) SytColors.Background else SytColors.Secondary,
                        style = SytType.BodyStrong,
                    )
                }
            }
        }
        Hint(scheduled.summary(resources, time))
    }
}

private val SLOT_ARROW = 20.dp
private val SLOT_GAP = 8.dp
private val SLOT_SMALLEST = 24.sp

/** The size of the times of a slot: the design's, or what it takes for [start] and [end] to fit in [available]. */
@Composable
private fun slotTimeStyle(start: String, end: String, available: Dp): TextStyle {
    val design = SytType.Question.copy(lineHeight = 44.sp)
    val measurer = rememberTextMeasurer()
    val needed = measurer.measure(start, design).size.width + measurer.measure(end, design).size.width
    val room = with(LocalDensity.current) { available.toPx() }
    if (needed <= room) return design
    // A little under, as letters don't scale exactly with their size.
    val size = (design.fontSize.value * room / needed * 0.98f).coerceAtLeast(SLOT_SMALLEST.value)
    return design.copy(fontSize = size.sp)
}

private val RuleType.order: Int
    get() = when (this) {
        RuleType.BlockDuring -> 0
        RuleType.AllowOnly -> 1
        RuleType.DoNotDisturb -> 2
    }

private val RuleType.shortLabel: Int
    get() = when (this) {
        RuleType.BlockDuring -> R.string.editor_type_block
        RuleType.AllowOnly -> R.string.editor_type_allow
        RuleType.DoNotDisturb -> R.string.rule_type_do_not_disturb
    }

@Composable
internal fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onConfirm: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(
        initial.hour,
        initial.minute,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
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
