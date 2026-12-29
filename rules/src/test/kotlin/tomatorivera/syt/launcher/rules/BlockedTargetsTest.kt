package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BlockedTargetsTest {
    private val now = LocalDateTime.parse("2026-12-15T10:00")
    private val night = BlockDuringRule(
        1, "Day", true, setOf(Target.App("a"), Target.App("essential")),
        listOf(ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(11, 0)), DayOfWeek.entries.toSet())),
    )
    private val focus = DoNotDisturbRule(2, "Focus", true, setOf(Target.App("b")))
    private val restrictions = Restrictions(listOf(night, focus))
    private val targets = listOf("a", "b", "c", "essential").map(Target::App)
    private val essentials = setOf<Target>(Target.App("essential"))

    @Test
    fun keepsOnlyTheTargetsTheEngineBlocksNow() {
        assertEquals(setOf(Target.App("a")), blockedTargets(restrictions, targets, now, essentials))
    }

    @Test
    fun followsDoNotDisturbAndTheTime() {
        assertEquals(setOf(Target.App("a"), Target.App("b")), blockedTargets(restrictions, targets, now, essentials, true))
        assertEquals(emptySet<Target>(), blockedTargets(restrictions, targets, now.plusHours(1), essentials))
    }
}
