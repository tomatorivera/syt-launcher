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
