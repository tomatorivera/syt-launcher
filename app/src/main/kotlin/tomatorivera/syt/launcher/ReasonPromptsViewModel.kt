package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.MIN_REASON_LENGTH_RANGE
import tomatorivera.syt.launcher.rules.Target

/** The "Pedido de razón" section of Settings: the marked targets and the minimum length of a reason. */
class ReasonPromptsViewModel(
    private val repository: ReasonRepository,
    installedApps: InstalledApps,
    private val log: DiagnosticLog,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** `null` until the first read. */
    val targets: StateFlow<List<Target>?> = repository.prompts
        .map { prompts -> prompts.map { it.target } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** Visible name of each installed app, to show them instead of their package. */
    var labels by mutableStateOf(emptyMap<String, String>())
        private set

    /** What is in the minimum length field. */
    var minLengthText by mutableStateOf("")
        private set

    /** Whether the last value the user tried to save was not accepted. */
    var minLengthRejected by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            minLengthText = repository.minLength.first().toString()
        }
        viewModelScope.launch {
            labels = withContext(ioDispatcher) { installedApps.list().associate { it.packageName to it.label } }
        }
    }

    /** The picker returns the whole selection: the new targets are marked and the missing ones unmarked. */
    fun onTargetsPicked(picked: Set<Target>) {
        viewModelScope.launch {
            val current = repository.prompts.first().map { it.target }.toSet()
            repository.mark(picked - current)
            (current - picked).forEach { repository.unmark(it) }
            log.info(LogComponent.Rules, "Reason prompts changed: ${picked.size} targets")
        }
    }

    fun unmark(target: Target) {
        viewModelScope.launch {
            repository.unmark(target)
            log.info(LogComponent.Rules, "Reason prompt removed")
        }
    }

    fun onMinLengthTextChange(value: String) {
        minLengthText = value
        minLengthRejected = false
    }

    fun saveMinLength() {
        val length = minLengthText.trim().toIntOrNull()
        if (length == null || length !in MIN_REASON_LENGTH_RANGE) {
            minLengthRejected = true
            return
        }
        viewModelScope.launch {
            repository.setMinLength(length)
            log.info(LogComponent.Rules, "Minimum reason length set to $length")
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
