package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DoNotDisturbTest {
    private val instagram = Target.App("com.instagram.android")
    private val day = LocalDate.of(2026, 12, 15)

    private fun at(hour: Int) = LocalDateTime.of(day, LocalTime.of(hour, 0))

    private fun slot(startHour: Int, endHour: Int) =
        ScheduledSlot(TimeSlot(LocalTime.of(startHour, 0), LocalTime.of(endHour, 0)), DayOfWeek.entries.toSet())

    private val dnd = DoNotDisturbRule(1, "Focus", true, setOf(instagram))
    private val blockDuring = BlockDuringRule(2, "Work", true, setOf(instagram), listOf(slot(9, 17)))
    private val allowOnly = AllowOnlyRule(3, "Study", true, setOf(instagram), listOf(slot(9, 17)))

    private fun evaluateAt(hour: Int, vararg rules: Rule, doNotDisturb: Boolean) =
        evaluate(Restrictions(rules.toList()), instagram, at(hour), doNotDisturb = doNotDisturb)

    private fun blocked(access: Access) = assertInstanceOf(Access.Blocked::class.java, access)

    @Test
    fun blocksWhileDoNotDisturbIsOn() {
        val result = blocked(evaluateAt(10, dnd, doNotDisturb = true))
        assertEquals(listOf(BlockCause.ByDoNotDisturb(1, "Focus")), result.causes)
        assertTrue(result.awaitsDoNotDisturb)
    }

    @Test
    fun allowsWhileDoNotDisturbIsOff() {
        assertEquals(Access.Allowed, evaluateAt(10, dnd, doNotDisturb = false))
    }

    @Test
    fun anInactiveRuleDoesNothing() {
        assertEquals(Access.Allowed, evaluateAt(10, dnd.copy(isActive = false), doNotDisturb = true))
    }

    @Test
    fun doNotDisturbWithoutARuleForTheTargetDoesNothing() {
        assertEquals(Access.Allowed, evaluateAt(10, dnd.copy(targets = setOf(Target.App("other"))), doNotDisturb = true))
    }

    @Test
    fun essentialsAreNeverBlocked() {
        val access = evaluate(Restrictions(listOf(dnd)), instagram, at(10), setOf(instagram), doNotDisturb = true)
        assertEquals(Access.Allowed, access)
    }

    @Test
    fun winsOverAnAllowOnlyRuleInsideItsSlot() {
        assertEquals(Access.Allowed, evaluateAt(10, allowOnly, doNotDisturb = false))
        val result = blocked(evaluateAt(10, allowOnly, dnd, doNotDisturb = true))
        assertEquals(listOf(BlockCause.ByDoNotDisturb(1, "Focus")), result.causes)
    }

    @Test
    fun theOtherBlocksStillHoldWhenItTurnsOff() {
        val result = blocked(evaluateAt(10, dnd, blockDuring, doNotDisturb = false))
        assertEquals(listOf(BlockCause.ByRule(2, "Work")), result.causes)
        assertFalse(result.awaitsDoNotDisturb)
    }

    @Test
    fun releaseWithOnlyDoNotDisturbHasNoTime() {
        val result = blocked(evaluateAt(18, dnd, blockDuring, doNotDisturb = true))
        assertTrue(result.awaitsDoNotDisturb)
        assertNull(result.releasesAt)
    }

    @Test
    fun releaseWithDoNotDisturbAndASlotIsTheEndOfTheSlot() {
        val result = blocked(evaluateAt(10, dnd, blockDuring, doNotDisturb = true))
        assertEquals(listOf(BlockCause.ByDoNotDisturb(1, "Focus"), BlockCause.ByRule(2, "Work")), result.causes)
        assertTrue(result.awaitsDoNotDisturb)
        assertEquals(at(17), result.releasesAt)
    }

    @Test
    fun releaseWithOnlyASlotDoesNotAwaitDoNotDisturb() {
        val result = blocked(evaluateAt(10, dnd, blockDuring, doNotDisturb = false))
        assertFalse(result.awaitsDoNotDisturb)
        assertEquals(at(17), result.releasesAt)
    }

    @Test
    fun releaseAfterDoNotDisturbCountsAManualBlockToo() {
        val manual = ManualBlock(5, setOf(instagram), at(8), at(12))
        val access = evaluate(Restrictions(listOf(dnd), listOf(manual)), instagram, at(10), doNotDisturb = true)
        assertEquals(at(12), blocked(access).releasesAt)
    }

    @Test
    fun doNotDisturbIsNotATimeEdge() {
        assertNull(nextChange(Restrictions(listOf(dnd)), at(10)))
    }
}
