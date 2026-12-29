package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DayUsageTest {
    private val now = ZonedDateTime.of(2026, 12, 15, 10, 0, 0, 0, ZoneOffset.UTC)

    private fun at(time: String, date: String = "2026-12-15") =
        LocalDateTime.parse("${date}T$time").toInstant(ZoneOffset.UTC)

    private fun resumed(time: String, app: String = "a", date: String = "2026-12-15") =
        UsageEvent.Resumed(at(time, date), app, "$app.Main")

    private fun paused(time: String, app: String = "a", date: String = "2026-12-15") =
        UsageEvent.Paused(at(time, date), app, "$app.Main")

    private fun minutes(vararg events: UsageEvent) = dayUsage(events.toList(), now, "syt").screenTime.toMinutes()

    @Test
    fun `intervals add up`() {
        assertEquals(25, minutes(resumed("08:00"), paused("08:10"), resumed("09:00", "b"), paused("09:15", "b")))
    }

    @Test
    fun `an open interval counts until now`() {
        assertEquals(30, minutes(resumed("09:30")))
    }

    @Test
    fun `an interval across midnight counts from midnight`() {
        assertEquals(20, minutes(resumed("23:00", date = "2026-12-14"), paused("00:20")))
    }

    @Test
    fun `a day before midnight does not count`() {
        assertEquals(0, minutes(resumed("20:00", date = "2026-12-14"), paused("21:00", date = "2026-12-14")))
    }

    @Test
    fun `overlapping apps count once`() {
        assertEquals(30, minutes(resumed("08:00"), resumed("08:10", "b"), paused("08:20"), paused("08:30", "b")))
    }

    @Test
    fun `changing activity inside an app keeps counting`() {
        val events = arrayOf(
            UsageEvent.Resumed(at("08:00"), "a", "First"),
            UsageEvent.Resumed(at("08:05"), "a", "Second"),
            UsageEvent.Paused(at("08:05"), "a", "First"),
            UsageEvent.Paused(at("08:30"), "a", "Second"),
        )
        assertEquals(30, minutes(*events))
    }

    private fun stopped(time: String, app: String = "a") = UsageEvent.Stopped(at(time), app, "$app.Main")

    @Test
    fun `the late stop of a screen does not close the next one of the same class`() {
        assertEquals(30, minutes(resumed("08:00"), paused("08:10"), resumed("08:10"), stopped("08:11"), paused("08:30")))
    }

    @Test
    fun `a stop closes a screen whose pause never arrived`() {
        assertEquals(10, minutes(resumed("08:00"), stopped("08:10")))
    }

    @Test
    fun `the screen going off ends the interval even without a pause`() {
        assertEquals(10, minutes(resumed("08:00"), UsageEvent.ScreenOff(at("08:10")), UsageEvent.ScreenOn(at("09:00"))))
    }

    @Test
    fun `an app resumed with the screen off counts from the screen coming on`() {
        val events = arrayOf(
            UsageEvent.ScreenOff(at("08:00")),
            resumed("08:30"),
            UsageEvent.ScreenOn(at("08:40")),
            paused("08:50"),
        )
        assertEquals(10, minutes(*events))
    }

    @Test
    fun `the launcher does not count`() {
        assertEquals(10, minutes(resumed("08:00", "syt"), paused("09:00", "syt"), resumed("09:00"), paused("09:10")))
    }

    @Test
    fun `the events are needed from a day before midnight`() {
        assertEquals(at("00:00", "2026-12-14"), usageEventsStart(now))
    }

    @Test
    fun `without events there is no usage`() {
        assertEquals(DayUsage(Duration.ZERO, 0), dayUsage(emptyList(), now, "syt"))
    }

    @Test
    fun `only the unlocks since midnight count`() {
        val events = listOf("23:00" to "2026-12-14", "00:00" to "2026-12-15", "09:00" to "2026-12-15")
            .map { (time, date) -> UsageEvent.Unlocked(at(time, date)) }
        assertEquals(2, dayUsage(events, now, "syt").unlocks)
    }

    @Test
    fun `a day with a time change lasts what the clock really ran`() {
        // In Madrid, 2027-03-28 jumps from 02:00 to 03:00.
        val zone = ZoneId.of("Europe/Madrid")
        fun madrid(hour: Int) = ZonedDateTime.of(2027, 3, 28, hour, 0, 0, 0, zone)
        val events = listOf(UsageEvent.Resumed(madrid(0).minusHours(1).toInstant(), "a", "a.Main"))

        assertEquals(3, dayUsage(events, madrid(4), "syt").screenTime.toHours())
    }
}
