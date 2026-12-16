package tomatorivera.syt.launcher

import android.content.res.Resources
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

/** "Hasta hoy a las 18:00" or "Hasta mañana a las 09:00", for an [end] that is today or tomorrow. */
fun untilText(end: LocalDateTime, isToday: Boolean, resources: Resources): String =
    resources.getString(
        if (isToday) R.string.manual_block_until_today else R.string.manual_block_until_tomorrow,
        end.format(TIME_FORMAT),
    )

/** "Hasta mañana a las 09:00, dentro de 14 h 20 min". */
fun ManualBlockPreview.text(resources: Resources): String =
    resources.getString(R.string.manual_block_preview, untilText(end, isToday, resources), duration.text(resources))

/** "35 min", "2 h" or "14 h 20 min", rounding down to whole minutes. */
fun Duration.text(resources: Resources): String {
    val hours = toHours()
    val minutes = toMinutesPart()
    return when {
        hours == 0L -> resources.getString(R.string.duration_minutes, minutes)
        minutes == 0 -> resources.getString(R.string.duration_hours, hours)
        else -> resources.getString(R.string.duration_hours_minutes, hours, minutes)
    }
}
