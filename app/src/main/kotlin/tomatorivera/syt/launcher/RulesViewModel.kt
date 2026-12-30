package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.ChangedEntity
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.entity
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.SetRuleActive

/** The list of rules. `null` until the first read of the database. */
class RulesViewModel(
    repository: RuleRepository,
    private val changes: ConfigChanges,
    private val clock: Clock,
    private val announce: (List<ChangeResult>) -> Unit,
) : ViewModel() {
    val rules: StateFlow<List<Rule>?> =
        repository.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** The pending change of each rule that has one. */
    val pendingChanges: StateFlow<Map<Long, PendingChange>> = changes.pending
        .map { pending ->
            pending.mapNotNull { change -> (change.request.entity as? ChangedEntity.OfRule)?.let { it.ruleId to change } }.toMap()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    /** The current time, for how long is left. */
    fun now(): Instant = clock.instant()

    /** Flipping a switch whose change already waits chooses the value in force again, which cancels the wait. */
    fun setActive(rule: Rule, isActive: Boolean) {
        val waiting = pendingChanges.value[rule.id]?.request
        val wanted = if (waiting == SetRuleActive(rule.id, isActive)) rule.isActive else isActive
        submit(SetRuleActive(rule.id, wanted))
    }

    private fun submit(request: ChangeRequest) {
        viewModelScope.launch { announce(listOf(changes.submit(request))) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** What [RulesViewModel] is made of, for the screens that use it. */
fun SytApplication.rulesViewModel() =
    RulesViewModel(ruleRepository, configChanges, clock) { announceChanges(it, clock.zone) }
