package tomatorivera.syt.launcher

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.DoNotDisturbRule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15, in UTC. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class LauncherBlockedTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private val instagram = Target.App("com.instagram.android")

    private val blockedInstagram = hasText("Instagram") and
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Bloqueada")

    private fun open(): ActivityScenario<LauncherActivity> {
        val scenario = ActivityScenario.launch(LauncherActivity::class.java)
        compose.onNodeWithTag(LAUNCHER_PAGER_TAG).performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Instagram")).fetchSemanticsNodes().isNotEmpty() }
        return scenario
    }

    private fun waitForDimmed(dimmed: Boolean) =
        compose.waitUntil(5_000) { compose.onAllNodes(blockedInstagram).fetchSemanticsNodes().isNotEmpty() == dimmed }

    private fun top() = compose.onNodeWithText("Instagram").fetchSemanticsNode().positionInRoot.y

    private fun saveSlotRuleUntilEleven() = runBlocking {
        val slot = ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(11, 0)), DayOfWeek.entries.toSet())
        app.ruleRepository.save(BlockDuringRule(0, "Morning", true, setOf(instagram), listOf(slot)))
    }

    private fun setFilter(filter: Int) {
        val notifications = app.getSystemService(NotificationManager::class.java)
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(filter)
        app.sendBroadcast(Intent(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aBlockedAppIsDimmedInItsPlaceAndStillOpens() {
        open().use {
            val before = top()

            saveSlotRuleUntilEleven()
            waitForDimmed(true)

            assertEquals(before, top())
            compose.onNodeWithText("Instagram").performClick()
            assertEquals(
                ComponentName(instagram.packageName, "${instagram.packageName}.Main"),
                shadowOf(app).nextStartedActivity?.component,
            )
        }
    }

    @Test
    fun theEndOfTheSlotIsSeenWhenItsAlarmFires() {
        saveSlotRuleUntilEleven()
        open().use {
            waitForDimmed(true)
            val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
            val alarm = requireNotNull(alarms.nextScheduledAlarm) { "No alarm is set" }

            app.clock.set(Instant.parse("2026-12-15T11:00:00Z"))
            // Time passing alone changes nothing: the launcher doesn't poll.
            compose.waitForIdle()
            waitForDimmed(true)
            requireNotNull(alarm.operation) { "The alarm has no intent" }.send()
            shadowOf(Looper.getMainLooper()).idle()

            waitForDimmed(false)
        }
    }

    @Test
    fun showingTheLauncherAgainLooksAtTheTimeAgain() {
        saveSlotRuleUntilEleven()
        open().use { scenario ->
            waitForDimmed(true)

            scenario.moveToState(Lifecycle.State.CREATED)
            app.clock.set(Instant.parse("2026-12-15T11:00:00Z"))
            scenario.moveToState(Lifecycle.State.RESUMED)

            waitForDimmed(false)
        }
    }

    @Test
    fun doNotDisturbDimsAndUndimsItsTargets() {
        runBlocking { app.ruleRepository.save(DoNotDisturbRule(0, "Focus", true, setOf(instagram))) }
        open().use {
            waitForDimmed(false)

            setFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            waitForDimmed(true)

            setFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            waitForDimmed(false)
        }
    }

    @Test
    fun aNewManualBlockDimsItsTargets() {
        open().use {
            val now = LocalDateTime.parse("2026-12-15T10:00")
            runBlocking { app.manualBlockRepository.create(setOf(instagram), now, now.plusHours(1)) }

            waitForDimmed(true)
        }
    }

    @Test
    fun aFavoriteIsDimmedOnTheHomePageToo() {
        runBlocking { app.favoriteRepository.add(instagram.packageName) }
        saveSlotRuleUntilEleven()
        ActivityScenario.launch(LauncherActivity::class.java).use { waitForDimmed(true) }
    }
}
