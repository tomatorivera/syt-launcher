package tomatorivera.syt.launcher

import android.content.res.Resources
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import tomatorivera.syt.launcher.rules.ScheduledSlot

/** A readable line for a slot, for example "23:00–09:00, lun a vie". */
fun ScheduledSlot.summary(resources: Resources, time: DateTimeFormatter): String =
    resources.getString(
        R.string.slot_summary,
        slot.start.format(time),
        slot.end.format(time),
        daysSummary(days, resources),
    )

/**
 * The slot of an "Permitir solo en" rule, told apart from the ones that block: "Solo de 7:00 a 8:00 PM". The days are
 * left out when it is every day.
 */
fun ScheduledSlot.allowOnlySummary(resources: Resources, time: DateTimeFormatter): String {
    val end = slot.end.format(time)
    var start = slot.start.format(time)
    // "AM" or "PM" is said once when both ends share it.
    HALVES.firstOrNull { start.endsWith(it) && end.endsWith(it) }?.let { start = start.removeSuffix(it) }
    val times = resources.getString(R.string.slot_allow_only, start, end)
    if (days == ScheduledSlot.EVERY_DAY) return times
    return resources.getString(R.string.slot_allow_only_days, times, daysSummary(days, resources))
}

private val HALVES = listOf(" AM", " PM")

/** "todos los días", or its days in week order with each run of three or more written as "lun a vie". */
private fun daysSummary(days: Set<DayOfWeek>, resources: Resources): String {
    if (days == ScheduledSlot.EVERY_DAY) return resources.getString(R.string.slot_every_day)
    val names = resources.getStringArray(R.array.day_abbreviations)
    return days.map { it.ordinal }.sorted()
        .fold(emptyList<List<Int>>()) { runs, day ->
            if (runs.isNotEmpty() && runs.last().last() == day - 1) runs.dropLast(1) + listOf(runs.last() + day) else runs + listOf(listOf(day))
        }
        .flatMap { run ->
            if (run.size >= MIN_RANGE) {
                listOf(resources.getString(R.string.slot_days_range, names[run.first()], names[run.last()]))
            } else {
                run.map { names[it] }
            }
        }
        .joinToString(", ")
}

private const val MIN_RANGE = 3
