package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.rules.MIN_REASON_LENGTH_RANGE
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.PendingNote
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.TargetIcon
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge
import tomatorivera.syt.launcher.ui.toEdge

/** The targets that require a reason and the minimum length of one. */
class ReasonPromptsActivity : ComponentActivity() {
    private val viewModel: ReasonPromptsViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.reasonPromptsViewModel() } }
    }

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            AppPickerActivity.targetsIn(result.data)?.let(viewModel::onTargetsPicked)
        }
    }

    private val changesViewModel: ChangesViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.changesViewModel() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent {
            SytTheme {
                ReasonPromptsScreen(
                    viewModel,
                    changesViewModel,
                    onPickTargets = { picker.launch(AppPickerActivity.intent(this, it)) },
                    onBack = ::finish,
                )
            }
        }
    }

    // In case the alarm for a pending change didn't arrive, or arrives late.
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { sytApplication.configChanges.applyDue() }
    }
}

@Composable
private fun ReasonPromptsScreen(
    viewModel: ReasonPromptsViewModel,
    changesViewModel: ChangesViewModel,
    onPickTargets: (Set<Target>) -> Unit,
    onBack: () -> Unit,
) {
    val targets by viewModel.targets.collectAsState()
    val waiting by viewModel.waitingTargets.collectAsState()
    val resources = LocalResources.current
    val loaded = targets.orEmpty()
    SytScreen {
        BackBar(onBack) {
            // Not until the targets are read: the picker starts from them, and picking replaces them.
            SytIconButton(
                R.drawable.ic_plus,
                stringResource(R.string.settings_pick_reason_targets),
                { onPickTargets(loaded.toSet()) },
                tint = SytColors.Blue,
                iconSize = 22.dp,
                enabled = targets != null,
            )
        }
        ScreenTitle(stringResource(R.string.settings_reason_prompts), Modifier.padding(top = 12.dp, bottom = 16.dp))
        TopicChanges(changesViewModel, ChangeTopic.ReasonPrompts)
        if (loaded.isEmpty()) Hint(stringResource(R.string.settings_reason_prompts_empty))
        loaded.forEach { target ->
            val name = resources.targetText(target, viewModel.labels)
            ItemRow(
                title = name,
                leading = { TargetIcon(target) },
                details = {
                    if (target in waiting) PendingNote(stringResource(R.string.settings_rule_pending))
                },
            ) {
                // While its removal waits, the button goes back to what is in force.
                if (target in waiting) {
                    SytIconButton(
                        R.drawable.ic_undo_2,
                        stringResource(R.string.settings_keep_reason_prompt_of, name),
                        { viewModel.mark(target) },
                        Modifier.toEdge(),
                        tint = SytColors.Blue,
                    )
                } else {
                    SytIconButton(
                        R.drawable.ic_x,
                        stringResource(R.string.settings_remove_reason_prompt_of, name),
                        { viewModel.unmark(target) },
                        Modifier.toEdge(),
                    )
                }
            }
        }
        MinLength(viewModel)
    }
}

@Composable
private fun MinLength(viewModel: ReasonPromptsViewModel) {
    val waiting by viewModel.minLengthWaiting.collectAsState()
    val range = MIN_REASON_LENGTH_RANGE
    // With a change waiting, saving the value in force cancels it.
    val canSave = waiting || viewModel.hasUnsavedMinLength
    fun step(by: Int) {
        val current = viewModel.minLengthText.trim().toIntOrNull() ?: range.first
        viewModel.onMinLengthTextChange((current + by).coerceIn(range).toString())
    }
    val numberStyle = SytType.Number
    Row(Modifier.fillMaxWidth().padding(top = 32.dp), verticalAlignment = Alignment.Bottom) {
        BasicTextField(
            value = viewModel.minLengthText,
            onValueChange = viewModel::onMinLengthTextChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = numberStyle.copy(color = SytColors.Text),
            cursorBrush = SolidColor(SytColors.Blue),
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                Column {
                    Text(
                        stringResource(R.string.settings_min_reason_length),
                        color = SytColors.Tertiary,
                        style = SytType.Small,
                    )
                    field()
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepButton(R.drawable.ic_minus, stringResource(R.string.reason_min_down)) { step(-STEP) }
            StepButton(R.drawable.ic_plus, stringResource(R.string.reason_min_up)) { step(STEP) }
        }
    }
    if (viewModel.minLengthRejected) {
        Hint(
            stringResource(R.string.settings_min_reason_length_error, range.first, range.last),
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (waiting) PendingNote(stringResource(R.string.settings_rule_pending))
    SytButton(
        stringResource(R.string.settings_save_min_reason_length),
        viewModel::saveMinLength,
        Modifier.padding(top = 12.dp),
        kind = if (canSave) SytButtonKind.Light else SytButtonKind.Outlined,
        enabled = canSave,
    )
}

@Composable
private fun StepButton(icon: Int, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(52.dp).background(SytColors.Surface, RoundedCornerShape(10.dp)),
    ) {
        SytIcon(icon, tint = SytColors.Text, description = description)
    }
}

private const val STEP = 5
