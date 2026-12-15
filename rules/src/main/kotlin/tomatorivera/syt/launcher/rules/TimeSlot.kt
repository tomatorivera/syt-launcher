package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalTime

/**
 * A daily time range, from [start] (included) to [end] (excluded), at minute resolution.
 * For now a slot does not cross midnight: one whose [end] is not after its [start] covers no time
 * and is rejected by [validate].
 */
data class TimeSlot(val start: LocalTime, val end: LocalTime) {
    init {
        require(start.second == 0 && start.nano == 0 && end.second == 0 && end.nano == 0) {
            "A TimeSlot has minute resolution"
        }
    }

    operator fun contains(time: LocalTime): Boolean = time >= start && time < end
}

/** A [TimeSlot] together with the days of the week it applies on. */
data class ScheduledSlot(val slot: TimeSlot, val days: Set<DayOfWeek>) {
    companion object {
        val EVERY_DAY: Set<DayOfWeek> = DayOfWeek.entries.toSet()

        fun everyDay(slot: TimeSlot) = ScheduledSlot(slot, EVERY_DAY)
    }
}
