package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ActiveBlocksTest {
    private val instagram = Target.App("com.instagram.android")
    private val x = Target.App("com.twitter.android")
    private val youtube = Target.Domain("youtube.com")
    private val now = LocalDateTime.of(2026, 12, 15, 10, 0)

    private fun slot(startHour: Int, endHour: Int) = ScheduledSlot(
        TimeSlot(LocalTime.of(startHour, 0), LocalTime.of(endHour, 0)),
        DayOfWeek.entries.toSet(),
    )

    @Test
    fun listsEveryBlockedTargetOnceWithAllItsCauses() {
        val end = now.plusHours(1)
        val restrictions = Restrictions(
            rules = listOf(
                BlockDuringRule(1, "Work", true, setOf(instagram, youtube), listOf(slot(9, 17))),
                AllowOnlyRule(2, "Evenings", true, setOf(instagram), listOf(slot(20, 22))),
                BlockDuringRule(3, "Night", true, setOf(x), listOf(slot(22, 23))),
            ),
            manualBlocks = listOf(ManualBlock(7, setOf(x), now.minusHours(1), end)),
        )

        val blocks = activeBlocks(restrictions, now)

        assertEquals(
            listOf(
                ActiveBlock(instagram, listOf(BlockCause.ByRule(1, "Work"), BlockCause.ByRule(2, "Evenings"))),
                ActiveBlock(youtube, listOf(BlockCause.ByRule(1, "Work"))),
                ActiveBlock(x, listOf(BlockCause.ByManualBlock(7, end))),
            ),
            blocks,
        )
        assertEquals(listOf("Work", "Evenings"), activeRules(restrictions, blocks, now).map { it.rule.name })
    }

    @Test
    fun inactiveRulesEssentialsAndDoNotDisturbOffBlockNothing() {
        val restrictions = Restrictions(
            listOf(
                BlockDuringRule(1, "Off", false, setOf(instagram), listOf(slot(9, 17))),
                BlockDuringRule(2, "Essential", true, setOf(x), listOf(slot(9, 17))),
                DoNotDisturbRule(3, "Quiet", true, setOf(youtube)),
            ),
        )

        assertEquals(emptyList<ActiveBlock>(), activeBlocks(restrictions, now, essentials = setOf(x)))
        assertEquals(listOf(youtube), activeBlocks(restrictions, now, setOf(x), doNotDisturb = true).map { it.target })
    }

    @Test
    fun aRuleInForceOnEssentialsOnlyIsActiveButBlocksNothing() {
        val restrictions = Restrictions(
            listOf(
                BlockDuringRule(1, "Essential", true, setOf(x), listOf(slot(9, 17))),
                BlockDuringRule(2, "Later", true, setOf(x), listOf(slot(22, 23))),
                BlockDuringRule(3, "Mixed", true, setOf(x, instagram), listOf(slot(9, 17))),
                DoNotDisturbRule(4, "Quiet", true, setOf(x)),
            ),
        )
        fun active(doNotDisturb: Boolean) =
            activeRules(restrictions, activeBlocks(restrictions, now, setOf(x), doNotDisturb), now, setOf(x), doNotDisturb)
                .map { it.rule.name to it.onlyEssentialTargets }

        assertEquals(listOf("Essential" to true, "Mixed" to false), active(doNotDisturb = false))
        assertEquals(listOf("Essential" to true, "Mixed" to false, "Quiet" to true), active(doNotDisturb = true))
    }
}
