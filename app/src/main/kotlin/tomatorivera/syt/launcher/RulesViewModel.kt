package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.Rule

/** The list of rules in Settings. `null` until the first read of the database. */
class RulesViewModel(private val repository: RuleRepository, private val log: DiagnosticLog) : ViewModel() {
    val rules: StateFlow<List<Rule>?> =
        repository.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun setActive(rule: Rule, isActive: Boolean) {
        viewModelScope.launch {
            repository.setActive(rule.id, isActive)
            log.info(LogComponent.Rules, "Rule ${rule.id} ${if (isActive) "activated" else "deactivated"}")
        }
    }

    fun delete(rule: Rule) {
        viewModelScope.launch {
            repository.delete(rule.id)
            log.info(LogComponent.Rules, "Rule ${rule.id} deleted")
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
