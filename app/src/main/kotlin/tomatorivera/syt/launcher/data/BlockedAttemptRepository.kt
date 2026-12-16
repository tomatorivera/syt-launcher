package tomatorivera.syt.launcher.data

import java.time.LocalDateTime
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.Target

/**
 * Stores the attempts that ran into a block. A cause that is a rule is stored with its id and name only, so the
 * history does not keep that it was a "No molestar" rule: [all] gives it back as a plain rule cause.
 */
class BlockedAttemptRepository(private val dao: BlockedAttemptDao) {
    suspend fun record(attempt: BlockedAttempt) {
        dao.save(
            BlockedAttemptEntity(0, attempt.target.id, attempt.at.toString()),
            attempt.causes.filterIsInstance<BlockCause.OfRule>().map { BlockedAttemptCauseEntity(0, it.ruleId, it.name) },
            attempt.causes.filterIsInstance<BlockCause.ByManualBlock>()
                .map { BlockedAttemptManualCauseEntity(0, it.blockId, it.end.toString()) },
        )
    }

    suspend fun all(): List<BlockedAttempt> =
        dao.getAll().map { row ->
            BlockedAttempt(
                target = Target.App(row.attempt.packageName),
                at = LocalDateTime.parse(row.attempt.at),
                causes = row.causes.sortedBy { it.ruleId }.map { BlockCause.ByRule(it.ruleId, it.ruleName) } +
                    row.manualCauses.sortedBy { it.manualBlockId }
                        .map { BlockCause.ByManualBlock(it.manualBlockId, LocalDateTime.parse(it.end)) },
            )
        }
}
