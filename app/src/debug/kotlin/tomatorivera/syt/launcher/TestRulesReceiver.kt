package tomatorivera.syt.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.storedName
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.isValidMinReasonLength
import tomatorivera.syt.launcher.rules.validate
import tomatorivera.syt.launcher.rules.validateManualBlock

/**
 * Test build only: loads and clears rules, manual blocks and reason prompts, sets notification levels, confirms and forgets the
 * initial notification choice and ages filtered notifications, from `adb shell am broadcast` (see "Pruebas por comando" in docs/desarrollo.md).
 * The manifest protects it with `android.permission.DUMP`, which `adb shell` has and ordinary apps don't.
 */
class TestRulesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repository = context.sytApplication.ruleRepository
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val log = DiagnosticLog.current
            var message = "ok"
            try {
                when (intent.action) {
                    ACTION_ADD_RULE -> {
                        // Validated without the essential apps on purpose: a rule left over from before they were
                        // essential can be loaded, to check that the engine ignores its essential targets.
                        val rule = intent.getStringExtra(EXTRA_RULE)?.let(::parseTestRule)
                        val errors = rule?.let(::validate)
                        if (rule == null || errors.isNullOrEmpty().not()) {
                            message = "invalid rule: ${errors ?: "unreadable"}"
                        } else {
                            val id = repository.save(rule)
                            message = "rule $id saved"
                        }
                    }
                    ACTION_ADD_MANUAL_BLOCK -> message = addManualBlock(context.sytApplication, intent.getStringExtra(EXTRA_BLOCK))
                    ACTION_CLEAR_MANUAL_BLOCKS -> {
                        val deleted = context.sytApplication.manualBlockRepository.deleteAll()
                        message = "$deleted manual blocks deleted"
                    }
                    ACTION_ADD_REASON_PROMPT ->
                        message = addReasonPrompts(context.sytApplication, intent.getStringExtra(EXTRA_TARGETS))
                    ACTION_CLEAR_REASON_PROMPTS -> {
                        context.sytApplication.reasonRepository.unmarkAll()
                        message = "reason prompts removed"
                    }
                    ACTION_SET_MIN_REASON_LENGTH ->
                        message = setMinReasonLength(context.sytApplication, intent.getIntExtra(EXTRA_LENGTH, 0))
                    ACTION_SET_NOTIFICATION_LEVEL ->
                        message = setNotificationLevel(context.sytApplication, intent.getStringExtra(EXTRA_LEVEL))
                    ACTION_CONFIRM_NOTIFICATION_CHOICE ->
                        message = confirmNotificationChoice(context.sytApplication, intent.getStringExtra(EXTRA_APPS))
                    ACTION_FORGET_NOTIFICATION_CHOICE -> {
                        context.sytApplication.notificationRepository.forgetInitialChoice()
                        message = "initial choice forgotten"
                    }
                    ACTION_AGE_NOTIFICATIONS ->
                        message = ageNotifications(context.sytApplication, intent.getIntExtra(EXTRA_DAYS, 0))
                    ACTION_REQUEST_DELETE_RULES -> message = requestDeletion(context.sytApplication)
                    ACTION_CLEAR_RULES -> {
                        val rules = repository.rules.first()
                        rules.forEach { repository.delete(it.id) }
                        message = "${rules.size} rules deleted"
                    }
                }
            } catch (e: SQLiteException) {
                log.error(LogComponent.Database, "Test rules command failed", e)
                message = "failed: ${e.message}"
            }
            log.info(LogComponent.Rules, "Test command ${intent.action}: $message")
            pending.resultData = message
            pending.finish()
        }
    }

    /** Asks to delete every rule as the real screen does, so a loosening change is left pending. */
    private suspend fun requestDeletion(app: SytApplication): String =
        app.ruleRepository.rules.first()
            .map { "rule ${it.id}: ${app.configChanges.submit(DeleteRule(it.id))}" }
            .joinToString()
            .ifEmpty { "no rules" }

    /** Marks apps and sites as the real screen does: essential apps are rejected. */
    private suspend fun addReasonPrompts(app: SytApplication, spec: String?): String {
        val targets = spec?.let(::parseTestReasonTargets) ?: return "invalid reason prompt: unreadable"
        if (targets.any { it in app.essentialApps.refresh() }) return "invalid reason prompt: essential target"
        app.reasonRepository.mark(targets)
        return "reason prompt saved for ${targets.size} targets"
    }

    private suspend fun setMinReasonLength(app: SytApplication, length: Int): String {
        if (!isValidMinReasonLength(length)) return "invalid minimum length: $length"
        app.reasonRepository.setMinLength(length)
        return "minimum reason length $length"
    }

    /** Sets the notification level of an app at once, whatever it was. */
    private suspend fun setNotificationLevel(app: SytApplication, spec: String?): String {
        val (target, level) = spec?.let(::parseTestNotificationLevel) ?: return "invalid notification level: unreadable"
        if (target.packageName == app.packageName) return "invalid notification level: syt itself"
        app.notificationRepository.setLevel(target, level)
        return "notification level of ${target.packageName} set to ${level.storedName}"
    }

    /** Confirms the initial choice as the real screen does: only once. The apps that notify are separated by commas. */
    private suspend fun confirmNotificationChoice(app: SytApplication, spec: String?): String {
        val packages = spec?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: return "invalid initial choice: unreadable"
        val notifying = packages.map { Target.App(it) }.toSet()
        if (!app.configChanges.confirmInitialNotificationChoice(notifying)) return "invalid initial choice: already made"
        return "initial choice made with ${notifying.size} apps that notify"
    }

    /**
     * Stores the filtered notifications again as posted and stored [days] earlier, to check their expiry without waiting or
     * moving the phone's clock: saving each one deletes what has expired.
     */
    private suspend fun ageNotifications(app: SytApplication, days: Int): String {
        if (days <= 0) return "invalid age: $days days"
        val repository = app.notificationRepository
        val stored = repository.filtered(Instant.EPOCH).first()
        for (notification in stored) {
            val age = Duration.ofDays(days.toLong()).toMillis()
            val aged = notification.copy(postedAt = notification.postedAt - age, storedAt = notification.storedAt - age)
            repository.saveFiltered(aged, repository.linkOf(notification.key))
        }
        return "${stored.size} notifications made $days days older"
    }

    /** Starts a manual block as the real screen does, with its validation; the test build can also delete them. */
    private suspend fun addManualBlock(app: SytApplication, spec: String?): String {
        val block = spec?.let(::parseTestManualBlock) ?: return "invalid manual block: unreadable"
        val now = LocalDateTime.now(app.clock)
        val end = now.plusMinutes(block.minutes)
        val errors = validateManualBlock(block.targets, end, now, app.essentialApps.targets)
        if (errors.isNotEmpty()) return "invalid manual block: $errors"
        val id = app.manualBlockRepository.create(block.targets, now, end)
        return "manual block $id saved until $end"
    }

    companion object {
        const val ACTION_ADD_RULE = "tomatorivera.syt.launcher.ADD_RULE"
        const val ACTION_CLEAR_RULES = "tomatorivera.syt.launcher.CLEAR_RULES"
        const val ACTION_REQUEST_DELETE_RULES = "tomatorivera.syt.launcher.REQUEST_DELETE_RULES"
        const val ACTION_ADD_MANUAL_BLOCK = "tomatorivera.syt.launcher.ADD_MANUAL_BLOCK"
        const val ACTION_CLEAR_MANUAL_BLOCKS = "tomatorivera.syt.launcher.CLEAR_MANUAL_BLOCKS"
        const val ACTION_ADD_REASON_PROMPT = "tomatorivera.syt.launcher.ADD_REASON_PROMPT"
        const val ACTION_CLEAR_REASON_PROMPTS = "tomatorivera.syt.launcher.CLEAR_REASON_PROMPTS"
        const val ACTION_SET_MIN_REASON_LENGTH = "tomatorivera.syt.launcher.SET_MIN_REASON_LENGTH"
        const val ACTION_SET_NOTIFICATION_LEVEL = "tomatorivera.syt.launcher.SET_NOTIFICATION_LEVEL"
        const val ACTION_AGE_NOTIFICATIONS = "tomatorivera.syt.launcher.AGE_NOTIFICATIONS"
        const val ACTION_CONFIRM_NOTIFICATION_CHOICE = "tomatorivera.syt.launcher.CONFIRM_NOTIFICATION_CHOICE"
        const val ACTION_FORGET_NOTIFICATION_CHOICE = "tomatorivera.syt.launcher.FORGET_NOTIFICATION_CHOICE"
        const val EXTRA_APPS = "apps"
        const val EXTRA_DAYS = "days"
        const val EXTRA_LEVEL = "level"
        const val EXTRA_TARGETS = "targets"
        const val EXTRA_LENGTH = "length"
        const val EXTRA_RULE = "rule"
        const val EXTRA_BLOCK = "block"
    }
}
