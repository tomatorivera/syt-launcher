package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/** How much the phone was used on [day], from local midnight (RF-11): the time in use and the unlocks. */
data class DayUsage(val day: LocalDate, val screenTime: Duration = Duration.ZERO, val unlocks: Int = 0)

/**
 * The running count of the day's usage. The phone is in use with the screen on and unlocked. [totals] has the time up
 * to the last moment the phone was known to be in use; [openSince] is that moment while it still is, and null when it
 * isn't. Only [totals] outlives the process, so whatever happens after it dies is never counted.
 *
 * Every operation takes the current time, and starts the count again when it is a new day.
 */
data class UsageCount(val totals: DayUsage, val openSince: Instant? = null) {
    /** The user unlocked the phone, so it is in use. */
    fun unlocked(now: ZonedDateTime): UsageCount {
        val settled = settled(now)
        return UsageCount(settled.totals.copy(unlocks = settled.totals.unlocks + 1), now.toInstant())
    }

    /** The screen went off: what was open ends here. */
    fun screenOff(now: ZonedDateTime): UsageCount = settled(now).copy(openSince = null)

    /**
     * The phone was looked at and found [inUse] or not. In use, the time since the last look counts. Not in use, the
     * open time is dropped: when it ended isn't known.
     */
    fun observed(now: ZonedDateTime, inUse: Boolean): UsageCount =
        if (inUse) settled(now).copy(openSince = now.toInstant()) else copy(openSince = null).settled(now)

    /** The phone's time was changed: how long the open time lasted can't be told, so it starts over. */
    fun clockChanged(now: ZonedDateTime): UsageCount {
        val dropped = copy(openSince = null).settled(now)
        return if (openSince == null) dropped else dropped.copy(openSince = now.toInstant())
    }

    /** Adds the open time up to [now], only the part since midnight if it started the day before. */
    private fun settled(now: ZonedDateTime): UsageCount {
        val today = now.toLocalDate()
        val kept = if (totals.day == today) totals else DayUsage(today)
        val since = openSince ?: return UsageCount(kept)
        val midnight = today.atStartOfDay(now.zone).toInstant()
        val added = maxOf(Duration.between(maxOf(since, midnight), now.toInstant()), Duration.ZERO)
        return UsageCount(kept.copy(screenTime = kept.screenTime + added), now.toInstant())
    }
}
