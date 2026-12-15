package tomatorivera.syt.launcher.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** Storage of the `Rule` types. [type] says which `Rule` subclass the row is. */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    val type: String,
    val isActive: Boolean,
)

@Entity(
    tableName = "rule_targets",
    primaryKeys = ["ruleId", "packageName"],
    foreignKeys = [ForeignKey(RuleEntity::class, ["id"], ["ruleId"], onDelete = ForeignKey.CASCADE)],
)
data class RuleTargetEntity(val ruleId: Long, val packageName: String)

/** A scheduled slot: start and end as minutes of the day, and the days of the week as a bit mask (Monday is bit 0). */
@Entity(
    tableName = "rule_slots",
    foreignKeys = [ForeignKey(RuleEntity::class, ["id"], ["ruleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("ruleId")],
)
data class RuleSlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val ruleId: Long,
    val startMinute: Int,
    val endMinute: Int,
    val daysMask: Int,
)

data class RuleWithDetails(
    @Embedded val rule: RuleEntity,
    @Relation(parentColumn = "id", entityColumn = "ruleId") val targets: List<RuleTargetEntity>,
    @Relation(parentColumn = "id", entityColumn = "ruleId") val slots: List<RuleSlotEntity>,
)

/** A shown block screen. [at] is the local date and time in ISO-8601, so it also sorts as text. */
@Entity(tableName = "blocked_attempts")
data class BlockedAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val packageName: String,
    val at: String,
)

/** A rule that caused an attempt. It keeps the name, because the rule may be deleted later. */
@Entity(
    tableName = "blocked_attempt_causes",
    primaryKeys = ["attemptId", "ruleId"],
    foreignKeys = [ForeignKey(BlockedAttemptEntity::class, ["id"], ["attemptId"], onDelete = ForeignKey.CASCADE)],
)
data class BlockedAttemptCauseEntity(val attemptId: Long, val ruleId: Long, val ruleName: String)

data class BlockedAttemptWithCauses(
    @Embedded val attempt: BlockedAttemptEntity,
    @Relation(parentColumn = "id", entityColumn = "attemptId") val causes: List<BlockedAttemptCauseEntity>,
)
