package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.Rule

/** The "Cambios pendientes" section of Settings. */
class ChangesViewModel(
    private val changes: ConfigChanges,
    ruleRepository: RuleRepository,
    private val clock: Clock,
) : ViewModel() {
    val pending: StateFlow<List<PendingChange>> =
        changes.pending.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The stored rules, to name the ones the changes are about. */
    val rules: StateFlow<List<Rule>> =
        ruleRepository.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The current time, for the countdowns. */
    fun now(): Instant = clock.instant()

    fun cancel(change: PendingChange) {
        viewModelScope.launch { changes.cancel(change.id) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
