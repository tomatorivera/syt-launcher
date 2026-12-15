package tomatorivera.syt.launcher.data

import java.time.LocalDateTime
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.Target

/** Stores the attempts that ran into a block. */
class BlockedAttemptRepository(private val dao: BlockedAttemptDao) {
    suspend fun record(attempt: BlockedAttempt) {
        val packageName = when (val target = attempt.target) {
            is Target.App -> target.packageName
        }
        dao.save(
            BlockedAttemptEntity(0, packageName, attempt.at.toString()),
            attempt.causes.map { cause ->
                when (cause) {
                    is BlockCause.ByRule -> BlockedAttemptCauseEntity(0, cause.ruleId, cause.ruleName)
                }
            },
        )
    }

    suspend fun all(): List<BlockedAttempt> =
        dao.getAll().map { row ->
            BlockedAttempt(
                target = Target.App(row.attempt.packageName),
                at = LocalDateTime.parse(row.attempt.at),
                causes = row.causes.sortedBy { it.ruleId }.map { BlockCause.ByRule(it.ruleId, it.ruleName) },
            )
        }
}
