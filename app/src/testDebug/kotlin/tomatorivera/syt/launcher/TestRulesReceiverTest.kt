package tomatorivera.syt.launcher

import tomatorivera.syt.launcher.data.FilteredNotificationEntity
import java.time.Instant
import java.time.Duration
import android.os.Looper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.DoNotDisturbRule
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.NotificationLevels
import tomatorivera.syt.launcher.rules.RuleError
import tomatorivera.syt.launcher.rules.RuleType
import tomatorivera.syt.launcher.rules.SlotRule
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.validate

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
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
        val rule = parseTestRule("Night; com.a, com.b ;22:00-23:30,06:00-07:00") as? SlotRule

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
        val rule = parseTestRule("Nights;com.a;23:00-09:00@mon+tue+fri,13:00-14:00@sat;allow") as? SlotRule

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
    fun parsesSitesAsDomainTargetsNormalized() {
        val rule = parseTestRule("Sites;com.a,site:https://www.YouTube.com/feed,site:m.reddit.com;00:00-23:59")
        assertEquals(
            setOf<Target>(Target.App("com.a"), Target.Domain("youtube.com"), Target.Domain("m.reddit.com")),
            rule?.targets,
        )
    }

    @Test
    fun aSiteThatIsNotADomainRejectsTheWholeRule() {
        assertNull(parseTestRule("Sites;site:youtube;00:00-23:59"))
        assertNull(parseTestRule("Sites;site:;00:00-23:59"))
    }

    @Test
    fun aManualBlockAcceptsSites() {
        assertEquals(
            TestManualBlock(setOf(Target.Domain("youtube.com"), Target.App("com.a")), 5),
            parseTestManualBlock("site:youtube.com,com.a;5"),
        )
        assertNull(parseTestManualBlock("site:nodot;5"))
    }

    @Test
    fun parsesADoNotDisturbRuleWithoutSlots() {
        val rule = parseTestRule("Focus;com.a,com.b;;dnd")

        assertEquals(DoNotDisturbRule(0, "Focus", true, setOf(Target.App("com.a"), Target.App("com.b"))), rule)
        assertEquals(emptyList<RuleError>(), rule?.let(::validate))
    }

    @Test
    fun aDoNotDisturbRuleWithSlotsIsRejected() {
        assertNull(parseTestRule("Focus;com.a;22:00-23:00;dnd"))
    }

    @Test
    fun broadcastsADoNotDisturbRule() {
        broadcast(TestRulesReceiver.ACTION_ADD_RULE, "Focus;com.instagram.android;;dnd")

        assertEquals(RuleType.DoNotDisturb, storedRules().single().type)
    }

    // Manual blocks

    private fun storedBlocks() = runBlocking { app.manualBlockRepository.manualBlocks.first() }

    private fun sendBlockCommand(action: String, block: String? = null) {
        val intent = Intent(action).setPackage(app.packageName)
        if (block != null) intent.putExtra(TestRulesReceiver.EXTRA_BLOCK, block)
        app.sendBroadcast(intent)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun parsesAManualBlockAsTargetsAndMinutes() {
        assertEquals(
            TestManualBlock(setOf(Target.App("com.a"), Target.App("com.b")), 2),
            parseTestManualBlock(" com.a , com.b ;2"),
        )
    }

    @Test
    fun rejectsAManualBlockWithoutTheExpectedShape() {
        assertNull(parseTestManualBlock("com.a"))
        assertNull(parseTestManualBlock("com.a;soon"))
        assertNull(parseTestManualBlock("com.a;5;extra"))
    }

    @Test
    fun broadcastsAManualBlockThatEndsInTheGivenMinutesFromNow() {
        sendBlockCommand(TestRulesReceiver.ACTION_ADD_MANUAL_BLOCK, "com.instagram.android;2")
        awaitUntil("the manual block to be stored") { storedBlocks().isNotEmpty() }

        val block = storedBlocks().single()
        assertEquals(setOf<Target>(Target.App("com.instagram.android")), block.targets)
        assertEquals(LocalDateTime.of(2026, 12, 15, 10, 0), block.start)
        assertEquals(LocalDateTime.of(2026, 12, 15, 10, 2), block.end)
    }

    @Test
    fun aManualBlockOfMoreThan24HoursIsRejectedAndNothingIsStored() {
        sendBlockCommand(TestRulesReceiver.ACTION_ADD_MANUAL_BLOCK, "com.instagram.android;1441")
        awaitUntil("the command to be logged") { logged("Test command ${TestRulesReceiver.ACTION_ADD_MANUAL_BLOCK}") }

        assertEquals(0, storedBlocks().size)
        assertEquals(true, logged("invalid manual block"))
    }

    @Test
    fun broadcastsClearManualBlocks() {
        sendBlockCommand(TestRulesReceiver.ACTION_ADD_MANUAL_BLOCK, "com.instagram.android;30")
        awaitUntil("the manual block to be stored") { storedBlocks().isNotEmpty() }

        sendBlockCommand(TestRulesReceiver.ACTION_CLEAR_MANUAL_BLOCKS)
        awaitUntil("the manual blocks to be deleted") { storedBlocks().isEmpty() }
    }

    private fun markedTargets() = runBlocking { app.reasonRepository.prompts.first() }.map { it.target }

    private fun sendReasonCommand(action: String, configure: Intent.() -> Unit, expected: String) {
        app.sendBroadcast(Intent(action).setPackage(app.packageName).apply(configure))
        shadowOf(Looper.getMainLooper()).idle()
        awaitUntil("the command to answer: $expected") { logged("Test command $action: $expected") }
    }

    @Test
    fun broadcastsReasonPromptsAndTheMinimumLength() {
        sendReasonCommand(
            TestRulesReceiver.ACTION_ADD_REASON_PROMPT,
            { putExtra(TestRulesReceiver.EXTRA_TARGETS, "com.instagram.android,site:youtube.com") },
            "reason prompt saved for 2 targets",
        )
        assertEquals(listOf(Target.App("com.instagram.android"), Target.Domain("youtube.com")), markedTargets())

        sendReasonCommand(
            TestRulesReceiver.ACTION_SET_MIN_REASON_LENGTH,
            { putExtra(TestRulesReceiver.EXTRA_LENGTH, 20) },
            "minimum reason length 20",
        )
        assertEquals(20, runBlocking { app.reasonRepository.minLength.first() })

        sendReasonCommand(TestRulesReceiver.ACTION_CLEAR_REASON_PROMPTS, {}, "reason prompts removed")
        assertEquals(emptyList<Target>(), markedTargets())
    }

    @Test
    fun anEssentialTargetOrAMinimumOutOfRangeIsRejected() {
        sendReasonCommand(
            TestRulesReceiver.ACTION_ADD_REASON_PROMPT,
            { putExtra(TestRulesReceiver.EXTRA_TARGETS, app.packageName) },
            "invalid reason prompt: essential target",
        )
        sendReasonCommand(
            TestRulesReceiver.ACTION_SET_MIN_REASON_LENGTH,
            { putExtra(TestRulesReceiver.EXTRA_LENGTH, 5) },
            "invalid minimum length: 5",
        )
        assertEquals(emptyList<Target>(), markedTargets())
    }

    @Test
    fun broadcastsSetTheNotificationLevelAtOnceButNotSytsOwn() {
        val level = { spec: String ->
            Intent(TestRulesReceiver.ACTION_SET_NOTIFICATION_LEVEL).putExtra(TestRulesReceiver.EXTRA_LEVEL, spec)
        }
        val levels = { runBlocking { app.notificationRepository.levels.first().chosen } }
        fun send(spec: String, expected: String) {
            app.sendBroadcast(level(spec).setPackage(app.packageName))
            awaitUntil("no result for $spec") {
                shadowOf(Looper.getMainLooper()).idle()
                logged("${TestRulesReceiver.ACTION_SET_NOTIFICATION_LEVEL}: $expected")
            }
        }

        send("com.android.shell;filtered", "notification level of com.android.shell set to filtered")
        assertEquals(mapOf(Target.App("com.android.shell") to NotificationLevel.Filtered), levels())
        send("com.android.shell;normal", "notification level of com.android.shell set to normal")
        send("${app.packageName};ignored", "invalid notification level: syt itself")
        send("com.android.shell;loud", "invalid notification level: unreadable")

        assertEquals(emptyMap<Target.App, NotificationLevel>(), levels())
    }

    @Test
    fun broadcastsConfirmTheInitialNotificationChoiceOnceAndForgetIt() {
        val levels = { runBlocking { app.notificationRepository.levels.first() } }
        fun send(action: String, apps: String?, expected: String) {
            val intent = Intent(action).setPackage(app.packageName)
            apps?.let { intent.putExtra(TestRulesReceiver.EXTRA_APPS, it) }
            app.sendBroadcast(intent)
            awaitUntil("no result for $action $apps") {
                shadowOf(Looper.getMainLooper()).idle()
                logged("$action: $expected")
            }
        }
        val confirm = TestRulesReceiver.ACTION_CONFIRM_NOTIFICATION_CHOICE

        send(confirm, "com.whatsapp, com.android.deskclock", "initial choice made with 2 apps that notify")
        assertEquals(NotificationLevel.Normal, levels().of(Target.App("com.whatsapp")))
        assertEquals(NotificationLevel.Filtered, levels().of(Target.App("com.instagram.android")))
        send(confirm, "com.instagram.android", "invalid initial choice: already made")
        send(confirm, null, "invalid initial choice: unreadable")

        send(TestRulesReceiver.ACTION_FORGET_NOTIFICATION_CHOICE, null, "initial choice forgotten")
        assertEquals(NotificationLevels(), levels())
    }

    @Test
    fun broadcastsMakeNotificationsOlderSoTheyExpire() {
        val now = app.clock.instant()
        runBlocking {
            for ((key, age) in listOf("recent" to Duration.ZERO, "older" to Duration.ofDays(5))) {
                val postedAt = now.minus(age).toEpochMilli()
                app.notificationRepository.saveFiltered(FilteredNotificationEntity(key, "com.android.shell", key, "", postedAt, postedAt))
            }
        }
        val age = Intent(TestRulesReceiver.ACTION_AGE_NOTIFICATIONS).putExtra(TestRulesReceiver.EXTRA_DAYS, 3)

        app.sendBroadcast(age.setPackage(app.packageName))

        awaitUntil("no result") {
            shadowOf(Looper.getMainLooper()).idle()
            logged("${TestRulesReceiver.ACTION_AGE_NOTIFICATIONS}: 2 notifications made 3 days older")
        }
        val left = runBlocking { app.notificationRepository.filtered(Instant.EPOCH).first() }
        assertEquals(listOf("recent"), left.map { it.key })
    }

    private fun logged(text: String) = DiagnosticLog.current.readAll().contains(text)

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
