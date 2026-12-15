package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * A daily time range, from [start] (included) to [end] (excluded), at minute resolution.
 * A slot whose [end] is before its [start] crosses midnight (23:00 to 09:00). One whose [end] equals its [start]
 * is ambiguous ("never" or "all day") and is rejected by [validate].
 */
data class TimeSlot(val start: LocalTime, val end: LocalTime) {
    init {
        require(start.second == 0 && start.nano == 0 && end.second == 0 && end.nano == 0) {
            "A TimeSlot has minute resolution"
        }
    }

    val crossesMidnight: Boolean get() = end < start
}

/** A concrete stretch of time, from [start] (included) to [end] (excluded). */
internal data class Occurrence(val start: LocalDateTime, val end: LocalDateTime) {
    operator fun contains(at: LocalDateTime): Boolean = at >= start && at < end
}

/**
 * A [TimeSlot] together with the days of the week it applies on. A slot that crosses midnight belongs to the day it
 * starts on: Friday's 23:00 to 09:00 goes on through Saturday morning, whether or not Saturday is among [days].
 */
data class ScheduledSlot(val slot: TimeSlot, val days: Set<DayOfWeek>) {
    /** The occurrence that starts on [date], or null if the slot does not apply on that day. */
    internal fun occurrenceStartingOn(date: LocalDate): Occurrence? {
        if (date.dayOfWeek !in days) return null
        val endDate = if (slot.crossesMidnight) date.plusDays(1) else date
        return Occurrence(date.atTime(slot.start), endDate.atTime(slot.end))
    }

    /** The occurrence that covers [at], or null if it falls outside the slot. */
    internal fun occurrenceCovering(at: LocalDateTime): Occurrence? =
        listOf(at.toLocalDate(), at.toLocalDate().minusDays(1))
            .firstNotNullOfOrNull { date -> occurrenceStartingOn(date)?.takeIf { at in it } }

    companion object {
        val EVERY_DAY: Set<DayOfWeek> = DayOfWeek.entries.toSet()

        fun everyDay(slot: TimeSlot) = ScheduledSlot(slot, EVERY_DAY)
    }
}
