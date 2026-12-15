package tomatorivera.syt.launcher

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.RuleError
import tomatorivera.syt.launcher.rules.RuleType
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.validate

@RunWith(RobolectricTestRunner::class)
class TestRulesReceiverTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()

    private fun storedRules() = runBlocking { app.ruleRepository.rules.first() }

    private fun broadcast(action: String, rule: String? = null) {
        val intent = Intent(action).setPackage(app.packageName)
        if (rule != null) intent.putExtra(TestRulesReceiver.EXTRA_RULE, rule)
        app.sendBroadcast(intent)
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        shadowOf(android.os.Looper.getMainLooper()).idle()
        while (System.currentTimeMillis() < deadline && !done(action)) Thread.sleep(POLL_MS)
    }

    private fun done(action: String) = when (action) {
        TestRulesReceiver.ACTION_ADD_RULE -> storedRules().isNotEmpty()
        else -> storedRules().isEmpty()
    }

    @Test
    fun parsesTheOneLineForm() {
        val rule = parseTestRule("Night; com.a, com.b ;22:00-23:30,06:00-07:00")

        assertEquals("Night", rule?.name)
        assertEquals(setOf<Target>(Target.App("com.a"), Target.App("com.b")), rule?.targets)
        assertEquals(
            listOf(LocalTime.of(22, 0) to LocalTime.of(23, 30), LocalTime.of(6, 0) to LocalTime.of(7, 0)),
            rule?.slots?.map { it.slot.start to it.slot.end },
        )
        assertEquals(7, rule?.slots?.first()?.days?.size)
    }

    @Test
    fun parsesTheTypeTheDaysAndASlotCrossingMidnight() {
        val rule = parseTestRule("Nights;com.a;23:00-09:00@mon+tue+fri,13:00-14:00@sat;allow")

        assertEquals(RuleType.AllowOnly, rule?.type)
        assertEquals(
            listOf(LocalTime.of(23, 0) to LocalTime.of(9, 0), LocalTime.of(13, 0) to LocalTime.of(14, 0)),
            rule?.slots?.map { it.slot.start to it.slot.end },
        )
        assertEquals(
            listOf(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.FRIDAY), setOf(DayOfWeek.SATURDAY)),
            rule?.slots?.map { it.days },
        )
    }

    @Test
    fun theTypeIsBlockDuringUnlessAllowIsGiven() {
        assertEquals(RuleType.BlockDuring, parseTestRule("N;com.a;22:00-23:00")?.type)
        assertEquals(RuleType.BlockDuring, parseTestRule("N;com.a;22:00-23:00;block")?.type)
    }

    @Test
    fun rejectsAnUnknownTypeOrDay() {
        assertNull(parseTestRule("N;com.a;22:00-23:00;maybe"))
        assertNull(parseTestRule("N;com.a;22:00-23:00@someday"))
        assertNull(parseTestRule("N;com.a;22:00-23:00@mon@tue"))
    }

    @Test
    fun aSlotWithAnEmptyDayListParsesSoThatValidationReportsIt() {
        val rule = parseTestRule("N;com.a;22:00-23:00@")
        assertEquals(listOf(RuleError.SlotWithoutDays(0)), rule?.let(::validate))
    }

    @Test
    fun rejectsTextWithoutTheExpectedShape() {
        assertNull(parseTestRule("only a name"))
        assertNull(parseTestRule("Night;com.a;22:00"))
        assertNull(parseTestRule("Night;com.a;late-early"))
    }

    @Test
    fun theTestBuildHasTheReceiverProtectedByDump() {
        val receivers = app.packageManager.queryBroadcastReceivers(
            Intent(TestRulesReceiver.ACTION_ADD_RULE).setPackage(app.packageName),
            0,
        )
        assertEquals(1, receivers.size)
        assertEquals("android.permission.DUMP", receivers.single().activityInfo.permission)
    }

    @Test
    fun broadcastsAnAllowOnlyRuleWithDays() {
        broadcast(TestRulesReceiver.ACTION_ADD_RULE, "Lunch;com.instagram.android;23:00-09:00@sat+sun;allow")

        val rule = storedRules().single() as AllowOnlyRule
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), rule.slots.single().days)
        assertEquals(LocalTime.of(23, 0), rule.slots.single().slot.start)
    }

    @Test
    fun broadcastsAddAndClearRules() {
        broadcast(TestRulesReceiver.ACTION_ADD_RULE, "Night;com.instagram.android;22:00-23:30")
        assertEquals("Night", storedRules().single().name)

        broadcast(TestRulesReceiver.ACTION_CLEAR_RULES)
        assertEquals(0, storedRules().size)
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val POLL_MS = 50L
    }
}
