package tomatorivera.syt.launcher.data

import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** Stores the rules and exposes them as domain objects. Writing to it updates [restrictions] and [rules]. */
class RuleRepository(private val dao: RuleDao) {
    val rules: Flow<List<Rule>> = dao.observeAll().map { rows -> rows.map(::toRule) }

    /** What the engine evaluates; emits again after every save. */
    val restrictions: Flow<Restrictions> = rules.map(::Restrictions)

    suspend fun get(id: Long): Rule? = dao.get(id)?.let(::toRule)

    /** Saves [rule] (a new one when its id is [Rule.NEW_ID]) and returns its id. */
    suspend fun save(rule: Rule): Long =
        when (rule) {
            is BlockDuringRule -> dao.save(
                RuleEntity(rule.id, rule.name, TYPE_BLOCK_DURING, rule.isActive),
                rule.targets.map { target -> when (target) { is Target.App -> target.packageName } },
                rule.slots.map {
                    RuleSlotEntity(
                        id = 0,
                        ruleId = rule.id,
                        startMinute = it.slot.start.toSecondOfDay() / 60,
                        endMinute = it.slot.end.toSecondOfDay() / 60,
                        daysMask = it.days.fold(0) { mask, day -> mask or (1 shl day.ordinal) },
                    )
                },
            )
        }

    suspend fun setActive(id: Long, isActive: Boolean) = dao.setActive(id, isActive)

    suspend fun delete(id: Long) = dao.delete(id)

    private fun toRule(row: RuleWithDetails): Rule =
        BlockDuringRule(
            id = row.rule.id,
            name = row.rule.name,
            isActive = row.rule.isActive,
            targets = row.targets.map { Target.App(it.packageName) }.toSet(),
            slots = row.slots.sortedBy { it.id }.map {
                ScheduledSlot(
                    TimeSlot(LocalTime.of(it.startMinute / 60, it.startMinute % 60), LocalTime.of(it.endMinute / 60, it.endMinute % 60)),
                    DayOfWeek.entries.filter { day -> it.daysMask and (1 shl day.ordinal) != 0 }.toSet(),
                )
            },
        )

    private companion object {
        const val TYPE_BLOCK_DURING = "block_during"
    }
}
