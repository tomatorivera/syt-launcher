package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.ChangedEntity
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.rules.lockedEntities

/** The list of rules in Settings. `null` until the first read of the database. */
class RulesViewModel(
    repository: RuleRepository,
    private val changes: ConfigChanges,
    private val announce: (List<ChangeResult>) -> Unit,
) : ViewModel() {
    val rules: StateFlow<List<Rule>?> =
        repository.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** The rules with a pending change, which can't be changed until it is applied or cancelled. */
    val lockedRules: StateFlow<Set<Long>> = changes.pending
        .map { pending -> lockedEntities(pending).filterIsInstance<ChangedEntity.OfRule>().map { it.ruleId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    fun setActive(rule: Rule, isActive: Boolean) {
        submit(SetRuleActive(rule.id, isActive))
    }

    fun delete(rule: Rule) {
        submit(DeleteRule(rule.id))
    }

    private fun submit(request: ChangeRequest) {
        viewModelScope.launch { announce(listOf(changes.submit(request))) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
