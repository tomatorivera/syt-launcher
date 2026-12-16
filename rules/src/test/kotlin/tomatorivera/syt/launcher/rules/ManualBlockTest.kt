package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ManualBlockTest {
    private val instagram = Target.App("com.instagram.android")
    private val x = Target.App("com.twitter.android")
    private val day = LocalDate.of(2026, 12, 15)

    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(day, LocalTime.of(hour, minute))

    private fun manual(start: LocalDateTime, end: LocalDateTime, id: Long = 1) =
        ManualBlock(id, setOf(instagram), start, end)

    private fun restrictions(vararg blocks: ManualBlock, rules: List<Rule> = emptyList()) = Restrictions(rules, blocks.toList())

    private fun dailyRule(id: Long, startHour: Int, endHour: Int, target: Target = instagram) = BlockDuringRule(
        id, "Rule $id", true, setOf(target),
        listOf(ScheduledSlot(TimeSlot(LocalTime.of(startHour, 0), LocalTime.of(endHour, 0)), DayOfWeek.entries.toSet())),
    )

    private fun blocked(access: Access) = assertInstanceOf(Access.Blocked::class.java, access)

    // Evaluation

    @Test
    fun aManualBlockInProgressBlocksItsTargetsUntilItsEnd() {
        val result = blocked(evaluate(restrictions(manual(at(9), at(18))), instagram, at(10)))
        assertEquals(listOf(BlockCause.ByManualBlock(1, at(18))), result.causes)
        assertEquals(at(18), result.releasesAt)
    }

    @Test
    fun aManualBlockDoesNotBlockOtherTargets() {
        assertEquals(Access.Allowed, evaluate(restrictions(manual(at(9), at(18))), x, at(10)))
    }

    @Test
    fun beforeItStartsTheManualBlockBlocksNothing() {
        assertEquals(Access.Allowed, evaluate(restrictions(manual(at(11), at(18))), instagram, at(10)))
    }

    @Test
    fun theStartBlocksAndTheEndIsFree() {
        val restrictions = restrictions(manual(at(10), at(18)))
        blocked(evaluate(restrictions, instagram, at(10)))
        blocked(evaluate(restrictions, instagram, at(17, 59)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(18)))
    }

    @Test
    fun afterItEndsTheTargetIsAllowed() {
        assertEquals(Access.Allowed, evaluate(restrictions(manual(at(8), at(9))), instagram, at(10)))
    }

    @Test
    fun aManualBlockAndARuleBothAreCausesAndTheReleaseIsWhenNothingBlocksAnymore() {
        val restrictions = restrictions(manual(at(9), at(14)), rules = listOf(dailyRule(1, 12, 16)))
        val result = blocked(evaluate(restrictions, instagram, at(13)))
        assertEquals(listOf(BlockCause.ByRule(1, "Rule 1"), BlockCause.ByManualBlock(1, at(14))), result.causes)
        assertEquals(at(16), result.releasesAt)
    }

    @Test
    fun theReleaseIsTheEndOfTheLongerManualBlockWhenTheyChain() {
        val restrictions = restrictions(manual(at(9), at(14), id = 1), manual(at(13), at(15), id = 2))
        assertEquals(at(15), blocked(evaluate(restrictions, instagram, at(13, 30))).releasesAt)
    }

    @Test
    fun aManualBlockOnAnEssentialTargetNeverBlocks() {
        val restrictions = restrictions(manual(at(9), at(18)))
        assertEquals(Access.Allowed, evaluate(restrictions, instagram, at(10), essentials = setOf(instagram)))
    }

    // Next change

    @Test
    fun theNextChangeIncludesTheEndAndTheFutureStartOfManualBlocks() {
        assertEquals(at(18), nextChange(restrictions(manual(at(9), at(18))), at(10)))
        assertEquals(at(11), nextChange(restrictions(manual(at(11), at(18))), at(10)))
    }

    @Test
    fun theNextChangeIsTheEarlierOfARuleEdgeAndAManualEnd() {
        val restrictions = restrictions(manual(at(9), at(18)), rules = listOf(dailyRule(1, 14, 15)))
        assertEquals(at(14), nextChange(restrictions, at(10)))
    }

    @Test
    fun anEndedManualBlockHasNoNextChange() {
        assertNull(nextChange(restrictions(manual(at(8), at(9))), at(10)))
    }

    // Validation

    private val now = at(10)

    @Test
    fun aValidManualBlockHasNoErrors() {
        assertEquals(emptyList<ManualBlockError>(), validateManualBlock(setOf(instagram), at(12), now))
    }

    @Test
    fun noTargetsIsReported() {
        assertEquals(listOf(ManualBlockError.NoTargets), validateManualBlock(emptySet(), at(12), now))
    }

    @Test
    fun anEndThatIsNotAfterNowIsReported() {
        assertEquals(listOf(ManualBlockError.EndNotInTheFuture), validateManualBlock(setOf(instagram), now, now))
        assertEquals(listOf(ManualBlockError.EndNotInTheFuture), validateManualBlock(setOf(instagram), at(9), now))
    }

    @Test
    fun anEndMoreThan24HoursAwayIsReportedButExactly24IsFine() {
        assertEquals(emptyList<ManualBlockError>(), validateManualBlock(setOf(instagram), now.plusHours(24), now))
        assertEquals(
            listOf(ManualBlockError.EndTooFar),
            validateManualBlock(setOf(instagram), now.plusHours(24).plusMinutes(1), now),
        )
    }

    @Test
    fun essentialTargetsAreRejected() {
        assertEquals(
            listOf(ManualBlockError.EssentialTargets(setOf(x))),
            validateManualBlock(setOf(instagram, x), at(12), now, essentials = setOf(x)),
        )
    }

    @Test
    fun anExtensionMustEndLaterThanTheBlockAndWithin24HoursFromNow() {
        val block = manual(at(9), at(12))
        assertEquals(emptyList<ManualBlockError>(), validateExtension(block, at(13), now))
        assertEquals(listOf(ManualBlockError.EndNotLater), validateExtension(block, at(12), now))
        assertEquals(listOf(ManualBlockError.EndNotLater), validateExtension(block, at(11), now))
        assertEquals(listOf(ManualBlockError.EndTooFar), validateExtension(block, now.plusHours(25), now))
    }

    @Test
    fun extendingKeepsTheTargetsAndMovesTheEnd() {
        assertEquals(manual(at(9), at(13)), manual(at(9), at(12)).extendedTo(at(13)))
    }

    // Chosen time to end

    @Test
    fun aTimeLaterTodayEndsToday() {
        assertEquals(at(18), endOfManualBlock(LocalTime.of(18, 0), now))
    }

    @Test
    fun aTimeAlreadyPassedTodayEndsTomorrow() {
        assertEquals(LocalDateTime.of(2026, 12, 16, 9, 0), endOfManualBlock(LocalTime.of(9, 0), now))
    }

    @Test
    fun theCurrentTimeEndsTomorrow() {
        assertEquals(LocalDateTime.of(2026, 12, 16, 10, 0), endOfManualBlock(LocalTime.of(10, 0), now))
    }
}
