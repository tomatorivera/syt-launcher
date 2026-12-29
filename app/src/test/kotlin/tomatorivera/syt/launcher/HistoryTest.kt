package tomatorivera.syt.launcher

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.Reason
import tomatorivera.syt.launcher.rules.Target

/** The test clock is at Tuesday 2026-12-15, so the current week is 14/12 to 20/12. */
@RunWith(RobolectricTestRunner::class)
// Tall enough for the whole list: a lazy list only composes what fits on the screen.
@Config(application = TestSytApplication::class, qualifiers = "es-rAR-w400dp-h1600dp")
class HistoryTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()

    private val instagram = Target.App("com.instagram.android")
    private val youtube = Target.Domain("youtube.com")

    private fun reason(target: Target, text: String, day: Int, hour: Int = 9, minute: Int = 0) = runBlocking {
        app.reasonRepository.save(Reason(target, text, LocalDateTime.of(2026, 12, day, hour, minute)))
    }

    private fun attempt(target: Target, day: Int, hour: Int = 9, minute: Int = 0) = runBlocking {
        app.blockedAttempts.record(
            BlockedAttempt(target, LocalDateTime.of(2026, 12, day, hour, minute), listOf(BlockCause.ByRule(1, "Night"))),
        )
    }

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNo(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }

    private fun waitForNextWeek() =
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription("Siguiente") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun assertCounts(vararg counts: Int) {
        val days = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
        counts.forEachIndexed { index, count ->
            compose.onNodeWithTag(historyDayTag(index)).assertTextEquals(days[index], count.toString())
        }
    }

    private fun history(test: () -> Unit) {
        ActivityScenario.launch(HistoryActivity::class.java).use {
            waitFor("Historial")
            test()
        }
    }

    @Test
    fun showsTheReasonsAndAttemptsOfTheCurrentWeek() {
        reason(instagram, "answer a friend", day = 14, hour = 0)
        reason(youtube, "look up a recipe", day = 20, hour = 23, minute = 59)
        reason(instagram, "from the week before", day = 13, hour = 23, minute = 59)
        reason(instagram, "from the week after", day = 21, hour = 0)
        attempt(instagram, day = 14, hour = 0)
        attempt(instagram, day = 15)
        attempt(youtube, day = 15)
        attempt(instagram, day = 13, hour = 23, minute = 59)
        attempt(instagram, day = 21, hour = 0)

        history {
            waitFor("answer a friend")
            compose.onNodeWithText("14 dic a 20 dic").assertIsDisplayed()
            compose.onNodeWithText("Instagram, ayer 00:00").assertIsDisplayed()
            compose.onNodeWithText("Sitio: youtube.com, 20 dic, 23:59").assertIsDisplayed()
            compose.onNodeWithText("look up a recipe").assertIsDisplayed()
            compose.onNodeWithText("from the week before").assertDoesNotExist()
            compose.onNodeWithText("from the week after").assertDoesNotExist()
            assertCounts(1, 2, 0, 0, 0, 0, 0)
        }
    }

    @Test
    fun theFilterAppliesToReasonsAndAttempts() {
        reason(instagram, "answer a friend", day = 14)
        reason(youtube, "look up a recipe", day = 14)
        attempt(instagram, day = 14)
        attempt(youtube, day = 15)

        history {
            waitFor("answer a friend")
            compose.onNodeWithText("Todos").assertIsSelected()

            click("Instagram")
            waitForNo("look up a recipe")
            compose.onNodeWithText("Instagram").assertIsSelected()
            compose.onNodeWithText("answer a friend").assertIsDisplayed()
            assertCounts(1, 0, 0, 0, 0, 0, 0)

            click("Todos")
            waitFor("look up a recipe")
            assertCounts(1, 1, 0, 0, 0, 0, 0)
        }
    }

    @Test
    fun movesBetweenWeeksUpToTheCurrentOne() {
        reason(instagram, "answer a friend", day = 15)
        reason(youtube, "from the week before", day = 8)
        attempt(youtube, day = 9)

        history {
            waitFor("answer a friend")
            compose.onNodeWithContentDescription("Siguiente").assertIsNotEnabled()

            compose.onNodeWithContentDescription("Anterior").performClick()
            waitFor("from the week before")
            compose.onNodeWithText("7 dic a 13 dic").assertIsDisplayed()
            compose.onNodeWithText("answer a friend").assertDoesNotExist()
            compose.onNodeWithText("Instagram").assertDoesNotExist()
            assertCounts(0, 0, 1, 0, 0, 0, 0)

            compose.onNodeWithContentDescription("Siguiente").performClick()
            waitFor("answer a friend")
            compose.onNodeWithContentDescription("Siguiente").assertIsNotEnabled()
        }
    }

    @Test
    fun theFilterStaysInAWeekWithoutItsTarget() {
        reason(instagram, "answer a friend", day = 15)
        reason(youtube, "from the week before", day = 8)
        attempt(youtube, day = 9)

        history {
            waitFor("answer a friend")
            click("Instagram")

            compose.onNodeWithContentDescription("Anterior").performClick()
            waitFor("7 dic a 13 dic")
            compose.onNodeWithText("Instagram").assertIsSelected()
            compose.onNodeWithText("from the week before").assertDoesNotExist()
            compose.onNodeWithText("No hay razones en esta semana.").assertIsDisplayed()
            assertCounts(0, 0, 0, 0, 0, 0, 0)
        }
    }

    @Test
    fun theNextWeekOpensWhenItStartsWithTheScreenOpen() {
        history {
            waitFor("14 dic a 20 dic")
            compose.onNodeWithContentDescription("Siguiente").assertIsNotEnabled()

            app.clock.set(Instant.parse("2026-12-21T00:00:00Z"))
            app.sendBroadcast(Intent(Intent.ACTION_TIME_TICK))
            shadowOf(Looper.getMainLooper()).idle()

            waitForNextWeek()
            compose.onNodeWithContentDescription("Siguiente").performClick()
            waitFor("21 dic a 27 dic")
        }
    }

    @Test
    fun theNextWeekIsThereWhenTheScreenIsShownAgain() {
        ActivityScenario.launch(HistoryActivity::class.java).use { scenario ->
            waitFor("14 dic a 20 dic")
            scenario.moveToState(Lifecycle.State.CREATED)
            app.clock.set(Instant.parse("2026-12-21T00:00:00Z"))

            scenario.moveToState(Lifecycle.State.RESUMED)

            waitForNextWeek()
        }
    }

    @Test
    fun aWeekWithNothingSaysSoAndShowsZeros() {
        history {
            waitFor("No hay razones en esta semana.")
            compose.onNodeWithText("Todos").assertDoesNotExist()
            assertCounts(0, 0, 0, 0, 0, 0, 0)
        }
    }

    @Test
    fun anUninstalledAppIsShownByItsPackageName() {
        reason(Target.App("com.example.gone"), "answer a friend", day = 15)

        history {
            waitFor("answer a friend")
            compose.onNodeWithText("com.example.gone, hoy 09:00").assertIsDisplayed()
            compose.onNodeWithText("com.example.gone").assertIsDisplayed()
        }
    }

    @Test
    fun settingsOpensTheHistory() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitFor("Historial")
            compose.onNodeWithText("Historial").performScrollTo().performClick()
            compose.waitForIdle()

            assertEquals(HistoryActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
        }
    }

    @Test
    fun aReasonOfTodayOrYesterdaySaysSo() {
        reason(instagram, "answer a friend", day = 15, hour = 9)
        reason(instagram, "look up a recipe", day = 14, hour = 21)

        history {
            waitFor("Instagram, hoy 09:00")
            compose.onNodeWithText("Instagram, ayer 21:00").assertIsDisplayed()
        }
    }
}
