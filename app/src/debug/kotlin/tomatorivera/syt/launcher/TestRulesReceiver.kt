package tomatorivera.syt.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.validate
import tomatorivera.syt.launcher.rules.validateManualBlock

/**
 * Test build only: loads and clears rules and manual blocks from `adb shell am broadcast` (see "Pruebas por comando" in the README).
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
        const val ACTION_ADD_MANUAL_BLOCK = "tomatorivera.syt.launcher.ADD_MANUAL_BLOCK"
        const val ACTION_CLEAR_MANUAL_BLOCKS = "tomatorivera.syt.launcher.CLEAR_MANUAL_BLOCKS"
        const val EXTRA_RULE = "rule"
        const val EXTRA_BLOCK = "block"
    }
}
