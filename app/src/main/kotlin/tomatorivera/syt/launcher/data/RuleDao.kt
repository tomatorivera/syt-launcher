package tomatorivera.syt.launcher.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import tomatorivera.syt.launcher.rules.Target

@Dao
abstract class RuleDao {
    @Transaction
    @Query("SELECT * FROM rules ORDER BY id")
    abstract fun observeAll(): Flow<List<RuleWithDetails>>

    @Transaction
    @Query("SELECT * FROM rules ORDER BY id")
    abstract suspend fun getAll(): List<RuleWithDetails>

    @Transaction
    @Query("SELECT * FROM rules WHERE id = :id")
    abstract suspend fun get(id: Long): RuleWithDetails?

    @Insert
    protected abstract suspend fun insert(rule: RuleEntity): Long

    @Insert
    protected abstract suspend fun insertTargets(targets: List<RuleTargetEntity>)

    @Insert
    protected abstract suspend fun insertSlots(slots: List<RuleSlotEntity>)

    @Query("DELETE FROM rule_targets WHERE ruleId = :ruleId")
    protected abstract suspend fun deleteTargets(ruleId: Long)

    @Query("DELETE FROM rule_slots WHERE ruleId = :ruleId")
    protected abstract suspend fun deleteSlots(ruleId: Long)

    @Query("UPDATE rules SET name = :name, isActive = :isActive WHERE id = :id")
    protected abstract suspend fun update(id: Long, name: String, isActive: Boolean)

    @Query("UPDATE rules SET isActive = :isActive WHERE id = :id")
    abstract suspend fun setActive(id: Long, isActive: Boolean)

    @Query("DELETE FROM rules WHERE id = :id")
    abstract suspend fun delete(id: Long)

    /** Inserts the rule when [RuleEntity.id] is 0, otherwise replaces its details. Returns the rule's id. */
    @Transaction
    open suspend fun save(rule: RuleEntity, targets: List<Target>, slots: List<RuleSlotEntity>): Long {
        val id = if (rule.id == 0L) {
            insert(rule)
        } else {
            update(rule.id, rule.name, rule.isActive)
            deleteTargets(rule.id)
            deleteSlots(rule.id)
            rule.id
        }
        insertDetails(id, targets, slots)
        return id
    }

    /** Inserts the rule with its id, which must be free. */
    @Transaction
    open suspend fun restore(rule: RuleEntity, targets: List<Target>, slots: List<RuleSlotEntity>) {
        insert(rule)
        insertDetails(rule.id, targets, slots)
    }

    private suspend fun insertDetails(ruleId: Long, targets: List<Target>, slots: List<RuleSlotEntity>) {
        insertTargets(targets.map { RuleTargetEntity(ruleId, it.kind, it.id) })
        insertSlots(slots.map { it.copy(ruleId = ruleId) })
    }
}
