package tomatorivera.syt.launcher.rules

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HistoryTest {
    private val instagram = Target.App("com.instagram.android")
    private val youtube = Target.Domain("youtube.com")

    // 2026-12-14 is a Monday.
    private val week = Week(LocalDate.of(2026, 12, 14))

    private fun at(day: Int, hour: Int = 12, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute)

    @Test
    fun `a week goes from Monday to Sunday`() {
        assertEquals(week, Week.containing(LocalDate.of(2026, 12, 14)))
        assertEquals(week, Week.containing(LocalDate.of(2026, 12, 20)))
        assertEquals(week.previous(), Week.containing(LocalDate.of(2026, 12, 13)))
        assertEquals((14..20).map { LocalDate.of(2026, 12, it) }, week.days)
    }

    @Test
    fun `a week can cross the year`() {
        assertEquals(Week(LocalDate.of(2026, 12, 28)), Week.containing(LocalDate.of(2027, 1, 3)))
    }

    @Test
    fun `there is no week after the current one`() {
        assertNull(week.next(today = LocalDate.of(2026, 12, 14)))
        assertNull(week.next(today = LocalDate.of(2026, 12, 20)))
        assertEquals(week, week.previous().next(today = LocalDate.of(2026, 12, 20)))
        assertEquals(Week(LocalDate.of(2026, 12, 21)), week.next(today = LocalDate.of(2026, 12, 21)))
    }

    @Test
    fun `attempts are counted by day, with the days without attempts in zero`() {
        val attempts = listOf(
            BlockedAttemptTime(instagram, at(14, 0, 0)),
            BlockedAttemptTime(instagram, at(16, 9)),
            BlockedAttemptTime(youtube, at(16, 23, 59)),
            BlockedAttemptTime(instagram, at(20, 23, 59)),
            BlockedAttemptTime(instagram, at(13, 23, 59)),
            BlockedAttemptTime(instagram, at(21, 0, 0)),
        )

        val history = weekHistory(week, emptyList(), attempts, filter = null)

        assertEquals(week.days, history.attempts.map { it.day })
        assertEquals(listOf(1, 0, 2, 0, 0, 0, 1), history.attempts.map { it.count })
    }

    @Test
    fun `attempts are also counted by target over the week, whatever the filter`() {
        val attempts = listOf(
            BlockedAttemptTime(instagram, at(14)),
            BlockedAttemptTime(instagram, at(16)),
            BlockedAttemptTime(youtube, at(16)),
            BlockedAttemptTime(youtube, at(13)),
        )

        val history = weekHistory(week, emptyList(), attempts, filter = youtube)

        assertEquals(mapOf<Target, Int>(instagram to 2, youtube to 1), history.attemptsByTarget)
    }

    @Test
    fun `a day with a time change counts as one day`() {
        // In Santiago the clocks jump from 00:00 to 01:00 on Sunday 2026-09-06, a day of 23 hours.
        val santiago = ZoneId.of("America/Santiago")
        fun local(day: Int, hour: Int, minute: Int) =
            ZonedDateTime.of(2026, 9, day, hour, minute, 0, 0, santiago).toLocalDateTime()
        val changeWeek = Week.containing(local(6, 1, 0).toLocalDate())
        val attempts = listOf(local(5, 23, 59), local(6, 1, 0), local(6, 23, 59)).map { BlockedAttemptTime(instagram, it) }

        val history = weekHistory(changeWeek, emptyList(), attempts, filter = null)

        assertEquals(LocalDate.of(2026, 8, 31), changeWeek.monday)
        assertEquals(listOf(0, 0, 0, 0, 0, 1, 2), history.attempts.map { it.count })
    }

    @Test
    fun `the targets are those with reasons or attempts that week, and reasons go newest first`() {
        val older = Reason(instagram, "answer a friend", at(15, 9))
        val newer = Reason(instagram, "post the photos", at(17, 9))
        val outside = Reason(Target.App("com.twitter.android"), "last week", at(13))

        val history = weekHistory(week, listOf(older, outside, newer), listOf(BlockedAttemptTime(youtube, at(16))), null)

        assertEquals(setOf(instagram, youtube), history.targets)
        assertEquals(listOf(newer, older), history.reasons)
    }

    @Test
    fun `the filter applies to reasons and attempts`() {
        val reason = Reason(instagram, "answer a friend", at(15))
        val reasons = listOf(reason, Reason(youtube, "a recipe", at(15)))
        val attempts = listOf(BlockedAttemptTime(instagram, at(14)), BlockedAttemptTime(youtube, at(16)))

        val history = weekHistory(week, reasons, attempts, filter = instagram)

        assertEquals(instagram, history.filter)
        assertEquals(setOf(instagram, youtube), history.targets)
        assertEquals(listOf(reason), history.reasons)
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 0), history.attempts.map { it.count })
    }

    @Test
    fun `a filter for a target with nothing that week stays applied and is still offered`() {
        val history = weekHistory(
            week,
            listOf(Reason(youtube, "a recipe", at(15))),
            listOf(BlockedAttemptTime(youtube, at(16))),
            filter = instagram,
        )

        assertEquals(instagram, history.filter)
        assertEquals(setOf(instagram, youtube), history.targets)
        assertEquals(emptyList<Reason>(), history.reasons)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0), history.attempts.map { it.count })
    }
}
