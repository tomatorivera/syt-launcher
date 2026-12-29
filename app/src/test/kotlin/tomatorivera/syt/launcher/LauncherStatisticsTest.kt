package tomatorivera.syt.launcher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.Looper
import android.os.Process
import android.provider.Settings
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowUsageStatsManager

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15, in UTC. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class LauncherStatisticsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private var scenario: ActivityScenario<LauncherActivity>? = null
    private val noAccess = "Dar acceso a uso para ver las estadísticas de hoy"

    @After
    fun close() {
        scenario?.close()
    }

    private fun open() {
        scenario = ActivityScenario.launch(LauncherActivity::class.java)
    }

    // MODE_DEFAULT is what a phone has until the user decides; Robolectric would otherwise allow the op.
    private fun setUsageAccess(mode: Int) {
        shadowOf(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, mode)
    }

    private fun giveUsageAccess() = setUsageAccess(AppOpsManager.MODE_ALLOWED)

    private fun record(time: String, type: Int, packageName: String = "com.instagram.android") {
        val event = ShadowUsageStatsManager.EventBuilder.buildEvent()
            .setTimeStamp(Instant.parse(time).toEpochMilli())
            .setEventType(type)
            .setPackage(packageName)
            .setClass("$packageName.Main")
            .build()
        shadowOf(app.getSystemService(UsageStatsManager::class.java)).addEvent(event)
    }

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun showsTheUnlocksAndTheScreenTimeSinceMidnight() {
        giveUsageAccess()
        record("2026-12-14T23:30:00Z", UsageEvents.Event.ACTIVITY_RESUMED)
        record("2026-12-15T00:15:00Z", UsageEvents.Event.ACTIVITY_PAUSED)
        record("2026-12-15T08:00:00Z", UsageEvents.Event.KEYGUARD_HIDDEN)
        record("2026-12-15T08:00:00Z", UsageEvents.Event.ACTIVITY_RESUMED)
        record("2026-12-15T09:00:00Z", UsageEvents.Event.SCREEN_NON_INTERACTIVE)
        record("2026-12-15T09:30:00Z", UsageEvents.Event.SCREEN_INTERACTIVE)
        record("2026-12-15T09:30:00Z", UsageEvents.Event.KEYGUARD_HIDDEN)
        record("2026-12-15T09:30:00Z", UsageEvents.Event.ACTIVITY_RESUMED, app.packageName)
        open()

        waitForText("1 h 15 min de uso hoy")
        compose.onNodeWithText("2 desbloqueos").assertExists()
        compose.onNodeWithText(noAccess).assertDoesNotExist()
    }

    private fun broadcast(action: String) {
        app.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun unlockingWithTheLauncherInViewReadsTheUnlockAgain() {
        giveUsageAccess()
        open()
        waitForText("0 desbloqueos")

        record("2026-12-15T09:59:00Z", UsageEvents.Event.KEYGUARD_HIDDEN)
        broadcast(Intent.ACTION_USER_PRESENT)

        waitForText("1 desbloqueo")
    }

    @Test
    fun theTotalsStartAgainWhenTheDayChangesInView() {
        giveUsageAccess()
        record("2026-12-15T08:00:00Z", UsageEvents.Event.KEYGUARD_HIDDEN)
        open()
        waitForText("1 desbloqueo")

        app.clock.set(Instant.parse("2026-12-16T00:00:00Z"))
        broadcast(Intent.ACTION_TIME_TICK)

        waitForText("0 desbloqueos")
    }

    @Test
    fun withoutAccessATextOpensTheAndroidSetting() {
        setUsageAccess(AppOpsManager.MODE_DEFAULT)
        open()
        waitForText(noAccess)

        compose.onNodeWithText(noAccess).performClick()

        scenario?.onActivity {
            assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, shadowOf(it).nextStartedActivity.action)
        }
    }

    @Test
    fun theStatisticsAppearWhenComingBackWithAccess() {
        setUsageAccess(AppOpsManager.MODE_DEFAULT)
        record("2026-12-15T08:00:00Z", UsageEvents.Event.KEYGUARD_HIDDEN)
        open()
        waitForText(noAccess)

        scenario?.moveToState(Lifecycle.State.CREATED)
        giveUsageAccess()
        scenario?.moveToState(Lifecycle.State.RESUMED)

        waitForText("1 desbloqueo")
    }
}
