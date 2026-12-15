package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf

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
}
