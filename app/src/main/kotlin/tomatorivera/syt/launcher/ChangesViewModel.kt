package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.UndoWindow

/** The changes of Settings that are not over yet: the pending ones and those that can be undone. */
class ChangesViewModel(
    private val changes: ConfigChanges,
    ruleRepository: RuleRepository,
    installedApps: InstalledApps,
    private val clock: Clock,
    private val announce: (List<ChangeResult>) -> Unit,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    val pending: StateFlow<List<PendingChange>> =
        changes.pending.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The changes that may still be undone; whether each still can is up to the current time. */
    val undoWindows: StateFlow<List<UndoWindow>> =
        changes.undoWindows.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The stored rules, to name the ones the changes are about. */
    val rules: StateFlow<List<Rule>> =
        ruleRepository.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Visible name of each installed app, to name the targets the changes are about. */
    var labels by mutableStateOf(emptyMap<String, String>())
        private set

    init {
        viewModelScope.launch {
            labels = withContext(ioDispatcher) { installedApps.list().associate { it.packageName to it.label } }
        }
    }

    /** The current time, for the countdowns. */
    fun now(): Instant = clock.instant()

    fun cancel(change: PendingChange) {
        viewModelScope.launch { changes.cancel(change.id) }
    }

    fun undo(window: UndoWindow) {
        viewModelScope.launch { announce(listOf(changes.undo(window.id))) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** What [ChangesViewModel] is made of, for the screens that use it. */
fun SytApplication.changesViewModel() = ChangesViewModel(
    configChanges,
    ruleRepository,
    installedApps,
    clock,
    announce = { announceChanges(it, clock.zone) },
)
