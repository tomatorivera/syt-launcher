package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.rules.AddReasonPrompt
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.ChangedEntity
import tomatorivera.syt.launcher.rules.RemoveReasonPrompt
import tomatorivera.syt.launcher.rules.SetMinReasonLength
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.isValidMinReasonLength
import tomatorivera.syt.launcher.rules.lockedEntities

/** The "Pedido de razón" screen: the marked targets and the minimum length of a reason. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReasonPromptsViewModel(
    private val repository: ReasonRepository,
    installedApps: InstalledApps,
    private val changes: ConfigChanges,
    private val announce: (List<ChangeResult>) -> Unit,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** `null` until the first read. */
    val targets: StateFlow<List<Target>?> = repository.prompts
        .map { prompts -> prompts.map { it.target } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val pendingEntities = changes.pending.map(::lockedEntities)

    /** The marked targets with a pending change, which can't be changed until it is applied or cancelled. */
    val lockedTargets: StateFlow<Set<Target>> = pendingEntities
        .map { entities -> entities.filterIsInstance<ChangedEntity.OfReasonPrompt>().map { it.target }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val minLengthLocked: StateFlow<Boolean> = pendingEntities
        .map { ChangedEntity.MinReasonLength in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** Visible name of each installed app, to show them instead of their package. */
    var labels by mutableStateOf(emptyMap<String, String>())
        private set

    /** What is in the minimum length field. */
    var minLengthText by mutableStateOf("")
        private set

    /** Whether the last value the user tried to save was not accepted. */
    var minLengthRejected by mutableStateOf(false)
        private set

    /** How many saves were made: each one reads the minimum again. */
    private val saves = MutableStateFlow(0)

    init {
        // Whatever changes the minimum (a save, an undo, a pending change applying) shows in the field. A save starts
        // reading again, in the same reading that follows later changes: the field may differ from the stored minimum,
        // and one read apart could show a value whose undo this one never notices.
        viewModelScope.launch {
            saves.flatMapLatest { repository.minLength.distinctUntilChanged() }.collect(::showMinLength)
        }
        viewModelScope.launch {
            labels = withContext(ioDispatcher) { installedApps.list().associate { it.packageName to it.label } }
        }
    }

    /** The picker returns the whole selection: the new targets are marked and the missing ones unmarked. */
    fun onTargetsPicked(picked: Set<Target>) {
        viewModelScope.launch {
            val current = repository.prompts.first().map { it.target }.toSet()
            val requests = (picked - current).map(::AddReasonPrompt) + (current - picked).map(::RemoveReasonPrompt)
            announce(requests.map { changes.submit(it) })
        }
    }

    fun unmark(target: Target) {
        submit(RemoveReasonPrompt(target))
    }

    private fun submit(request: ChangeRequest) {
        viewModelScope.launch { announce(listOf(changes.submit(request))) }
    }

    fun onMinLengthTextChange(value: String) {
        minLengthText = value
        minLengthRejected = false
    }

    fun saveMinLength() {
        val length = minLengthText.trim().toIntOrNull()
        if (length == null || !isValidMinReasonLength(length)) {
            minLengthRejected = true
            return
        }
        viewModelScope.launch {
            announce(listOf(changes.submit(SetMinReasonLength(length))))
            // A change that waits leaves the minimum as it was.
            saves.value++
        }
    }

    private fun showMinLength(length: Int) {
        minLengthText = length.toString()
        minLengthRejected = false
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
