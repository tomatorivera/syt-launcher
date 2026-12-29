package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DayUsageTest {
    private val utc = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 15)

    private fun at(time: String, day: LocalDate = today, zone: ZoneId = utc): ZonedDateTime =
        LocalDateTime.parse("${day}T$time").atZone(zone)

    private val empty = UsageCount(DayUsage(today))

    private fun usage(minutes: Long, unlocks: Int, day: LocalDate = today) =
        DayUsage(day, Duration.ofMinutes(minutes), unlocks)

    @Test
    fun `without events there is nothing`() {
        assertEquals(usage(0, 0), empty.observed(at("10:00"), inUse = false).totals)
    }

    @Test
    fun `a span lasts from the unlock to the screen going off`() {
        val count = empty.unlocked(at("08:00")).screenOff(at("08:20"))

        assertEquals(usage(20, 1), count.totals)
        assertNull(count.openSince)
    }

    @Test
    fun `an open span counts up to each look`() {
        val count = empty.unlocked(at("08:00")).observed(at("08:05"), inUse = true).observed(at("08:12"), inUse = true)

        assertEquals(usage(12, 1), count.totals)
    }

    @Test
    fun `the screen on without unlocking does not count`() {
        val count = empty.observed(at("08:00"), inUse = false).screenOff(at("08:30"))

        assertEquals(usage(0, 0), count.totals)
    }

    @Test
    fun `without a lock the time counts from the screen on`() {
        val count = empty.observed(at("08:00"), inUse = true).screenOff(at("08:10"))

        assertEquals(usage(10, 0), count.totals)
    }

    @Test
    fun `time found not in use does not count`() {
        val count = empty.unlocked(at("08:00")).observed(at("08:05"), inUse = true).observed(at("09:00"), inUse = false)

        assertEquals(usage(5, 1), count.totals)
        assertNull(count.openSince)
    }

    @Test
    fun `a span that crosses midnight counts from midnight`() {
        val yesterday = today.minusDays(1)
        val count = UsageCount(DayUsage(yesterday)).unlocked(at("23:50", yesterday)).screenOff(at("00:15"))

        assertEquals(usage(15, 0), count.totals)
    }

    @Test
    fun `a new day starts from zero`() {
        val yesterday = today.minusDays(1)
        val count = UsageCount(usage(90, 7, yesterday)).observed(at("09:00"), inUse = false)

        assertEquals(usage(0, 0), count.totals)
    }

    @Test
    fun `a process that dies in the middle of a span counts only up to the last look`() {
        val before = empty.unlocked(at("08:00")).observed(at("08:07"), inUse = true)

        // Only the totals are kept; the phone is in use again when the process starts.
        val after = UsageCount(before.totals).observed(at("09:00"), inUse = true).screenOff(at("09:03"))

        assertEquals(usage(10, 1), after.totals)
    }

    @Test
    fun `a day with a clock change counts the real time`() {
        val zone = ZoneId.of("Europe/Madrid")
        val springForward = LocalDate.of(2026, 3, 29)
        val count = UsageCount(DayUsage(springForward))
            .unlocked(at("01:00", springForward, zone))
            .screenOff(at("04:00", springForward, zone))

        assertEquals(usage(120, 1, springForward), count.totals)
    }

    @Test
    fun `changing the time of the phone adds nothing`() {
        val count = empty.unlocked(at("08:00")).clockChanged(at("13:00")).screenOff(at("13:02"))

        assertEquals(usage(2, 1), count.totals)
    }

    @Test
    fun `a clock set back never takes time away`() {
        val count = empty.unlocked(at("08:00")).screenOff(at("07:00"))

        assertEquals(usage(0, 1), count.totals)
    }
}
