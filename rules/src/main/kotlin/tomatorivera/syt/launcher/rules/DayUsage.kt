package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/** Something the phone recorded that matters to the statistics of the day. */
sealed interface UsageEvent {
    val at: Instant

    /** An activity came to the foreground. */
    data class Resumed(override val at: Instant, val packageName: String, val activity: String) : UsageEvent

    /** An activity left the foreground. */
    data class Paused(override val at: Instant, val packageName: String, val activity: String) : UsageEvent

    /** An activity is no longer visible. It normally follows the [Paused] of the same activity. */
    data class Stopped(override val at: Instant, val packageName: String, val activity: String) : UsageEvent

    data class ScreenOn(override val at: Instant) : UsageEvent

    data class ScreenOff(override val at: Instant) : UsageEvent

    data class Unlocked(override val at: Instant) : UsageEvent
}

/** How much the phone was used since local midnight. */
data class DayUsage(val screenTime: Duration, val unlocks: Int)

/** Local midnight of the day of [now], where the [DayUsage] starts (RF-11). */
fun startOfDay(now: ZonedDateTime): Instant = now.toLocalDate().atStartOfDay(now.zone).toInstant()

/** From when the events are needed: a day before midnight, to see what was already open at midnight. */
fun usageEventsStart(now: ZonedDateTime): Instant = startOfDay(now).minus(Duration.ofDays(1))

/**
 * The time with an app in the foreground and the screen on, and the unlocks, from local midnight to [now].
 * The [events] may start before midnight, so that an app opened the day before counts from midnight.
 * The apps of [excludedPackage] don't count, and two apps at the same time count once.
 */
fun dayUsage(events: List<UsageEvent>, now: ZonedDateTime, excludedPackage: String): DayUsage {
    val midnight = startOfDay(now)
    val until = now.toInstant()
    val foreground = mutableSetOf<Pair<String, String>>()
    // Paused and still to be stopped: that stop is late news, and may arrive after another screen of the same class.
    val stopPending = mutableSetOf<Pair<String, String>>()
    var screenOn = true
    var usingSince: Instant? = null
    var screenTime = Duration.ZERO
    var unlocks = 0

    fun countUpTo(end: Instant) {
        val start = usingSince ?: return
        val from = maxOf(start, midnight)
        if (end > from) screenTime += Duration.between(from, end)
    }

    for (event in events.sortedBy { it.at }) {
        if (event.at > until) break
        when (event) {
            is UsageEvent.Resumed ->
                if (event.packageName != excludedPackage) foreground += event.packageName to event.activity
            is UsageEvent.Paused -> {
                val screen = event.packageName to event.activity
                foreground -= screen
                stopPending += screen
            }
            is UsageEvent.Stopped -> {
                val screen = event.packageName to event.activity
                if (!stopPending.remove(screen)) foreground -= screen
            }
            is UsageEvent.ScreenOn -> screenOn = true
            is UsageEvent.ScreenOff -> {
                screenOn = false
                // Android resumes what is on screen again when it wakes; this also forgets an app whose pause was lost.
                foreground.clear()
            }
            is UsageEvent.Unlocked -> if (event.at >= midnight) unlocks++
        }
        val using = screenOn && foreground.isNotEmpty()
        if (using && usingSince == null) {
            usingSince = event.at
        } else if (!using) {
            countUpTo(event.at)
            usingSince = null
        }
    }
    countUpTo(until)
    return DayUsage(screenTime, unlocks)
}
