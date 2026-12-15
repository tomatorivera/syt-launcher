package tomatorivera.syt.launcher

import android.content.res.Resources
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import tomatorivera.syt.launcher.rules.ScheduledSlot

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

/** A readable line for a slot, for example "23:00–09:00, lun a vie". */
fun ScheduledSlot.summary(resources: Resources): String =
    resources.getString(
        R.string.slot_summary,
        slot.start.format(TIME_FORMAT),
        slot.end.format(TIME_FORMAT),
        daysSummary(days, resources),
    )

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
