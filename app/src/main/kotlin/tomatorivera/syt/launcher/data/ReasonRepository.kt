package tomatorivera.syt.launcher.data

import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import tomatorivera.syt.launcher.rules.DEFAULT_MIN_REASON_LENGTH
import tomatorivera.syt.launcher.rules.Reason
import tomatorivera.syt.launcher.rules.ReasonPrompt
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.isValidMinReasonLength

/**
 * Stores the reason prompts, their minimum length and the reasons written. Reasons are never deleted. The text of a
 * reason goes nowhere but the database (RF-64).
 */
class ReasonRepository(private val dao: ReasonDao) {
    val prompts: Flow<List<ReasonPrompt>> =
        dao.observePrompts().map { rows -> rows.map { ReasonPrompt(targetOf(it.kind, it.value)) } }

    val minLength: Flow<Int> = dao.observeMinLength().map { it ?: DEFAULT_MIN_REASON_LENGTH }

    /** The prompts and the minimum length now, for a change that reads and writes them in one transaction. */
    suspend fun currentPrompts(): List<ReasonPrompt> = dao.prompts().map { ReasonPrompt(targetOf(it.kind, it.value)) }

    suspend fun currentMinLength(): Int = dao.minLength() ?: DEFAULT_MIN_REASON_LENGTH

    suspend fun mark(targets: Set<Target>) {
        dao.insertPrompts(targets.map { ReasonPromptEntity(it.kind, it.id) })
    }

    suspend fun unmark(target: Target) {
        dao.deletePrompt(target.kind, target.id)
    }

    suspend fun unmarkAll() {
        dao.deletePrompts()
    }

    suspend fun setMinLength(length: Int) {
        require(isValidMinReasonLength(length)) { "Minimum reason length out of range: $length" }
        dao.saveSettings(ReasonSettingsEntity(ReasonSettingsEntity.ROW, length))
    }

    suspend fun save(reason: Reason) {
        dao.insertReason(ReasonEntity(0, reason.target.kind, reason.target.id, reason.text, reason.at.toString()))
    }

    /** The reasons written on [date], for any target. */
    suspend fun reasonsOn(date: LocalDate): List<Reason> = reasonsBetween(date, date.plusDays(1)).first()

    /** The reasons written from [from] up to before [until], for any target, again after every new one. */
    fun reasonsBetween(from: LocalDate, until: LocalDate): Flow<List<Reason>> =
        dao.observeReasons(from.toString(), until.toString()).map { rows -> rows.map { it.toReason() } }

    private fun ReasonEntity.toReason() = Reason(targetOf(kind, value), text, LocalDateTime.parse(at))
}
