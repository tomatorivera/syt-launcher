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
import tomatorivera.syt.launcher.rules.SlotRule
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/**
 * Stores the rules and exposes them as domain objects. Writing to it updates [rules],
 * and then calls [onChanged], so whatever depends on the rules (the next alarm) follows every change.
 */
class RuleRepository(private val dao: RuleDao, private val onChanged: suspend () -> Unit) {
    val rules: Flow<List<Rule>> = dao.observeAll().map { rows -> rows.map(::toRule) }

    suspend fun get(id: Long): Rule? = dao.get(id)?.let(::toRule)

    /** Saves [rule] (a new one when its id is [Rule.NEW_ID]) and returns its id. */
    suspend fun save(rule: Rule): Long {
        val slots = (rule as? SlotRule)?.slots.orEmpty()
        val id = dao.save(
            RuleEntity(rule.id, rule.name, typeOf(rule), rule.isActive),
            rule.targets.map { it.id },
            slots.map {
                RuleSlotEntity(
                    id = 0,
                    ruleId = rule.id,
                    startMinute = it.slot.start.toSecondOfDay() / 60,
                    endMinute = it.slot.end.toSecondOfDay() / 60,
                    daysMask = it.days.fold(0) { mask, day -> mask or (1 shl day.ordinal) },
                )
            },
        )
        onChanged()
        return id
    }

    suspend fun setActive(id: Long, isActive: Boolean) {
        dao.setActive(id, isActive)
        onChanged()
    }

    suspend fun delete(id: Long) {
        dao.delete(id)
        onChanged()
    }

    private fun typeOf(rule: Rule): String =
        when (rule) {
            is AllowOnlyRule -> TYPE_ALLOW_ONLY
            is BlockDuringRule -> TYPE_BLOCK_DURING
            is DoNotDisturbRule -> TYPE_DO_NOT_DISTURB
        }

    private fun toRule(row: RuleWithDetails): Rule {
        val targets = row.targets.map { Target.App(it.packageName) }.toSet()
        val slots = row.slots.sortedBy { it.id }.map {
            ScheduledSlot(
                TimeSlot(LocalTime.of(it.startMinute / 60, it.startMinute % 60), LocalTime.of(it.endMinute / 60, it.endMinute % 60)),
                DayOfWeek.entries.filter { day -> it.daysMask and (1 shl day.ordinal) != 0 }.toSet(),
            )
        }
        return when (val type = row.rule.type) {
            TYPE_ALLOW_ONLY -> AllowOnlyRule(row.rule.id, row.rule.name, row.rule.isActive, targets, slots)
            TYPE_BLOCK_DURING -> BlockDuringRule(row.rule.id, row.rule.name, row.rule.isActive, targets, slots)
            TYPE_DO_NOT_DISTURB -> DoNotDisturbRule(row.rule.id, row.rule.name, row.rule.isActive, targets)
            else -> error("Rule ${row.rule.id} has an unknown type: $type")
        }
    }

    private companion object {
        const val TYPE_ALLOW_ONLY = "allow_only"
        const val TYPE_BLOCK_DURING = "block_during"
        const val TYPE_DO_NOT_DISTURB = "do_not_disturb"
    }
}
