package tomatorivera.syt.launcher.data

import android.content.Context
import androidx.core.content.edit
import java.time.Duration
import java.time.LocalDate
import tomatorivera.syt.launcher.rules.DayUsage

/**
 * The totals of the day in progress, so they survive the process and a restart of the phone. One small record that each
 * write replaces, with nothing about which apps were used. Reading it may touch the disk.
 */
class DayUsageStore(context: Context) {
    private val preferences by lazy { context.getSharedPreferences("day_usage", Context.MODE_PRIVATE) }

    /** What was last written, whatever its day; null if nothing was. */
    fun read(): DayUsage? {
        val day = preferences.getString(DAY, null) ?: return null
        return DayUsage(
            LocalDate.parse(day),
            Duration.ofMillis(preferences.getLong(SCREEN_TIME_MILLIS, 0)),
            preferences.getInt(UNLOCKS, 0),
        )
    }

    fun write(usage: DayUsage) {
        preferences.edit {
            putString(DAY, usage.day.toString())
            putLong(SCREEN_TIME_MILLIS, usage.screenTime.toMillis())
            putInt(UNLOCKS, usage.unlocks)
        }
    }

    private companion object {
        const val DAY = "day"
        const val SCREEN_TIME_MILLIS = "screen_time_millis"
        const val UNLOCKS = "unlocks"
    }
}
