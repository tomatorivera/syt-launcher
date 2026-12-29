package tomatorivera.syt.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay
import tomatorivera.syt.launcher.rules.DeleteManualBlock
import tomatorivera.syt.launcher.rules.RestoreRule
import tomatorivera.syt.launcher.rules.entity
import tomatorivera.syt.launcher.rules.isLocked
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

/** The changes waiting to be applied, each with how long is left and a way to cancel it. */
@Composable
fun PendingChangesSection(viewModel: ChangesViewModel) {
    val pending by viewModel.pending.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    val now = countdownNow(viewModel::now, ticking = pending.isNotEmpty())
    Text(
        text = stringResource(R.string.settings_pending_changes),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    if (pending.isEmpty()) Text(stringResource(R.string.settings_pending_changes_empty))
    pending.forEach { change ->
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(resources.changeText(change.request, rules, viewModel.labels, time))
                val left = resources.countdownText(Duration.between(now, change.dueAt))
                Text(stringResource(R.string.pending_change_applies_in, left), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { viewModel.cancel(change) }) { Text(stringResource(R.string.settings_cancel_change)) }
        }
    }
}

/** The tightening changes still inside their window, each with how long is left to undo it. */
@Composable
fun UndoSection(viewModel: ChangesViewModel) {
    val windows by viewModel.undoWindows.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    val now = countdownNow(viewModel::now, ticking = windows.isNotEmpty())
    // The creation of a manual block is cancelled from its own row.
    val shown = windows.filter { it.isOpenAt(now) && it.revert !is DeleteManualBlock }
    Text(
        text = stringResource(R.string.settings_undo),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    if (shown.isEmpty()) Text(stringResource(R.string.settings_undo_empty))
    shown.forEach { window ->
        val locked = isLocked(window.revert.entity, pending)
        // A deleted rule is only named by what would bring it back.
        val names = rules + listOfNotNull((window.revert as? RestoreRule)?.rule)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(resources.changeText(window.request, names, viewModel.labels, time))
                val left = resources.countdownText(Duration.between(now, window.expiresAt))
                Text(stringResource(R.string.undo_time_left, left), style = MaterialTheme.typography.bodySmall)
                if (locked) Text(stringResource(R.string.undo_locked), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { viewModel.undo(window) }, enabled = !locked) {
                Text(stringResource(R.string.settings_undo_change))
            }
        }
    }
}

/** [now], read again every second while [ticking] and the screen is visible. */
@Composable
internal fun countdownNow(now: () -> Instant, ticking: Boolean): Instant {
    var current by remember { mutableStateOf(now()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, ticking) {
        if (!ticking) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                current = now()
                delay(TICK_MS)
            }
        }
    }
    return current
}

private const val TICK_MS = 1_000L
