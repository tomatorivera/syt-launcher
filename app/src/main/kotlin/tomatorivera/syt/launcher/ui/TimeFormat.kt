package tomatorivera.syt.launcher.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoField
import java.util.Locale

// Every time of day shown to the user goes through here, so it follows Android's 12 or 24 hour setting.

/** The formatter of the phone's language for the fields of [skeleton], as [DateFormat.getBestDateTimePattern] takes them. */
fun localizedFormatter(skeleton: String): DateTimeFormatter =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton))

/** A time of day, as "17:00" or "5:00 PM". */
fun timeFormatter(is24Hour: Boolean): DateTimeFormatter =
    if (is24Hour) localizedFormatter("Hm") else twelveHourFormatter("h:mm ")

/** The time on the home screen: as [timeFormatter], with two digits for the hour, as "05:00 PM". */
fun clockFormatter(is24Hour: Boolean): DateTimeFormatter =
    if (is24Hour) localizedFormatter("Hm") else twelveHourFormatter("hh:mm ")

/** A day of the month and a time of day, for what didn't happen today. */
fun dateAndTimeFormatter(is24Hour: Boolean): DateTimeFormatter =
    if (is24Hour) {
        localizedFormatter("MMMdHm")
    } else {
        DateTimeFormatterBuilder()
            .append(localizedFormatter("MMMd"))
            .appendLiteral(", ")
            .append(timeFormatter(is24Hour = false))
            .toFormatter()
    }

// Always "AM" and "PM", as the design writes them: the phone's language could say "p. m.".
private fun twelveHourFormatter(pattern: String): DateTimeFormatter =
    DateTimeFormatterBuilder()
        .appendPattern(pattern)
        .appendText(ChronoField.AMPM_OF_DAY, mapOf(0L to "AM", 1L to "PM"))
        .toFormatter(Locale.getDefault())

fun Context.timeFormatter(): DateTimeFormatter = timeFormatter(DateFormat.is24HourFormat(this))

/** [timeFormatter] for a screen: the setting is read again each time it comes back to the front. */
@Composable
fun rememberTimeFormatter(): DateTimeFormatter {
    val context = LocalContext.current
    var is24Hour by remember { mutableStateOf(DateFormat.is24HourFormat(context)) }
    LifecycleResumeEffect(context) {
        is24Hour = DateFormat.is24HourFormat(context)
        onPauseOrDispose {}
    }
    return remember(is24Hour) { timeFormatter(is24Hour) }
}
