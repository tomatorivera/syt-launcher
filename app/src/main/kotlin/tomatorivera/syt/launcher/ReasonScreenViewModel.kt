package tomatorivera.syt.launcher

import android.database.sqlite.SQLiteException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.Reason
import tomatorivera.syt.launcher.rules.ReasonError
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.reasonLength
import tomatorivera.syt.launcher.rules.validateReason

/** The reason being written for a target. It asks the domain whether it is accepted and never logs its text. */
class ReasonScreenViewModel(
    private val repository: ReasonRepository,
    private val clock: Clock,
    private val log: DiagnosticLog,
) : ViewModel() {
    /** The target the screen asks about; null until [show]. */
    var target by mutableStateOf<Target?>(null)
        private set

    var text by mutableStateOf("")
        private set

    /** Null while loading. */
    var minLength by mutableStateOf<Int?>(null)
        private set

    // What was written today, for any target; null while loading.
    private var todaysReasons by mutableStateOf<List<Reason>?>(null)

    // The last rejection that was logged, so that typing on doesn't repeat it.
    private var loggedErrors = emptyList<ReasonError>()

    /** Whether the last try to enter could not save the reason. */
    var saveFailed by mutableStateOf(false)
        private set

    private var saving = false
    private val accepted = Channel<Target>(Channel.BUFFERED)

    /** The targets whose reason was saved. Each one is delivered once. */
    val acceptedTargets = accepted.receiveAsFlow()

    val length: Int get() = reasonLength(text)

    /** What is wrong with [text]; empty while loading. */
    val errors: List<ReasonError> get() = errorsOf(text)

    val canEnter: Boolean get() = minLength != null && todaysReasons != null && errors.isEmpty()

    private fun errorsOf(written: String): List<ReasonError> {
        val minimum = minLength ?: return emptyList()
        val previous = todaysReasons ?: return emptyList()
        return validateReason(written, minimum, previous, LocalDate.now(clock))
    }

    init {
        viewModelScope.launch { minLength = repository.minLength.first() }
    }

    /** Asks about [newTarget]. What was written for another one is dropped. */
    fun show(newTarget: Target) {
        if (newTarget == target) return
        target = newTarget
        text = ""
        saveFailed = false
        loggedErrors = emptyList()
        viewModelScope.launch { todaysReasons = reasonsOfToday() }
    }

    fun onTextChange(value: String) {
        text = value
        saveFailed = false
        logRejection()
    }

    private fun logRejection() {
        val rejected = if (text.isBlank()) emptyList() else errors
        if (rejected == loggedErrors) return
        loggedErrors = rejected
        if (rejected.isEmpty()) return
        log.info(LogComponent.Rules, "Reason rejected for ${target?.logName}: ${rejected.joinToString()} ($length characters)")
    }

    private suspend fun reasonsOfToday(): List<Reason> = repository.reasonsOn(LocalDate.now(clock))

    fun enter() {
        val entered = target ?: return
        if (saving || !canEnter) return
        saving = true
        val reason = Reason(entered, text.trim(), LocalDateTime.now(clock))
        viewModelScope.launch {
            try {
                // Read again: another reason may have been saved, or the day may have changed, since the screen opened.
                todaysReasons = reasonsOfToday()
                if (errorsOf(reason.text).isEmpty()) {
                    repository.save(reason)
                    log.info(LogComponent.Rules, "Reason accepted for ${entered.logName} (${reasonLength(reason.text)} characters)")
                    accepted.send(entered)
                } else {
                    logRejection()
                }
            } catch (e: SQLiteException) {
                log.error(LogComponent.Database, "Could not save the reason", e)
                saveFailed = true
            }
            saving = false
        }
    }
}
