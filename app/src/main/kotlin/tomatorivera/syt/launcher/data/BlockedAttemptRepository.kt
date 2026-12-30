package tomatorivera.syt.launcher.data

import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tomatorivera.syt.launcher.rules.BlockedAttemptTime
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockedAttempt

/**
 * Stores the attempts that ran into a block. A cause that is a rule is stored with its id and name only, so the
 * history does not keep that it was a "No molestar" rule: [all] gives it back as a plain rule cause.
 */
class BlockedAttemptRepository(private val dao: BlockedAttemptDao) {
    suspend fun record(attempt: BlockedAttempt) {
        dao.save(
            BlockedAttemptEntity(0, attempt.target.id, attempt.at.toString(), attempt.target.kind),
            attempt.causes.filterIsInstance<BlockCause.OfRule>().map { BlockedAttemptCauseEntity(0, it.ruleId, it.name) },
            attempt.causes.filterIsInstance<BlockCause.ByManualBlock>()
                .map { BlockedAttemptManualCauseEntity(0, it.blockId, it.end.toString()) },
        )
    }

    /** When the attempts from [from] up to before [until] happened, again after every new one. */
    fun timesBetween(from: LocalDate, until: LocalDate): Flow<List<BlockedAttemptTime>> =
        dao.observeTimes(from.toString(), until.toString()).map { rows ->
            rows.map { BlockedAttemptTime(targetOf(it.kind, it.value), LocalDateTime.parse(it.at)) }
        }

    /** How many attempts there are from [from] up to before [until], again after every new one. */
    fun countBetween(from: LocalDate, until: LocalDate): Flow<Int> = dao.observeCount(from.toString(), until.toString())

    suspend fun all(): List<BlockedAttempt> =
        dao.getAll().map { row ->
            BlockedAttempt(
                target = targetOf(row.attempt.kind, row.attempt.value),
                at = LocalDateTime.parse(row.attempt.at),
                causes = row.causes.sortedBy { it.ruleId }.map { BlockCause.ByRule(it.ruleId, it.ruleName) } +
                    row.manualCauses.sortedBy { it.manualBlockId }
                        .map { BlockCause.ByManualBlock(it.manualBlockId, LocalDateTime.parse(it.end)) },
            )
        }
}
