package tomatorivera.syt.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import tomatorivera.syt.launcher.rules.AddReasonPrompt
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.CreateManualBlock
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.ExtendManualBlock
import tomatorivera.syt.launcher.rules.RemoveReasonPrompt
import tomatorivera.syt.launcher.rules.RestoreRule
import tomatorivera.syt.launcher.rules.SaveRule
import tomatorivera.syt.launcher.rules.SetMinReasonLength
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.rules.entity
import tomatorivera.syt.launcher.rules.isLocked
import tomatorivera.syt.launcher.rules.undoableEntries
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.rememberTimeFormatter
import tomatorivera.syt.launcher.ui.toEdge

/** What a change is about: each one has a screen, which shows its own changes. */
enum class ChangeTopic { Rules, ManualBlock, ReasonPrompts, Notifications }

private val ChangeRequest.topic: ChangeTopic
    get() = when (this) {
        is SaveRule, is DeleteRule, is SetRuleActive -> ChangeTopic.Rules
        is CreateManualBlock, is ExtendManualBlock -> ChangeTopic.ManualBlock
        is AddReasonPrompt, is RemoveReasonPrompt, is SetMinReasonLength -> ChangeTopic.ReasonPrompts
        is SetNotificationLevel -> ChangeTopic.Notifications
    }

/** Both sections, as the screen of one [topic] shows them above its own content. */
@Composable
fun TopicChanges(viewModel: ChangesViewModel, topic: ChangeTopic) {
    Column(Modifier.padding(bottom = 8.dp)) {
        PendingChanges(viewModel, topic)
        UndoableChanges(viewModel, topic)
    }
}

/** The changes waiting to be applied, each with how long is left and a way to cancel it; only [topic]'s, when given. */
@Composable
fun PendingChanges(viewModel: ChangesViewModel, topic: ChangeTopic? = null) {
    val all by viewModel.pending.collectAsState()
    val pending = all.filter { topic == null || it.request.topic == topic }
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
                Modifier.toEdge(),
                tint = SytColors.Blue,
                iconSize = 22.dp,
            )
        }
    }
}

/**
 * What can still be undone, one entry for each thing, with how long is left; only [topic]'s, when given. Which of its
 * open changes the undo takes back is up to [undoableEntries].
 */
@Composable
fun UndoableChanges(viewModel: ChangesViewModel, topic: ChangeTopic? = null) {
    val windows by viewModel.undoWindows.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    val now = countdownNow(viewModel::now, ticking = windows.isNotEmpty())
    val open = windows.filter { it.isOpenAt(now) }
    // A deleted rule is only named by what would bring it back.
    val names = rules + open.mapNotNull { (it.revert as? RestoreRule)?.rule ?: (it.revert as? SaveRule)?.rule }
    undoableEntries(open).filter { topic == null || it.request.topic == topic }.forEach { window ->
        val locked = isLocked(window.revert.entity, pending)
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
            SytIconButton(
                R.drawable.ic_undo_2,
                stringResource(R.string.settings_undo_change),
                { viewModel.undo(window) },
                Modifier.toEdge(),
                tint = SytColors.Blue,
                iconSize = 22.dp,
                enabled = !locked,
            )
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
