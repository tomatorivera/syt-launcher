package tomatorivera.syt.launcher

import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** The clock of [TestSytApplication] is fixed at 10:00. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class EssentialAppsServiceTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private lateinit var service: ControlService

    @Before
    fun startService() {
        service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(PHONE, ACTIVITY))
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(INSTAGRAM, ACTIVITY))
    }

    private fun windowChanged(pkg: String) {
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = pkg
        event.className = ACTIVITY
        event.eventTime = SystemClock.uptimeMillis()
        service.onAccessibilityEvent(event)
    }

    private fun workRule(vararg packages: String) = BlockDuringRule(
        Rule.NEW_ID, "Work", true, packages.map { Target.App(it) }.toSet(),
        listOf(ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(17, 0)), DayOfWeek.entries.toSet())),
    )

    private fun phoneIsNowTheDefaultDialer() {
        shadowOf(app.getSystemService(TelecomManager::class.java)).setDefaultDialer(PHONE)
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        awaitUntil("the essential apps to be recalculated") { Target.App(PHONE) in app.essentialApps.targets }
    }

    @Test
    fun unlockingThePhoneRecalculatesTheEssentialApps() {
        assertTrue(Target.App(PHONE) !in app.essentialApps.targets)
        phoneIsNowTheDefaultDialer()
    }

    @Test
    fun anEssentialAppInARuleIsNeverBlockedAndTheRuleIsWarnedAboutOnce() {
        phoneIsNowTheDefaultDialer()
        runBlocking { app.ruleRepository.save(workRule(PHONE, INSTAGRAM)) }
        awaitUntil("the service to load the rule") { service.loadedRestrictions.rules.isNotEmpty() }
        awaitUntil("the warning") { warnings() == 1 }

        windowChanged(PHONE)
        assertNull(shadowOf(app).nextStartedActivity)

        windowChanged(INSTAGRAM)
        assertNotNull(shadowOf(app).nextStartedActivity)

        runBlocking { app.ruleRepository.save(workRule(INSTAGRAM)) }
        awaitUntil("the service to load the second rule") { service.loadedRestrictions.rules.size == 2 }
        assertEquals(1, warnings())
    }

    @Test
    fun aServiceThatStartsWithTheRuleAlreadyStoredKnowsTheRealEssentialsBeforeEvaluatingAnything() {
        shadowOf(app.getSystemService(TelecomManager::class.java)).setDefaultDialer(PHONE)
        runBlocking { app.ruleRepository.save(workRule(PHONE)) }

        val restarted = Robolectric.setupService(ControlService::class.java)
        restarted.onServiceConnected()
        awaitUntil("the restarted service to load the rule") { restarted.loadedRestrictions.rules.isNotEmpty() }
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = PHONE
        event.className = ACTIVITY
        event.eventTime = SystemClock.uptimeMillis()
        restarted.onAccessibilityEvent(event)

        assertNull(shadowOf(app).nextStartedActivity)
        assertTrue(Target.App(PHONE) in app.essentialApps.targets)
    }

    @Test
    fun endedManualBlocksAreDeletedWhenTheServiceLoadsTheRestrictions() {
        val start = java.time.LocalDateTime.of(2026, 12, 15, 8, 0)
        runBlocking { app.manualBlockRepository.create(setOf(Target.App(INSTAGRAM)), start, start.plusHours(1)) }

        val restarted = Robolectric.setupService(ControlService::class.java)
        restarted.onServiceConnected()

        awaitUntil("the ended block to be deleted") { runBlocking { app.manualBlockRepository.manualBlocks.first() }.isEmpty() }
    }

    private fun warnings() = DiagnosticLog.current.readAllLines().count { "WARN" in it && "essential" in it && PHONE in it }

    private companion object {
        const val PHONE = "com.moto.phone"
        const val INSTAGRAM = "com.instagram.android"
        const val ACTIVITY = "com.example.MainActivity"
    }
}
