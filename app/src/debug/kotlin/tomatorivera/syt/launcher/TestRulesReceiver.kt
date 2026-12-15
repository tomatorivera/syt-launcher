package tomatorivera.syt.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.validate

/**
 * Test build only: loads and clears rules from `adb shell am broadcast` (see "Pruebas por comando" in the README).
 * The manifest protects it with `android.permission.DUMP`, which `adb shell` has and ordinary apps don't.
 */
class TestRulesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repository = (context.applicationContext as SytApplication).ruleRepository
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val log = DiagnosticLog.current
            var message = "ok"
            try {
                when (intent.action) {
                    ACTION_ADD_RULE -> {
                        val rule = intent.getStringExtra(EXTRA_RULE)?.let(::parseTestRule)
                        val errors = rule?.let(::validate)
                        if (rule == null || errors.isNullOrEmpty().not()) {
                            message = "invalid rule: ${errors ?: "unreadable"}"
                        } else {
                            val id = repository.save(rule)
                            message = "rule $id saved"
                        }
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

    companion object {
        const val ACTION_ADD_RULE = "tomatorivera.syt.launcher.ADD_RULE"
        const val ACTION_CLEAR_RULES = "tomatorivera.syt.launcher.CLEAR_RULES"
        const val EXTRA_RULE = "rule"
    }
}
