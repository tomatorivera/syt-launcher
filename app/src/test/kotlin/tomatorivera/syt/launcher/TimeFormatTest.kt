package tomatorivera.syt.launcher

import java.time.LocalDateTime
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import tomatorivera.syt.launcher.ui.clockFormatter
import tomatorivera.syt.launcher.ui.dateAndTimeFormatter
import tomatorivera.syt.launcher.ui.timeFormatter

/** The 12 hour forms are the design's, also where the phone's language would write "p. m.". */
@RunWith(RobolectricTestRunner::class)
class TimeFormatTest {
    private val language = Locale.getDefault()
    private val afternoon = LocalDateTime.of(2026, 12, 15, 14, 20)

    @Before
    fun spanish() {
        Locale.setDefault(Locale.forLanguageTag("es-AR"))
    }

    @After
    fun restore() {
        Locale.setDefault(language)
    }

    @Test
    fun theClockHasTwoDigitsForTheHourAndTheRestHasWhatItNeeds() {
        assertEquals("02:20 PM", afternoon.format(clockFormatter(is24Hour = false)))
        assertEquals("2:20 PM", afternoon.format(timeFormatter(is24Hour = false)))
        assertEquals("12:00 AM", afternoon.withHour(0).withMinute(0).format(timeFormatter(is24Hour = false)))
    }

    @Test
    fun theDateAndTimeAlsoSaysAmOrPm() {
        val written = afternoon.format(dateAndTimeFormatter(is24Hour = false))

        assertEquals(written, true, written.startsWith("15 ") && written.endsWith(", 2:20 PM"))
    }

    @Test
    fun the24HourFormsStayAsTheyWere() {
        assertEquals("14:20", afternoon.format(clockFormatter(is24Hour = true)))
        assertEquals("14:20", afternoon.format(timeFormatter(is24Hour = true)))
    }
}
