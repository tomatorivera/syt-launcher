package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals

class RuleValidationTest {
    private val validSlot = ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(17, 0)), DayOfWeek.entries.toSet())

    private fun rule(
        name: String = "Night",
        targets: Set<Target> = setOf(Target.App("a")),
        slots: List<ScheduledSlot> = listOf(validSlot),
    ) = BlockDuringRule(0, name, true, targets, slots)

    @Test
    fun aCompleteRuleHasNoErrors() {
        assertEquals(emptyList<RuleError>(), validate(rule()))
    }

    @Test
    fun blankNameIsReported() {
        assertEquals(listOf(RuleError.MissingName), validate(rule(name = "  ")))
    }

    @Test
    fun noTargetsIsReported() {
        assertEquals(listOf(RuleError.NoTargets), validate(rule(targets = emptySet())))
    }

    @Test
    fun noSlotsIsReported() {
        assertEquals(listOf(RuleError.NoSlots), validate(rule(slots = emptyList())))
    }

    @Test
    fun endNotAfterStartIsReportedWithTheSlotPosition() {
        val equal = ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(9, 0)), DayOfWeek.entries.toSet())
        val backwards = ScheduledSlot(TimeSlot(LocalTime.of(10, 0), LocalTime.of(8, 0)), DayOfWeek.entries.toSet())
        val errors = validate(rule(slots = listOf(validSlot, equal, backwards)))
        assertEquals(listOf(RuleError.SlotEndNotAfterStart(1), RuleError.SlotEndNotAfterStart(2)), errors)
    }

    @Test
    fun everyProblemIsReportedAtOnce() {
        assertEquals(
            listOf(RuleError.MissingName, RuleError.NoTargets, RuleError.NoSlots),
            validate(rule(name = "", targets = emptySet(), slots = emptyList())),
        )
    }
}
