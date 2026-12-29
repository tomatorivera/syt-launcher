package tomatorivera.syt.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tomatorivera.syt.launcher.rules.DeleteManualBlock
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.ManualBlockError
import tomatorivera.syt.launcher.rules.UNDO_WINDOW
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SectionLabel
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

/** Starts a manual block, listing those in progress, or extends the one whose id comes in [EXTRA_BLOCK_ID]. */
class ManualBlockActivity : ComponentActivity() {
    private val viewModel: ManualBlockViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                ManualBlockViewModel(
                    blockId = intent.getLongExtra(EXTRA_BLOCK_ID, ManualBlock.NEW_ID),
                    repository = app.manualBlockRepository,
                    installedApps = app.installedApps,
                    essentialApps = app.essentialApps,
                    clock = app.clock,
                    changes = app.configChanges,
                    announce = { app.announceChanges(it, app.clock.zone) },
                )
            }
        }
    }

    private val blocksViewModel: ManualBlocksViewModel by viewModels {
        viewModelFactory {
            initializer { ManualBlocksViewModel(sytApplication.manualBlockRepository, sytApplication.installedApps, sytApplication.clock) }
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
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    AppPickerActivity.targetsIn(result.data)?.let(viewModel::onTargetsPicked)
                }
                LaunchedEffect(viewModel.saved) { if (viewModel.saved) finish() }
                ManualBlockScreen(
                    viewModel,
                    blocksViewModel,
                    changesViewModel,
                    onPickApps = {
                        picker.launch(AppPickerActivity.intent(this, viewModel.targets))
                    },
                    onExtend = ::extend,
                    onBack = ::finish,
                )
            }
        }
    }

    private fun extend(id: Long) {
        startActivity(Intent(this, ManualBlockActivity::class.java).putExtra(EXTRA_BLOCK_ID, id))
    }

    companion object {
        const val EXTRA_BLOCK_ID = "manual_block_id"
    }
}

@Composable
private fun ManualBlockScreen(
    viewModel: ManualBlockViewModel,
    blocksViewModel: ManualBlocksViewModel,
    changesViewModel: ChangesViewModel,
    onPickApps: () -> Unit,
    onExtend: (Long) -> Unit,
    onBack: () -> Unit,
) {
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    SytScreen(
        bottom = {
            viewModel.errors.forEach { error ->
                Text(errorText(error), Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.error)
            }
            if (!viewModel.isExtension) {
                val minutes = UNDO_WINDOW.toMinutes().toInt()
                Hint(
                    pluralStringResource(R.plurals.manual_block_cancel_window, minutes, minutes),
                    Modifier.padding(bottom = 16.dp),
                )
            }
            SytButton(
                stringResource(if (viewModel.isExtension) R.string.manual_block_extend else R.string.manual_block_start),
                viewModel::save,
                icon = R.drawable.ic_lock,
                kind = SytButtonKind.Accent,
            )
        },
    ) {
        BackBar(onBack)
        val title = if (viewModel.isExtension) R.string.manual_block_extend_title else R.string.manual_block_title
        ScreenTitle(stringResource(title), Modifier.padding(top = 12.dp))
        if (!viewModel.isExtension) BlocksInProgress(blocksViewModel, changesViewModel, onExtend)

        // The apps of a block in progress can't change, only how long it lasts.
        TargetsSection(viewModel.targets, viewModel.labels, onPickApps.takeUnless { viewModel.isExtension })

        SectionLabel(stringResource(R.string.manual_block_until))
        val changeEnd = stringResource(R.string.manual_block_end_time)
        Text(
            viewModel.time.format(time),
            Modifier.clickable(onClickLabel = changeEnd, role = Role.Button) { choosingTime = true },
            color = SytColors.White,
            style = SytType.Hero.copy(fontSize = 64.sp, lineHeight = 72.sp, letterSpacing = (-2.6).sp),
        )
        Row(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SytIcon(R.drawable.ic_hourglass, size = 17.dp)
            Text(viewModel.preview().text(resources, time), color = SytColors.Secondary, style = SytType.BodyStrong)
        }
    }
    if (choosingTime) {
        TimeDialog(
            initial = viewModel.time,
            onDismiss = { choosingTime = false },
            onConfirm = {
                viewModel.onTimeChange(it)
                choosingTime = false
            },
        )
    }
}

/**
 * The manual blocks in progress, each with its end and a way to extend it. A block can only be cancelled inside the
 * undo window of its creation.
 */
@Composable
private fun BlocksInProgress(viewModel: ManualBlocksViewModel, changes: ChangesViewModel, onExtend: (Long) -> Unit) {
    val blocks by viewModel.manualBlocks.collectAsState()
    val windows by changes.undoWindows.collectAsState()
    val now = countdownNow(changes::now, ticking = windows.isNotEmpty())
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    SectionLabel(stringResource(R.string.manual_block_in_progress))
    val loaded = blocks.orEmpty()
    if (loaded.isEmpty()) Hint(stringResource(R.string.settings_manual_blocks_empty))
    loaded.forEach { block ->
        val window = windows.firstOrNull { it.isOpenAt(now) && it.revert == DeleteManualBlock(block.id) }
        // The buttons go under the text, which keeps the whole width with a large font.
        ItemRow(
            title = block.targets.map { resources.targetText(it, viewModel.labels) }.sorted().joinToString(),
            details = {
                Hint(untilText(block.end, viewModel.isToday(block.end), resources, time))
                Row {
                    window?.let {
                        TextButton(onClick = { changes.undo(it) }) { Text(stringResource(R.string.settings_cancel_manual_block)) }
                    }
                    TextButton(onClick = { onExtend(block.id) }) { Text(stringResource(R.string.settings_extend_manual_block)) }
                }
            },
        )
    }
}

@Composable
private fun errorText(error: ManualBlockError): String =
    when (error) {
        ManualBlockError.NoTargets -> stringResource(R.string.manual_block_error_no_targets)
        ManualBlockError.EndNotInTheFuture -> stringResource(R.string.manual_block_error_end_not_in_the_future)
        ManualBlockError.EndTooFar -> stringResource(R.string.manual_block_error_end_too_far)
        ManualBlockError.EndNotLater -> stringResource(R.string.manual_block_error_end_not_later)
        is ManualBlockError.EssentialTargets -> stringResource(R.string.error_essential_targets)
    }
