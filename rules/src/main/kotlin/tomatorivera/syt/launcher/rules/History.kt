package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/** A week of the history, from the Monday [monday] to the Sunday after it, in the phone's local dates. */
data class Week(val monday: LocalDate) {
    init {
        require(monday.dayOfWeek == DayOfWeek.MONDAY) { "A week starts on a Monday, not on $monday" }
    }

    val days: List<LocalDate> get() = (0L until DAYS).map(monday::plusDays)

    /** The first day after the week. */
    val end: LocalDate get() = monday.plusDays(DAYS)

    fun previous(): Week = Week(monday.minusDays(DAYS))

    /** The week after this one, or null if it starts after [today]: there is no history ahead. */
    fun next(today: LocalDate): Week? = if (end > today) null else Week(end)

    companion object {
        private const val DAYS = 7L

        fun containing(date: LocalDate): Week = Week(date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
    }
}

/** When an attempt to use a blocked target happened. */
data class AttemptTime(val target: Target, val at: LocalDateTime)

/** How many blocked attempts there were on [day]. */
data class DayAttempts(val day: LocalDate, val count: Int)

/**
 * What the history shows of [week] (RF-48, RF-49). [targets] are the ones with reasons or attempts in it, which are
 * what can be filtered by; [filter] is the one applied, null for all of them. [reasons] go newest first, and
 * [attempts] has the seven days of the week, also the ones without attempts.
 */
data class WeekHistory(
    val week: Week,
    val targets: Set<Target>,
    val filter: Target?,
    val reasons: List<Reason>,
    val attempts: List<DayAttempts>,
)

/**
 * The history of [week] out of [reasons] and [attempts], which may also have other weeks. A [filter] for a target
 * with nothing in the week is not applied.
 */
fun weekHistory(week: Week, reasons: List<Reason>, attempts: List<AttemptTime>, filter: Target?): WeekHistory {
    val days = week.days
    val weekReasons = reasons.filter { it.at.toLocalDate() in days }
    val weekAttempts = attempts.filter { it.at.toLocalDate() in days }
    val targets = (weekReasons.map { it.target } + weekAttempts.map { it.target }).toSet()
    val applied = filter?.takeIf { it in targets }
    val counts = weekAttempts
        .filter { applied == null || it.target == applied }
        .groupingBy { it.at.toLocalDate() }
        .eachCount()
    return WeekHistory(
        week = week,
        targets = targets,
        filter = applied,
        reasons = weekReasons.filter { applied == null || it.target == applied }.sortedByDescending { it.at },
        attempts = days.map { DayAttempts(it, counts[it] ?: 0) },
    )
}
