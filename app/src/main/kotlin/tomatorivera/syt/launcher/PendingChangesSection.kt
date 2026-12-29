package tomatorivera.syt.launcher

import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

/** The changes waiting to be applied, each with how long is left and a way to cancel it. */
@Composable
fun PendingChanges(viewModel: ChangesViewModel) {
    val pending by viewModel.pending.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    val now = countdownNow(viewModel::now, ticking = pending.isNotEmpty())
    pending.forEach { change ->
        val left = resources.countdownText(Duration.between(now, change.dueAt))
        ItemRow(
            title = resources.changeText(change.request, rules, viewModel.labels, time),
            minHeight = 68.dp,
            leading = { SytIcon(R.drawable.ic_hourglass, tint = SytColors.Blue) },
            details = { Hint(stringResource(R.string.pending_change_applies_in, left)) },
        ) {
            SytIconButton(
                R.drawable.ic_x,
                stringResource(R.string.settings_cancel_change),
                { viewModel.cancel(change) },
                tint = SytColors.Blue,
                iconSize = 22.dp,
            )
        }
    }
}

/** The tightening changes still inside their window, each with how long is left to undo it. */
@Composable
fun UndoableChanges(viewModel: ChangesViewModel) {
    val windows by viewModel.undoWindows.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    val now = countdownNow(viewModel::now, ticking = windows.isNotEmpty())
    // The creation of a manual block is cancelled from its own row.
    windows.filter { it.isOpenAt(now) && it.revert !is DeleteManualBlock }.forEach { window ->
        val locked = isLocked(window.revert.entity, pending)
        // A deleted rule is only named by what would bring it back.
        val names = rules + listOfNotNull((window.revert as? RestoreRule)?.rule)
        val left = resources.countdownText(Duration.between(now, window.expiresAt))
        ItemRow(
            title = resources.changeText(window.request, names, viewModel.labels, time),
            minHeight = 68.dp,
            leading = { SytIcon(R.drawable.ic_check) },
            details = {
                Hint(stringResource(R.string.undo_time_left, left))
                if (locked) Hint(stringResource(R.string.undo_locked))
            },
        ) {
            val description = stringResource(R.string.settings_undo_change)
            IconButton(onClick = { viewModel.undo(window) }, enabled = !locked) {
                SytIcon(
                    R.drawable.ic_undo_2,
                    tint = if (locked) SytColors.Outline else SytColors.Blue,
                    description = description,
                )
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
