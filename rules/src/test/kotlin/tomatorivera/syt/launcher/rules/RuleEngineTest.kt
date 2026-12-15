package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull

class RuleEngineTest {
    private val instagram = Target.App("com.instagram.android")
    private val x = Target.App("com.twitter.android")
    private val day = LocalDate.of(2026, 12, 15)

    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(day, LocalTime.of(hour, minute))

    private fun slot(startHour: Int, endHour: Int, days: Set<DayOfWeek> = DayOfWeek.entries.toSet()) =
        ScheduledSlot(TimeSlot(LocalTime.of(startHour, 0), LocalTime.of(endHour, 0)), days)

    private fun rule(
        id: Long,
        vararg slots: ScheduledSlot,
        targets: Set<Target> = setOf(instagram),
        active: Boolean = true,
    ) = BlockDuringRule(id, "Rule $id", active, targets, slots.toList())

    private fun blocked(access: Access) = assertInstanceOf(Access.Blocked::class.java, access)

    @Test
    fun targetInNoRuleIsAllowed() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17), targets = setOf(x))))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(10)))
    }

    @Test
    fun noRulesAllowsEverything() {
        assertEquals(Access.Allowed, evaluate(Restrictions(emptyList()), instagram, at(10)))
    }

    @Test
    fun insideASlotTheTargetIsBlockedUntilTheSlotEnds() {
        val result = blocked(evaluate(Restrictions(listOf(rule(1, slot(9, 17)))), instagram, at(10)))
        assertEquals(listOf(BlockCause.ByRule(1, "Rule 1")), result.causes)
        assertEquals(at(17), result.releasesAt)
    }

    @Test
    fun outsideASlotTheTargetIsAllowed() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17))))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(8, 59)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(18)))
    }

    @Test
    fun slotStartIsBlockedAndSlotEndIsFree() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17))))
        blocked(evaluate(restrictions, instagram, at(9)))
        blocked(evaluate(restrictions, instagram, at(16, 59)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(17)))
    }

    @Test
    fun inactiveRuleBlocksNothing() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17), active = false)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(10)))
    }

    @Test
    fun slotOnlyAppliesOnItsDays() {
        val tuesday = setOf(DayOfWeek.TUESDAY)
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17, tuesday))))
        assertEquals(DayOfWeek.TUESDAY, day.dayOfWeek)
        blocked(evaluate(restrictions, instagram, at(10)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(10).plusDays(1)))
    }

    @Test
    fun severalRulesGiveAllCausesAndTheFarthestRelease() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 12)), rule(2, slot(10, 15))))
        val result = blocked(evaluate(restrictions, instagram, at(11)))
        assertEquals(listOf(BlockCause.ByRule(1, "Rule 1"), BlockCause.ByRule(2, "Rule 2")), result.causes)
        assertEquals(at(15), result.releasesAt)
    }

    @Test
    fun releaseWaitsThroughAnAdjacentSlot() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 12)), rule(2, slot(12, 14))))
        val result = blocked(evaluate(restrictions, instagram, at(10)))
        assertEquals(listOf(BlockCause.ByRule(1, "Rule 1")), result.causes)
        assertEquals(at(14), result.releasesAt)
    }

    @Test
    fun ruleWithSeveralSlotsUsesTheOneThatApplies() {
        val restrictions = Restrictions(listOf(rule(1, slot(6, 8), slot(20, 22))))
        assertEquals(at(22), blocked(evaluate(restrictions, instagram, at(21))).releasesAt)
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(12)))
    }

    @Test
    fun ruleOnlyBlocksItsOwnTargets() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17), targets = setOf(instagram, x))))
        blocked(evaluate(restrictions, x, at(10)))
        assertEquals(Access.Allowed, evaluate(restrictions, Target.App("other"), at(10)))
    }

    @Test
    fun rulesTargetingIncludesInactiveRulesButNotOtherTargets() {
        val inactive = rule(1, slot(9, 17), active = false)
        val other = rule(2, slot(9, 17), targets = setOf(x))
        assertEquals(listOf(inactive), Restrictions(listOf(inactive, other)).rulesTargeting(instagram))
    }

    // "Permitir solo en"

    private fun allowOnly(
        id: Long,
        vararg slots: ScheduledSlot,
        targets: Set<Target> = setOf(instagram),
        active: Boolean = true,
    ) = AllowOnlyRule(id, "Allow $id", active, targets, slots.toList())

    private val tuesday = at(0).dayOfWeek

    @Test
    fun allowOnlyBlocksOutsideItsSlotsAndAllowsInside() {
        val restrictions = Restrictions(listOf(allowOnly(1, slot(13, 14), slot(19, 20))))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(13, 30)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(19)))
        blocked(evaluate(restrictions, instagram, at(12, 59)))
        blocked(evaluate(restrictions, instagram, at(14)))
    }

    @Test
    fun allowOnlyReleasesAtTheNextSlotStart() {
        val restrictions = Restrictions(listOf(allowOnly(1, slot(13, 14), slot(19, 20))))
        val result = blocked(evaluate(restrictions, instagram, at(15)))
        assertEquals(listOf(BlockCause.ByRule(1, "Allow 1")), result.causes)
        assertEquals(at(19), result.releasesAt)
    }

    @Test
    fun allowOnlyReleasesTomorrowWhenTodaysSlotsPassed() {
        val restrictions = Restrictions(listOf(allowOnly(1, slot(13, 14))))
        assertEquals(at(13).plusDays(1), blocked(evaluate(restrictions, instagram, at(15))).releasesAt)
    }

    @Test
    fun allowOnlyBlocksTheDaysWithoutASlotAllDay() {
        val saturday = setOf(DayOfWeek.SATURDAY)
        val restrictions = Restrictions(listOf(allowOnly(1, slot(0, 23, saturday))))
        val result = blocked(evaluate(restrictions, instagram, at(12)))
        assertEquals(at(0).plusDays(4), result.releasesAt)
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(12).plusDays(4)))
    }

    @Test
    fun severalAllowOnlyRulesAddTheirSlots() {
        val restrictions = Restrictions(listOf(allowOnly(1, slot(9, 10)), allowOnly(2, slot(15, 16))))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(9, 30)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(15, 30)))
        val result = blocked(evaluate(restrictions, instagram, at(12)))
        assertEquals(listOf(BlockCause.ByRule(1, "Allow 1"), BlockCause.ByRule(2, "Allow 2")), result.causes)
        assertEquals(at(15), result.releasesAt)
    }

    @Test
    fun allowOnlyOnlyAffectsItsOwnTargets() {
        val restrictions = Restrictions(listOf(allowOnly(1, slot(9, 10), targets = setOf(x))))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(12)))
        blocked(evaluate(restrictions, x, at(12)))
    }

    @Test
    fun inactiveAllowOnlyDoesNotRestrict() {
        val restrictions = Restrictions(listOf(allowOnly(1, slot(9, 10), active = false)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(12)))
    }

    @Test
    fun blockDuringWinsOverAnAllowOnlyThatAllows() {
        val restrictions = Restrictions(listOf(allowOnly(1, slot(9, 17)), rule(2, slot(12, 13))))
        val result = blocked(evaluate(restrictions, instagram, at(12, 30)))
        assertEquals(listOf(BlockCause.ByRule(2, "Rule 2")), result.causes)
        assertEquals(at(13), result.releasesAt)
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(13)))
    }

    @Test
    fun releaseWaitsForBothAllowOnlyAndBlockDuring() {
        // Blocked by Block during until 12, and then by Allow only until its slot starts at 14.
        val restrictions = Restrictions(listOf(allowOnly(1, slot(14, 16)), rule(2, slot(10, 12))))
        val result = blocked(evaluate(restrictions, instagram, at(11)))
        assertEquals(listOf(BlockCause.ByRule(1, "Allow 1"), BlockCause.ByRule(2, "Rule 2")), result.causes)
        assertEquals(at(14), result.releasesAt)
    }

    @Test
    fun noReleaseWithinTheWeekWhenSlotsBlockAroundTheClock() {
        val restrictions = Restrictions(listOf(rule(1, slot(0, 23), slot(23, 0))))
        assertNull(blocked(evaluate(restrictions, instagram, at(10))).releasesAt)
    }

    // Midnight crossing

    private fun crossing(days: Set<DayOfWeek>) = rule(1, slot(23, 9, days))

    @Test
    fun crossingSlotBlocksBeforeAndAfterMidnight() {
        val restrictions = Restrictions(listOf(crossing(DayOfWeek.entries.toSet())))
        assertEquals(at(9).plusDays(1), blocked(evaluate(restrictions, instagram, at(23, 30))).releasesAt)
        assertEquals(at(9), blocked(evaluate(restrictions, instagram, at(2))).releasesAt)
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(9)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(22, 59)))
    }

    @Test
    fun crossingSlotContinuesIntoTheNextDayEvenWithoutItsOwnSlot() {
        val restrictions = Restrictions(listOf(crossing(setOf(DayOfWeek.TUESDAY))))
        assertEquals(DayOfWeek.TUESDAY, tuesday)
        // Wednesday 02:00 belongs to Tuesday's slot; Wednesday 23:30 has no slot of its own.
        blocked(evaluate(restrictions, instagram, at(2).plusDays(1)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(23, 30).plusDays(1)))
        // Tuesday 02:00 would belong to Monday's slot, which does not exist.
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(2)))
    }

    @Test
    fun crossingFromSaturdayToSunday() {
        val restrictions = Restrictions(listOf(crossing(setOf(DayOfWeek.SATURDAY))))
        val saturday = at(23, 30).plusDays(4)
        assertEquals(DayOfWeek.SATURDAY, saturday.dayOfWeek)
        blocked(evaluate(restrictions, instagram, saturday))
        assertEquals(saturday.toLocalDate().plusDays(1).atTime(9, 0), blocked(evaluate(restrictions, instagram, saturday.plusHours(2))).releasesAt)
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, saturday.plusDays(1)))
    }

    @Test
    fun crossingFromSundayToMonday() {
        val restrictions = Restrictions(listOf(crossing(setOf(DayOfWeek.SUNDAY))))
        val sunday = at(23, 30).plusDays(5)
        assertEquals(DayOfWeek.SUNDAY, sunday.dayOfWeek)
        val monday = sunday.plusHours(3)
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)
        assertEquals(monday.toLocalDate().atTime(9, 0), blocked(evaluate(restrictions, instagram, monday)).releasesAt)
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, monday.plusHours(7)))
    }

    @Test
    fun allowOnlyWithACrossingSlotAllowsAfterMidnight() {
        val restrictions = Restrictions(listOf(allowOnly(1, slot(22, 2))))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(23)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(1)))
        assertEquals(at(22), blocked(evaluate(restrictions, instagram, at(2))).releasesAt)
    }

    @Test
    fun adjacentCrossingAndNormalSlotsReleaseAfterBoth() {
        val restrictions = Restrictions(listOf(rule(1, slot(22, 6)), rule(2, slot(6, 8))))
        assertEquals(at(8).plusDays(1), blocked(evaluate(restrictions, instagram, at(23))).releasesAt)
    }

    @Test
    fun releaseIsNullWhenItDoesNotComeWithinTheWeek() {
        val noDay = Restrictions(listOf(allowOnly(1, slot(9, 10, emptySet()))))
        assertNull(blocked(evaluate(noDay, instagram, at(12))).releasesAt)
    }

    // Next change

    @Test
    fun nextChangeIsTheNextEdgeOfTheSameDay() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17)), allowOnly(2, slot(13, 14), targets = setOf(x))))
        assertEquals(at(9), nextChange(restrictions, at(8)))
        assertEquals(at(13), nextChange(restrictions, at(9)))
        assertEquals(at(14), nextChange(restrictions, at(13)))
        assertEquals(at(17), nextChange(restrictions, at(14)))
    }

    @Test
    fun nextChangeCanBeTomorrow() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17))))
        assertEquals(at(9).plusDays(1), nextChange(restrictions, at(17)))
    }

    @Test
    fun nextChangeCrossesTheWeek() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17, setOf(DayOfWeek.MONDAY)))))
        val nextMonday = at(9).plusDays(6)
        assertEquals(DayOfWeek.MONDAY, nextMonday.dayOfWeek)
        assertEquals(nextMonday, nextChange(restrictions, at(18)))
    }

    @Test
    fun nextChangeSeesTheEndOfASlotCrossingMidnight() {
        val restrictions = Restrictions(listOf(rule(1, slot(23, 9, setOf(DayOfWeek.MONDAY)))))
        val mondayNight = at(23, 30).minusDays(1)
        assertEquals(DayOfWeek.MONDAY, mondayNight.dayOfWeek)
        assertEquals(at(9), nextChange(restrictions, mondayNight.plusHours(1)))
    }

    @Test
    fun nextChangeIsNullWithoutActiveRules() {
        assertNull(nextChange(Restrictions(emptyList()), at(8)))
        assertNull(nextChange(Restrictions(listOf(rule(1, slot(9, 17), active = false))), at(8)))
    }

    @Test
    fun nextChangeIsStrictlyAfterNow() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17))))
        assertEquals(at(17), nextChange(restrictions, at(9)))
    }

    @Test
    fun anEssentialTargetIsNeverBlockedEvenInsideASlot() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17), targets = setOf(instagram, x))))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(10), essentials = setOf(instagram)))
        blocked(evaluate(restrictions, x, at(10), essentials = setOf(instagram)))
    }

    @Test
    fun anEssentialTargetIsNeverBlockedByAnAllowOnlyRule() {
        val allowOnly = AllowOnlyRule(1, "Study", true, setOf(instagram), listOf(slot(9, 17)))
        assertEquals(Access.Allowed, evaluate(Restrictions(listOf(allowOnly)), instagram, at(20), essentials = setOf(instagram)))
    }

    @Test
    fun rulesWithEssentialTargetsAreFound() {
        val restrictions = Restrictions(listOf(rule(1, slot(9, 17), targets = setOf(instagram)), rule(2, slot(9, 17), targets = setOf(x))))
        assertEquals(listOf(1L), rulesWithEssentialTargets(restrictions, setOf(instagram)).map { it.id })
    }
}
