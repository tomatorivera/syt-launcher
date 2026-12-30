package tomatorivera.syt.launcher.data

import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.DoNotDisturbRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/**
 * Stores the rules and exposes them as domain objects. Writing to it updates [rules],
 * and then calls [onChanged], so whatever depends on the rules (the next alarm) follows every change.
 */
class RuleRepository(private val dao: RuleDao, private val onChanged: suspend () -> Unit) {
    val rules: Flow<List<Rule>> = dao.observeAll().map { rows -> rows.map(::toRule) }

    suspend fun get(id: Long): Rule? = dao.get(id)?.let(::toRule)

    /** The stored rules now, for a change that reads and writes them in one transaction. */
    suspend fun getAll(): List<Rule> = dao.getAll().map(::toRule)

    /** Saves [rule] (a new one when its id is [Rule.NEW_ID]) and returns its id. */
    suspend fun save(rule: Rule): Long = store(rule).also { onChanged() }

    suspend fun setActive(id: Long, isActive: Boolean) {
        storeActive(id, isActive)
        onChanged()
    }

    suspend fun delete(id: Long) {
        remove(id)
        onChanged()
    }

    // The writes without the change hook, for [ConfigChanges], which announces its changes itself once committed.

    suspend fun store(rule: Rule): Long {
        val stored = rule.toStored()
        return dao.save(stored.rule, rule.targets.toList(), stored.slots)
    }

    /** Inserts a deleted rule again, with the id it had. */
    suspend fun restore(rule: Rule) {
        val stored = rule.toStored()
        dao.restore(stored.rule, rule.targets.toList(), stored.slots)
    }

    suspend fun storeActive(id: Long, isActive: Boolean) {
        dao.setActive(id, isActive)
    }

    suspend fun remove(id: Long) {
        dao.delete(id)
    }

    private fun toRule(row: RuleWithDetails): Rule =
        StoredRule(row.rule, row.targets.map { targetOf(it.kind, it.value) }.toSet(), row.slots.sortedBy { it.id }).toRule()
}

/** A rule as its rows, which is also how a pending change keeps one. */
internal data class StoredRule(val rule: RuleEntity, val targets: Set<Target>, val slots: List<RuleSlotEntity>) {
    fun toRule(): Rule {
        val scheduled = slots.map {
            ScheduledSlot(
                TimeSlot(LocalTime.of(it.startMinute / 60, it.startMinute % 60), LocalTime.of(it.endMinute / 60, it.endMinute % 60)),
                DayOfWeek.entries.filter { day -> it.daysMask and (1 shl day.ordinal) != 0 }.toSet(),
            )
        }
        return when (val type = rule.type) {
            TYPE_ALLOW_ONLY -> AllowOnlyRule(rule.id, rule.name, rule.isActive, targets, scheduled)
            TYPE_BLOCK_DURING -> BlockDuringRule(rule.id, rule.name, rule.isActive, targets, scheduled)
            TYPE_DO_NOT_DISTURB -> DoNotDisturbRule(rule.id, rule.name, rule.isActive, targets)
            else -> error("Rule ${rule.id} has an unknown type: $type")
        }
    }
}

internal fun Rule.toStored(): StoredRule = StoredRule(
    RuleEntity(id, name, storedType(), isActive),
    targets,
    slots.map {
        RuleSlotEntity(
            id = 0,
            ruleId = id,
            startMinute = it.slot.start.toSecondOfDay() / 60,
            endMinute = it.slot.end.toSecondOfDay() / 60,
            daysMask = it.days.fold(0) { mask, day -> mask or (1 shl day.ordinal) },
        )
    },
)

private fun Rule.storedType(): String =
    when (this) {
        is AllowOnlyRule -> TYPE_ALLOW_ONLY
        is BlockDuringRule -> TYPE_BLOCK_DURING
        is DoNotDisturbRule -> TYPE_DO_NOT_DISTURB
    }

private const val TYPE_ALLOW_ONLY = "allow_only"
private const val TYPE_BLOCK_DURING = "block_during"
private const val TYPE_DO_NOT_DISTURB = "do_not_disturb"
