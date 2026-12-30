package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/** How much the phone was used on [day], from local midnight (RF-11): the usage time and the unlocks. */
data class DayUsage(val day: LocalDate, val usageTime: Duration = Duration.ZERO, val unlocks: Int = 0)

/**
 * A moment as the phone tells it: the [time] of day, which can be changed, and the time [sinceBoot], which only moves
 * forward. The first says which day it is and where midnight falls; how long something lasted comes from the second.
 */
data class Moment(val time: ZonedDateTime, val sinceBoot: Duration)

/**
 * The running count of the day's usage. The phone is in use with the screen on and unlocked. [totals] has the usage
 * time up to the last moment the phone was known to be in use; [openSince] is that moment, as time since the boot,
 * until the screen goes off, and null after it. Only [totals] outlives the process, so whatever happens after it dies
 * is never counted.
 *
 * Every operation takes the current moment, and starts the count again when it is a new day.
 */
data class UsageCount(val totals: DayUsage, val openSince: Duration? = null) {
    /** The user unlocked the phone. The news may arrive late, with the phone no longer [inUse]. */
    fun unlocked(now: Moment, inUse: Boolean): UsageCount {
        val seen = observed(now, inUse)
        return seen.copy(totals = seen.totals.copy(unlocks = seen.totals.unlocks + 1))
    }

    /** The screen came on. Anything still open is from before it went off, and when it did isn't known. */
    fun screenOn(now: Moment, inUse: Boolean): UsageCount = copy(openSince = null).observed(now, inUse)

    /** The screen went off: what was open ends here. */
    fun screenOff(now: Moment): UsageCount = settled(now).copy(openSince = null)

    /**
     * The phone was looked at and found [inUse] or not. In use, the time since the last look counts. Not in use, the
     * open time stays as it is: the screen may have just gone off, and [screenOff] is still to come.
     */
    fun observed(now: Moment, inUse: Boolean): UsageCount =
        if (inUse) settled(now).copy(openSince = now.sinceBoot) else onDayOf(now)

    private fun onDayOf(now: Moment): UsageCount {
        val today = now.time.toLocalDate()
        return if (totals.day == today) this else copy(totals = DayUsage(today))
    }

    /** Adds the open time up to [now], only the part since midnight if it started the day before. */
    private fun settled(now: Moment): UsageCount {
        val rolled = onDayOf(now)
        val since = openSince ?: return rolled
        val midnight = now.time.toLocalDate().atStartOfDay(now.time.zone)
        val added = minOf(now.sinceBoot - since, Duration.between(midnight, now.time))
        return UsageCount(rolled.totals.copy(usageTime = rolled.totals.usageTime + added), now.sinceBoot)
    }
}
