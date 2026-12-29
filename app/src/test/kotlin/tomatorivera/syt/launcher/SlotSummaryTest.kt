package tomatorivera.syt.launcher

import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.ui.timeFormatter

@RunWith(RobolectricTestRunner::class)
class SlotSummaryTest {
    private val resources = ApplicationProvider.getApplicationContext<SytApplication>().resources

    private fun summary(vararg days: DayOfWeek, start: Int = 23, end: Int = 9) =
        ScheduledSlot(TimeSlot(LocalTime.of(start, 0), LocalTime.of(end, 0)), days.toSet()).summary(resources, timeFormatter(is24Hour = true))

    @Test
    fun everyDay() {
        assertEquals("23:00–09:00, todos los días", summary(*DayOfWeek.entries.toTypedArray()))
    }

    @Test
    fun aRunOfThreeOrMoreDaysIsARange() {
        assertEquals("23:00–09:00, lun a vie", summary(*DayOfWeek.entries.take(5).toTypedArray()))
        assertEquals("08:00–10:00, mar a jue", summary(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, start = 8, end = 10))
    }

    @Test
    fun shortRunsAndSeparateDaysAreListed() {
        assertEquals("23:00–09:00, lun, mar, vie", summary(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.FRIDAY))
        assertEquals("23:00–09:00, sáb", summary(DayOfWeek.SATURDAY))
        assertEquals("23:00–09:00, lun a mié, sáb, dom", summary(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
    }

    @Test
    fun theTimesFollowTheSettingOfThePhone() {
        val app = ApplicationProvider.getApplicationContext<SytApplication>()
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "12")
        val twelveHours = ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(9, 0)), ScheduledSlot.EVERY_DAY)
            .summary(resources, app.timeFormatter())

        assertTrue(twelveHours, twelveHours.contains(Regex("11:00\\s*PM–9:00\\s*AM", RegexOption.IGNORE_CASE)))
    }
}
