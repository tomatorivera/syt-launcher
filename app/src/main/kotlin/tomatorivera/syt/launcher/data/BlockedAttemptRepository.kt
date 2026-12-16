package tomatorivera.syt.launcher.data

import java.time.LocalDateTime
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.Target

/** Stores the attempts that ran into a block. */
class BlockedAttemptRepository(private val dao: BlockedAttemptDao) {
    suspend fun record(attempt: BlockedAttempt) {
        dao.save(
            BlockedAttemptEntity(0, attempt.target.id, attempt.at.toString()),
            // A "No molestar" cause is stored with the rules' causes: it is a rule too, and what is kept is which one.
            attempt.causes.filterIsInstance<BlockCause.ByRule>().map { BlockedAttemptCauseEntity(0, it.ruleId, it.name) } +
                attempt.causes.filterIsInstance<BlockCause.ByDoNotDisturb>().map { BlockedAttemptCauseEntity(0, it.ruleId, it.name) },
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
