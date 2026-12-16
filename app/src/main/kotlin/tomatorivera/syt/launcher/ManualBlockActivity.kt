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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.format.DateTimeFormatter
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.ManualBlockError

/** Starts a manual block, or extends the one whose id comes in [EXTRA_BLOCK_ID]. */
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
                ManualBlockScreen(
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
        const val EXTRA_BLOCK_ID = "manual_block_id"
    }
}

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun ManualBlockScreen(viewModel: ManualBlockViewModel, onPickApps: () -> Unit, onCancel: () -> Unit) {
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val title = if (viewModel.isExtension) R.string.manual_block_extend_title else R.string.manual_block_title
            Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)

            Text(stringResource(R.string.editor_apps), style = MaterialTheme.typography.titleMedium)
            viewModel.packages.map { viewModel.labels[it] ?: it }.sorted().forEach { Text(it) }
            // The apps of a block in progress can't change, only how long it lasts.
            if (!viewModel.isExtension) {
                OutlinedButton(onClick = onPickApps) { Text(stringResource(R.string.editor_choose_apps)) }
            }

            Text(stringResource(R.string.manual_block_end_time), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { choosingTime = true }) { Text(viewModel.time.format(TIME_FORMAT)) }
            Text(viewModel.preview().text(LocalResources.current))

            viewModel.errors.forEach { error -> Text(errorText(error), color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val confirm = if (viewModel.isExtension) R.string.manual_block_extend else R.string.manual_block_start
                Button(onClick = viewModel::save) { Text(stringResource(confirm)) }
                OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) }
            }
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

@Composable
private fun errorText(error: ManualBlockError): String =
    when (error) {
        ManualBlockError.NoTargets -> stringResource(R.string.manual_block_error_no_targets)
        ManualBlockError.EndNotInTheFuture -> stringResource(R.string.manual_block_error_end_not_in_the_future)
        ManualBlockError.EndTooFar -> stringResource(R.string.manual_block_error_end_too_far)
        ManualBlockError.EndNotLater -> stringResource(R.string.manual_block_error_end_not_later)
        is ManualBlockError.EssentialTargets -> stringResource(R.string.error_essential_targets)
    }
