package tomatorivera.syt.launcher

import android.content.Context
import android.content.res.Resources
import android.widget.Toast
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import tomatorivera.syt.launcher.rules.AddReasonPrompt
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.CreateManualBlock
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.ExtendManualBlock
import tomatorivera.syt.launcher.rules.RemoveReasonPrompt
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.SaveRule
import tomatorivera.syt.launcher.rules.SetMinReasonLength
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.rules.UNDO_WINDOW
import tomatorivera.syt.launcher.ui.timeFormatter

private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM")

/** What [request] changes, in words. A rule is named as the request has it, or else as it is stored in [rules]. */
fun Resources.changeText(request: ChangeRequest, rules: List<Rule>, labels: Map<String, String>, time: DateTimeFormatter): String {
    fun name(id: Long) = rules.firstOrNull { it.id == id }?.name ?: getString(R.string.change_unknown_rule)
    return when (request) {
        is SaveRule -> getString(
            if (request.rule.id == Rule.NEW_ID) R.string.change_create_rule else R.string.change_edit_rule,
            request.rule.name,
        )
        is DeleteRule -> getString(R.string.change_delete_rule, name(request.ruleId))
        is SetRuleActive -> getString(
            if (request.isActive) R.string.change_activate_rule else R.string.change_deactivate_rule,
            name(request.ruleId),
        )
        is AddReasonPrompt -> getString(R.string.change_add_reason_prompt, targetText(request.target, labels))
        is RemoveReasonPrompt -> getString(R.string.change_remove_reason_prompt, targetText(request.target, labels))
        is SetMinReasonLength ->
            getQuantityString(R.plurals.change_min_reason_length, request.length, request.length)
        is SetNotificationLevel -> getString(
            R.string.change_set_notification_level,
            targetText(request.app, labels),
            getString(request.level.label),
        )
        is CreateManualBlock -> getString(
            R.string.change_create_manual_block,
            request.targets.map { targetText(it, labels) }.sorted().joinToString(),
        )
        is ExtendManualBlock -> getString(R.string.change_extend_manual_block, request.end.format(time))
    }
}

/** How long is left, down to the second, for a countdown. */
fun Resources.countdownText(left: Duration): String {
    val shown = if (left.isNegative) Duration.ZERO else left
    return if (shown.toHours() > 0) {
        getString(R.string.countdown_hours, shown.toHours(), shown.toMinutesPart(), shown.toSecondsPart())
    } else {
        getString(R.string.countdown_minutes, shown.toMinutes(), shown.toSecondsPart())
    }
}

/**
 * Tells the user what happened to the requests of one action, as a toast, which outlives the screen that asked. What
 * waits is told over what was applied, and what could not be done over both.
 */
fun Context.announceChanges(results: List<ChangeResult>, zone: ZoneId) {
    if (results.isEmpty()) return
    val delayed = results.filterIsInstance<ChangeResult.Delayed>().maxByOrNull { it.dueAt }
    val text = when {
        ChangeResult.Locked in results -> getString(R.string.change_locked)
        ChangeResult.Missing in results -> getString(R.string.change_missing)
        ChangeResult.Expired in results -> getString(R.string.change_expired)
        ChangeResult.Cancelled in results -> getString(R.string.change_cancelled)
        delayed != null -> {
            val due = LocalDateTime.ofInstant(delayed.dueAt, zone)
            getString(R.string.change_delayed, due.format(DATE_FORMAT), due.format(timeFormatter()))
        }
        else -> appliedText(results)
    }
    Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
}

private fun Context.appliedText(results: List<ChangeResult>): String {
    val undoable = results.filterIsInstance<ChangeResult.Undoable>()
    val cancelledWait = ChangeResult.AppliedCancellingWait in results || undoable.any { it.cancelledWait }
    if (undoable.isEmpty()) {
        return getString(if (cancelledWait) R.string.change_applied_cancelling_wait else R.string.change_applied)
    }
    val minutes = UNDO_WINDOW.toMinutes().toInt()
    val text = if (cancelledWait) R.plurals.change_applied_undoable_cancelling_wait else R.plurals.change_applied_undoable
    return resources.getQuantityString(text, minutes, minutes)
}
