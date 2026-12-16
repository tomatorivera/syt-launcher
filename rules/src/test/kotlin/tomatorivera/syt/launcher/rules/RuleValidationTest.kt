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
    fun startEqualToEndIsReportedWithTheSlotPosition() {
        val equal = ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(9, 0)), DayOfWeek.entries.toSet())
        assertEquals(listOf(RuleError.SlotStartEqualsEnd(1)), validate(rule(slots = listOf(validSlot, equal))))
    }

    @Test
    fun endBeforeStartCrossesMidnightAndIsValid() {
        val night = ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(9, 0)), DayOfWeek.entries.toSet())
        assertEquals(emptyList<RuleError>(), validate(rule(slots = listOf(night))))
    }

    @Test
    fun slotWithoutDaysIsReportedWithTheSlotPosition() {
        val noDays = ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(17, 0)), emptySet())
        assertEquals(listOf(RuleError.SlotWithoutDays(1)), validate(rule(slots = listOf(validSlot, noDays))))
    }

    @Test
    fun aRuleNeedNotCoverEveryDay() {
        val saturdays = ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(17, 0)), setOf(DayOfWeek.SATURDAY))
        assertEquals(emptyList<RuleError>(), validate(rule(slots = listOf(saturdays))))
    }

    @Test
    fun allowOnlyWithoutSlotsIsReported() {
        val allowOnly = AllowOnlyRule(0, "Lunch", true, setOf(Target.App("a")), emptyList())
        assertEquals(listOf(RuleError.NoSlots), validate(allowOnly))
        assertEquals(emptyList<RuleError>(), validate(allowOnly.copy(slots = listOf(validSlot))))
    }

    @Test
    fun everyProblemIsReportedAtOnce() {
        assertEquals(
            listOf(RuleError.MissingName, RuleError.NoTargets, RuleError.NoSlots),
            validate(rule(name = "", targets = emptySet(), slots = emptyList())),
        )
    }

    @Test
    fun anEssentialTargetIsRejected() {
        val rule = rule(targets = setOf(Target.App("a"), Target.App("phone")))
        assertEquals(
            listOf(RuleError.EssentialTargets(setOf(Target.App("phone")))),
            validate(rule, essentials = setOf(Target.App("phone"))),
        )
    }

    @Test
    fun aDoNotDisturbRuleOnlyNeedsANameAndTargets() {
        assertEquals(emptyList<RuleError>(), validate(DoNotDisturbRule(0, "Focus", true, setOf(Target.App("a")))))
        assertEquals(
            listOf(RuleError.MissingName, RuleError.NoTargets),
            validate(DoNotDisturbRule(0, " ", true, emptySet())),
        )
    }
}
