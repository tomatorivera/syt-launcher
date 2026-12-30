package tomatorivera.syt.launcher

import android.app.Activity
import android.app.AlarmManager
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.TimeZone
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import tomatorivera.syt.launcher.data.PendingChangeEntity
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.data.UndoWindowEntity
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.Access
import tomatorivera.syt.launcher.rules.AddReasonPrompt
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.CreateManualBlock
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.ExtendManualBlock
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Rule as DomainRule
import tomatorivera.syt.launcher.rules.SaveRule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.rules.UndoWindow
import tomatorivera.syt.launcher.rules.evaluate
import tomatorivera.syt.launcher.rules.undoableEntries

private const val WAIT_MS = 10_000L
private val INSTAGRAM = Target.App("com.instagram.android")

private val app get() = ApplicationProvider.getApplicationContext<TestSytApplication>()

private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))

private fun rules() = runBlocking { app.ruleRepository.rules.first() }

private fun pending() = runBlocking { app.configChanges.pending.first() }

private fun allDay(name: String = "Day") = BlockDuringRule(
    DomainRule.NEW_ID,
    name,
    true,
    setOf(INSTAGRAM),
    listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(0, 0), LocalTime.of(23, 59)))),
)

private fun isBlocked(): Boolean = runBlocking {
    evaluate(app.restrictions.first(), INSTAGRAM, LocalDateTime.now(app.clock)) is Access.Blocked
}

private fun submit(request: tomatorivera.syt.launcher.rules.ChangeRequest) = runBlocking { app.configChanges.submit(request) }

private fun storeRule(name: String = "Day") = runBlocking { app.ruleRepository.save(allDay(name)) }

private fun passTheWait() = app.clock.set(app.clock.instant() + app.changeDelay)

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15 until a test moves it; the wait is 24 hours. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ConfigChangesTest {
    private val due = Instant.parse("2026-12-16T10:00:00Z")

    @Test
    fun aLooseningChangeWaitsAndTheAlarmIsSetForIt() {
        val id = storeRule()

        assertEquals(ChangeResult.Delayed(due), submit(DeleteRule(id)))

        assertEquals(true, isBlocked())
        assertEquals(listOf(DeleteRule(id)), pending().map { it.request })
        // The rule's own end comes first; the pending change is next after it.
        app.clock.set(Instant.parse("2026-12-16T00:00:30Z"))
        runBlocking { app.alarmScheduler.reschedule(RescheduleReason.TimeChanged) }
        assertEquals(due.toEpochMilli(), alarms.peekNextScheduledAlarm()?.triggerAtTime)
    }

    @Test
    fun itIsNotAppliedBeforeItsTimeAndApplyingItAgainChangesNothing() {
        val id = storeRule()
        submit(DeleteRule(id))

        app.clock.set(due - Duration.ofSeconds(1))
        assertEquals(false, runBlocking { app.configChanges.applyDue() })
        assertEquals(1, rules().size)

        app.clock.set(due)
        assertEquals(true, runBlocking { app.configChanges.applyDue() })
        assertEquals(false, runBlocking { app.configChanges.applyDue() })
        assertEquals(emptyList<DomainRule>(), rules())
        assertEquals(0, pending().size)
    }

    @Test
    fun changingTheTimeZoneDoesNotShortenTheWait() {
        val id = storeRule()
        submit(DeleteRule(id))

        TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
        app.clock.set(due - Duration.ofHours(1))

        assertEquals(false, runBlocking { app.configChanges.applyDue() })
        assertEquals(1, rules().size)
    }

    @Test
    fun aChangeDueInTheRepeatedHourAtTheEndOfDaylightSavingKeepsItsInstant() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        // The clocks go back from 2:00 to 1:00 on 2027-11-07, so 1:30 comes twice: this is the second time.
        val secondPass = Instant.parse("2027-11-07T06:30:00Z")
        app.clock.set(secondPass - app.changeDelay)
        val id = storeRule()
        submit(DeleteRule(id))

        // Past the last edge of the rule before the change is due, and before the first pass of 1:30.
        app.clock.set(Instant.parse("2027-11-07T05:00:00Z"))
        runBlocking { app.alarmScheduler.reschedule(RescheduleReason.TimeChanged) }

        assertEquals(secondPass.toEpochMilli(), alarms.peekNextScheduledAlarm()?.triggerAtTime)
    }

    @Test
    fun aPendingChangeOfARuleThatIsGoneIsDiscarded() {
        val id = storeRule()
        submit(SetRuleActive(id, false))
        runBlocking { app.ruleRepository.delete(id) }
        passTheWait()

        runBlocking { app.configChanges.applyDue() }

        assertEquals(0, pending().size)
        assertEquals(emptyList<DomainRule>(), rules())
    }

    @Test
    fun aChangeOfARuleWithAPendingOneTakesItsPlaceAndTheValueInForceCancelsIt() {
        val id = storeRule()
        submit(DeleteRule(id))
        val rule = rules().single() as BlockDuringRule

        app.clock.set(app.clock.instant() + Duration.ofHours(1))
        val dueAt = app.clock.instant() + app.changeDelay
        assertEquals(ChangeResult.Delayed(dueAt), submit(SetRuleActive(id, false)))
        assertEquals(listOf<ChangeRequest>(SetRuleActive(id, false)), pending().map { it.request })

        assertEquals(ChangeResult.Cancelled, submit(SaveRule(rule)))
        assertEquals(emptyList<PendingChange>(), pending())
        assertEquals(listOf<DomainRule>(rule), rules())
    }

    @Test
    fun aTighteningChangeTakesThePlaceOfThePendingOneAtOnce() {
        val id = storeRule()
        val rule = rules().single() as BlockDuringRule
        submit(DeleteRule(id))
        val wider = rule.copy(targets = rule.targets + Target.Domain("youtube.com"))

        assertTrue(submit(SaveRule(wider)) is ChangeResult.Undoable)

        assertEquals(emptyList<PendingChange>(), pending())
        assertEquals(listOf<DomainRule>(wider), rules())
    }

    @Test
    fun aPendingChangeIsNotReplacedWhenTheNewOneCannotBeWritten() {
        val id = storeRule()
        submit(DeleteRule(id))
        val before = pending()
        failOn("INSERT ON pending_changes")

        assertThrows(SQLiteException::class.java) { submit(SetRuleActive(id, false)) }

        assertEquals(before, pending())
    }

    @Test
    fun aPendingEditKeepsTheOldVersionAndThenAppliesWhole() {
        val id = storeRule()
        val edited = (rules().single() as BlockDuringRule).copy(
            name = "Short, \"quoted\" | 100%",
            targets = setOf(Target.Domain("youtube.com")),
            slots = listOf(ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(9, 0)), setOf(java.time.DayOfWeek.MONDAY))),
        )

        submit(SaveRule(edited))
        assertEquals("Day", rules().single().name)
        assertEquals(listOf(SaveRule(edited)), pending().map { it.request })

        passTheWait()
        runBlocking { app.configChanges.applyDue() }
        assertEquals(edited.copy(id = id), rules().single())
    }

    @Test
    fun cancellingLeavesTheRuleAsItWas() {
        val id = storeRule()
        submit(DeleteRule(id))

        runBlocking { app.configChanges.cancel(pending().single().id) }
        passTheWait()
        runBlocking { app.configChanges.applyDue() }

        assertEquals(listOf(id), rules().map { it.id })
        assertEquals(true, DiagnosticLog.current.readAll().contains("Cancelled pending change"))
    }

    @Test
    fun theLogSaysWhatWasAskedAndWhenItAppliesWithoutNames() {
        val id = storeRule("Secret name")
        submit(DeleteRule(id))
        passTheWait()
        runBlocking { app.configChanges.applyDue() }

        val log = DiagnosticLog.current.readAll()
        assertEquals(true, log.contains("Requested deleting rule $id: loosening, applies at 2026-12-16T10:00"))
        assertEquals(true, log.contains("Applied pending change 1 (deleting rule $id)"))
        assertEquals(false, log.contains("Secret name"))
    }

    @Test
    fun aChangeThatBecomesDueWhileTheAlarmIsBeingSetGetsAnImmediateOne() {
        val now = app.clock.instant()
        val dueAt = now + Duration.ofSeconds(1)
        val scheduler = AlarmScheduler(app, app.clock) {
            // Time passes between applying what is due and setting the alarm.
            app.clock.set(dueAt + Duration.ofSeconds(1))
            ScheduledState(Restrictions(emptyList()), listOf(PendingChange(1, DeleteRule(1), now, dueAt)))
        }

        runBlocking { scheduler.reschedule(RescheduleReason.TimeChanged) }

        assertEquals(dueAt.toEpochMilli(), alarms.peekNextScheduledAlarm()?.triggerAtTime)
    }

    @Test
    fun applyingWhatIsDueSetsTheAlarmAgainEvenIfWhoAskedIsGone() {
        submit(DeleteRule(storeRule()))
        passTheWait()

        runBlocking {
            val asking = launch(start = CoroutineStart.UNDISPATCHED) { app.configChanges.applyDue() }
            asking.cancel()
            asking.join()
        }

        assertEquals(true, DiagnosticLog.current.readAll().contains("because pending changes were applied"))
    }

    @Test
    fun aRejectedRequestStillSetsTheAlarmForWhatItAppliedOnTheWay() {
        submit(DeleteRule(storeRule()))
        passTheWait()

        assertEquals(ChangeResult.Missing, submit(DeleteRule(99)))

        assertEquals(true, DiagnosticLog.current.readAll().contains("because pending changes were applied"))
    }

    @Test
    fun anUndoThatIsRefusedStillSetsTheAlarmForWhatItAppliedOnTheWay() {
        submit(DeleteRule(storeRule()))
        passTheWait()

        assertEquals(ChangeResult.Expired, runBlocking { app.configChanges.undo(99) })

        assertEquals(true, DiagnosticLog.current.readAll().contains("because pending changes were applied"))
    }

    @Test
    fun aChangeThatIsNotStoredIsNotLoggedAsApplied() {
        failOn("INSERT ON undo_windows")

        assertThrows(SQLiteException::class.java) { submit(SaveRule(allDay())) }
        assertThrows(SQLiteException::class.java) {
            val start = LocalDateTime.of(2026, 12, 15, 10, 0)
            submit(CreateManualBlock(setOf(INSTAGRAM), start, start.plusHours(1)))
        }

        val log = DiagnosticLog.current.readAll()
        assertEquals(false, log.contains("applied"))
        assertEquals(false, log.contains("Manual block 1 created"))
        assertEquals(emptyList<DomainRule>(), rules())
    }

    @Test
    fun aPendingChangeThatIsNotStoredIsNotLoggedAsApplied() {
        submit(DeleteRule(storeRule()))
        passTheWait()
        failOn("DELETE ON pending_changes")

        assertThrows(SQLiteException::class.java) { runBlocking { app.configChanges.applyDue() } }

        assertEquals(false, DiagnosticLog.current.readAll().contains("Applied pending change"))
        assertEquals(1, rules().size)
    }

    @Test
    fun aStoredChangeThatCannotBeReadIsIgnoredAndTheRestGoesOn() {
        submit(DeleteRule(storeRule()))
        val database = SytDatabase.open(app)
        runBlocking {
            // A newer format, a cut row and a date that isn't one.
            listOf("2|delete_rule|1", "1|save_rule", "1|extend_manual_block|1|soon").forEach {
                database.changeDao().insertPending(PendingChangeEntity(0, it, 0, 0))
                database.changeDao().insertUndoWindow(UndoWindowEntity(0, it, it, Long.MAX_VALUE))
            }
        }
        database.close()
        passTheWait()

        runBlocking { app.alarmScheduler.reschedule(RescheduleReason.AlarmFired) }

        assertEquals(emptyList<DomainRule>(), rules())
        assertEquals(emptyList<PendingChange>(), pending())
        assertEquals(emptyList<UndoWindow>(), runBlocking { app.configChanges.undoWindows.first() })
        assertEquals(ChangeResult.Undoable(app.clock.instant() + Duration.ofMinutes(10)), submit(SaveRule(allDay())))
        val log = DiagnosticLog.current.readAll()
        assertEquals(true, log.contains("Ignored pending change"))
        assertEquals(true, log.contains("Ignored undo window"))
        assertEquals(true, log.contains("because the alarm fired"))
    }

    /** Makes the database refuse [event], so the transaction it is part of is rolled back. */
    private fun failOn(event: String) {
        val database = SytDatabase.open(app)
        database.openHelper.writableDatabase.execSQL("CREATE TRIGGER refuse BEFORE $event BEGIN SELECT RAISE(ABORT, 'refused'); END")
        database.close()
    }

    @Test
    fun restartingThePhoneAppliesWhatBecameDueWhileItWasOff() {
        val id = storeRule()
        submit(DeleteRule(id))
        passTheWait()

        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED))
        shadowOf(Looper.getMainLooper()).idle()

        awaitUntil("the pending change to be applied") { rules().isEmpty() }
        awaitUntil("the alarm to be settled") {
            DiagnosticLog.current.readAll().contains("because the phone restarted")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class UndoWindowTest {
    private fun windows() = runBlocking { app.configChanges.undoWindows.first() }

    // The one offered: of several open for one thing, the oldest.
    private fun undo() = runBlocking { app.configChanges.undo(undoableEntries(windows()).single().id) }

    private fun blocks() = runBlocking { app.manualBlockRepository.manualBlocks.first() }

    private val expiry = Instant.parse("2026-12-15T10:10:00Z")

    private fun createRule(): Long {
        assertEquals(ChangeResult.Undoable(expiry), submit(SaveRule(allDay())))
        return rules().single().id
    }

    @Test
    fun aTighteningChangeIsUndoneAtOnce() {
        createRule()

        assertEquals(ChangeResult.Applied, undo())

        assertEquals(emptyList<DomainRule>(), rules())
        assertEquals(0, windows().size)
        assertEquals(true, DiagnosticLog.current.readAll().contains("Undone: saving a new rule"))
    }

    @Test
    fun pastTheWindowItCannotBeUndone() {
        createRule()
        app.clock.set(expiry)

        assertEquals(ChangeResult.Expired, undo())
        assertEquals(1, rules().size)
    }

    @Test
    fun severalTighteningChangesOfARuleAreUndoneAtOnceBackToTheOldestOneOpen() {
        val id = storeRule()
        val rule = rules().single() as BlockDuringRule
        val wider = rule.copy(targets = rule.targets + Target.App("com.twitter.android"))
        submit(SaveRule(wider))
        submit(SaveRule(wider.copy(targets = wider.targets + Target.Domain("youtube.com"))))
        assertEquals(2, windows().size)

        undo()

        assertEquals(listOf<DomainRule>(rule), rules())
        assertEquals(listOf(id), rules().map { it.id })
        assertEquals(0, windows().size)
    }

    @Test
    fun aRuleWithAPendingChangeCannotBeUndoneUntilItIsCancelled() {
        val id = storeRule()
        val rule = rules().single() as BlockDuringRule
        submit(SaveRule(rule.copy(targets = rule.targets + Target.Domain("youtube.com"))))
        submit(DeleteRule(id))

        assertEquals(ChangeResult.Locked, undo())
        runBlocking { app.configChanges.cancel(pending().single().id) }
        assertEquals(ChangeResult.Applied, undo())
    }

    @Test
    fun anAppliedPendingChangeTakesTheUndoOfItsRuleAway() {
        val id = createRule()
        submit(DeleteRule(id))
        passTheWait()

        runBlocking { app.configChanges.applyDue() }

        assertEquals(0, windows().size)
        assertEquals(emptyList<DomainRule>(), rules())
    }

    @Test
    fun aDeletionThatTightenedIsUndoneWithTheSameRule() {
        val lunch = AllowOnlyRule(
            DomainRule.NEW_ID, "Lunch", true, setOf(INSTAGRAM),
            listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(13, 0), LocalTime.of(14, 0)))),
        )
        val ids = runBlocking {
            listOf(app.ruleRepository.save(lunch), app.ruleRepository.save(lunch.copy(name = "Night")))
        }
        val before = rules()
        // Both give the same free hour, so deleting one changes nothing: there is nothing to undo.
        assertEquals(ChangeResult.Applied, submit(DeleteRule(ids[1])))
        assertEquals(0, windows().size)

        val dinner = lunch.copy(name = "Dinner", slots = listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(20, 0), LocalTime.of(21, 0)))))
        val dinnerId = runBlocking { app.ruleRepository.save(dinner) }
        assertEquals(ChangeResult.Undoable(expiry), submit(DeleteRule(dinnerId)))
        undo()

        assertEquals(listOf(before[0], dinner.copy(id = dinnerId)), rules())
    }

    @Test
    fun aManualBlockIsCancelledAndAnExtensionUndoneOnlyInsideTheirWindows() {
        val start = LocalDateTime.of(2026, 12, 15, 10, 0)
        submit(CreateManualBlock(setOf(INSTAGRAM), start, start.plusHours(1)))
        val id = blocks().single().id
        undo()
        assertEquals(emptyList<ManualBlock>(), blocks())

        submit(CreateManualBlock(setOf(INSTAGRAM), start, start.plusHours(1)))
        val second = blocks().single().id
        assertEquals(false, id == second)
        app.clock.set(expiry)
        submit(ExtendManualBlock(second, start.plusHours(2)))
        undo()
        assertEquals(start.plusHours(1), blocks().single().end)

        submit(ExtendManualBlock(second, start.plusHours(3)))
        app.clock.set(expiry + Duration.ofMinutes(10))
        assertEquals(ChangeResult.Expired, undo())
        assertEquals(start.plusHours(3), blocks().single().end)
    }

    @Test
    fun undoingADeactivationDoesNotBringBackAnEditMadeWhileTheRuleWasOff() {
        fun allow(name: String, from: LocalTime, to: LocalTime) = AllowOnlyRule(
            DomainRule.NEW_ID, name, true, setOf(INSTAGRAM), listOf(ScheduledSlot.everyDay(TimeSlot(from, to))),
        )
        val original = allow("A", LocalTime.of(10, 0), LocalTime.of(11, 0))
        val id = runBlocking {
            app.ruleRepository.save(allow("X", LocalTime.of(10, 0), LocalTime.of(10, 30)))
            app.ruleRepository.save(original)
        }
        assertEquals(ChangeResult.Undoable(expiry), submit(SetRuleActive(id, false)))
        val allDay = listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(0, 0), LocalTime.of(23, 59))))
        val inactive = rules().single { it.id == id } as AllowOnlyRule
        assertEquals(ChangeResult.Applied, submit(SaveRule(inactive.copy(slots = allDay))))

        assertEquals(ChangeResult.Applied, undo())

        assertEquals(original.copy(id = id), rules().single { it.id == id })
    }

    @Test
    fun freeTimeAddedWhileARuleCanBeUndoneWaits() {
        runBlocking {
            app.ruleRepository.save(
                AllowOnlyRule(
                    DomainRule.NEW_ID, "Lunch", true, setOf(INSTAGRAM),
                    listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(13, 0), LocalTime.of(14, 0)))),
                ),
            )
        }
        val allWeek = listOf(
            ScheduledSlot.everyDay(TimeSlot(LocalTime.of(0, 0), LocalTime.of(23, 0))),
            ScheduledSlot.everyDay(TimeSlot(LocalTime.of(23, 0), LocalTime.of(0, 0))),
        )
        submit(SaveRule(allDay("Block").copy(slots = allWeek)))

        val night = AllowOnlyRule(
            DomainRule.NEW_ID, "Night", true, setOf(INSTAGRAM),
            listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(20, 0), LocalTime.of(22, 0)))),
        )
        assertEquals(ChangeResult.Delayed(Instant.parse("2026-12-16T10:00:00Z")), submit(SaveRule(night)))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class UndoScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun waitFor(text: String) =
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitUntilGone(text: String) =
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }

    private fun undoButtons() = compose.onAllNodes(hasContentDescription("Deshacer")).fetchSemanticsNodes()

    private fun waitForUndo() = compose.waitUntil(WAIT_MS) { undoButtons().isNotEmpty() }

    private fun waitUntilNoUndo() = compose.waitUntil(WAIT_MS) { undoButtons().isEmpty() }

    private fun tick() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun createBlock() {
        val start = LocalDateTime.of(2026, 12, 15, 10, 0)
        submit(CreateManualBlock(setOf(INSTAGRAM), start, start.plusHours(2)))
    }

    /** The screen of a topic lists its own change, not that of another, and undoes it there. */
    private fun <T : Activity> undoesOnItsScreen(screen: Class<T>, title: String, foreign: String) {
        ActivityScenario.launch<T>(screen).use {
            waitFor(title)
            compose.onNodeWithText(foreign).assertDoesNotExist()

            compose.onNodeWithContentDescription("Deshacer").performClick()

            waitUntilGone(title)
        }
    }

    @Test
    fun theRulesScreenUndoesItsOwnChanges() {
        submit(SaveRule(allDay()))
        submit(SetNotificationLevel(INSTAGRAM, NotificationLevel.Ignored))

        undoesOnItsScreen(
            RulesActivity::class.java,
            "Crear la regla \"Day\"",
            "Pasar las notificaciones de Instagram a Ignorada",
        )

        assertEquals(emptyList<DomainRule>(), rules())
    }

    @Test
    fun theNotificationLevelsScreenUndoesItsOwnChanges() {
        submit(SaveRule(allDay()))
        submit(SetNotificationLevel(INSTAGRAM, NotificationLevel.Ignored))

        undoesOnItsScreen(
            NotificationLevelsActivity::class.java,
            "Pasar las notificaciones de Instagram a Ignorada",
            "Crear la regla \"Day\"",
        )

        val level = runBlocking { app.notificationRepository.levels.first().of(INSTAGRAM) }
        assertEquals(NotificationLevel.Normal, level)
        assertEquals(1, rules().size)
    }

    @Test
    fun theReasonPromptsScreenUndoesItsOwnChanges() {
        submit(SaveRule(allDay()))
        submit(AddReasonPrompt(INSTAGRAM))

        undoesOnItsScreen(ReasonPromptsActivity::class.java, "Pedir razón para Instagram", "Crear la regla \"Day\"")

        assertEquals(emptyList<Any>(), runBlocking { app.reasonRepository.currentPrompts() })
    }

    @Test
    fun theManualBlockScreenUndoesItsOwnChanges() {
        submit(SaveRule(allDay()))
        createBlock()

        undoesOnItsScreen(ManualBlockActivity::class.java, "Bloqueo manual de Instagram", "Crear la regla \"Day\"")

        assertEquals(emptyList<ManualBlock>(), runBlocking { app.manualBlockRepository.manualBlocks.first() })
    }

    @Test
    fun settingsOffersToUndoATighteningChangeAndRestores() {
        submit(SaveRule(allDay()))
        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitFor("Crear la regla \"Day\"")
            compose.onNodeWithText("Quedan 10 min 0 s").performScrollTo().assertIsDisplayed()

            compose.onNodeWithContentDescription("Deshacer").performScrollTo().performClick()

            waitUntilNoUndo()
            waitUntilGone("Crear la regla \"Day\"")
        }
        assertEquals(emptyList<DomainRule>(), rules())
    }

    @Test
    fun tenMinutesLaterUndoIsNotOffered() {
        submit(SaveRule(allDay()))
        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitForUndo()

            app.clock.set(app.clock.instant() + Duration.ofMinutes(10))
            tick()

            waitUntilNoUndo()
        }
    }

    @Test
    fun aManualBlockOffersToCancelItOnlyInsideTheWindow() {
        createBlock()
        ActivityScenario.launch(ManualBlockActivity::class.java).use {
            waitFor("Cancelar")

            app.clock.set(app.clock.instant() + Duration.ofMinutes(10))
            tick()

            waitUntilGone("Cancelar")
            compose.onNodeWithText("Extender").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun settingsOffersToUndoANewManualBlock() {
        createBlock()
        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitFor("Bloqueo manual de Instagram")

            compose.onNodeWithContentDescription("Deshacer").performScrollTo().performClick()

            waitUntilGone("Bloqueo manual de Instagram")
        }
        assertEquals(emptyList<ManualBlock>(), runBlocking { app.manualBlockRepository.manualBlocks.first() })
    }

    @Test
    fun cancellingANewManualBlockRemovesIt() {
        createBlock()
        ActivityScenario.launch(ManualBlockActivity::class.java).use {
            waitFor("Cancelar")

            compose.onNodeWithText("Cancelar").performScrollTo().performClick()

            waitFor("No hay bloqueos manuales en curso.")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class PendingChangesScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun waitFor(text: String) =
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitUntilGone(text: String) =
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }

    @Test
    fun settingsListsThePendingChangeWithItsCountdownAndCancelsIt() {
        val id = storeRule()
        submit(DeleteRule(id))
        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitFor("Borrar la regla \"Day\"")
            compose.onNodeWithText("Se aplica en 24 h 0 min 0 s").performScrollTo().assertIsDisplayed()
            app.clock.set(app.clock.instant() + Duration.ofSeconds(61))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            compose.mainClock.advanceTimeBy(1_000)
            waitFor("Se aplica en 23 h 58 min 59 s")

            compose.onNodeWithContentDescription("Cancelar cambio").performScrollTo().performClick()
            waitUntilGone("Borrar la regla \"Day\"")
        }
        assertEquals(listOf(id), rules().map { it.id })
    }

    @Test
    fun openingSettingsAppliesWhatIsAlreadyDue() {
        val id = storeRule()
        submit(DeleteRule(id))
        passTheWait()

        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitFor("0 activas")
            awaitUntil("the change to be applied") {
                shadowOf(Looper.getMainLooper()).idle()
                DiagnosticLog.current.readAll().contains("because pending changes were applied")
            }
        }
        assertEquals(emptyList<DomainRule>(), rules())
    }

    @Test
    fun theEditorOfARuleWithAPendingChangeWorksAndSavingItAsItIsCancelsTheWait() {
        val id = storeRule()
        submit(DeleteRule(id))
        val editor = Intent(app, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id)

        ActivityScenario.launch<RuleEditorActivity>(editor).use {
            waitFor("Esta regla tiene un cambio en espera. Guardarla como está lo cancela; otro cambio lo reemplaza.")
            compose.onNodeWithText("Guardar").performScrollTo().assertIsEnabled().performClick()
            awaitUntil("the pending change to be cancelled") {
                shadowOf(Looper.getMainLooper()).idle()
                pending().isEmpty()
            }
        }
        assertEquals(listOf(id), rules().map { it.id })
    }

    @Test
    fun savingAnEditThatChangesNoRestrictionJustSaysItWasApplied() {
        val editor = Intent(app, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, storeRule())

        ActivityScenario.launch<RuleEditorActivity>(editor).use {
            waitFor("Day")
            compose.onNodeWithText("Otro horario").performScrollTo().performClick()
            compose.onNodeWithText("Guardar").performScrollTo().performClick()
            awaitUntil("the result to be told") {
                shadowOf(Looper.getMainLooper()).idle()
                ShadowToast.getTextOfLatestToast() != null
            }
        }

        assertEquals("Aplicado", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun replacingAWaitingChangeAtOnceSaysThatTheWaitWasCancelled() {
        val id = storeRule()
        val rule = rules().single() as BlockDuringRule
        submit(DeleteRule(id))

        app.announceChanges(listOf(submit(SaveRule(rule.copy(name = "Job")))), app.clock.zone)
        assertEquals("Aplicado; se canceló el cambio en espera.", ShadowToast.getTextOfLatestToast())

        submit(DeleteRule(id))
        val wider = rule.copy(targets = rule.targets + Target.Domain("youtube.com"))
        app.announceChanges(listOf(submit(SaveRule(wider))), app.clock.zone)
        assertEquals(
            "Aplicado y se canceló el cambio en espera; podés deshacerlo durante 10 minutos",
            ShadowToast.getTextOfLatestToast(),
        )
    }

    @Test
    fun aNewRestrictionSaysItCanBeUndone() {
        val results = listOf(submit(SaveRule(allDay())))

        app.announceChanges(results, app.clock.zone)

        assertEquals("Aplicado; podés deshacerlo durante 10 minutos", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun savingALooseningEditSaysWhenItApplies() {
        val id = storeRule()
        val editor = Intent(app, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id)

        ActivityScenario.launch<RuleEditorActivity>(editor).use {
            waitFor("Day")
            compose.onNodeWithText("No molestar").performScrollTo().performClick()
            compose.onNodeWithText("Guardar").performScrollTo().performClick()
            awaitUntil("the result to be told") {
                shadowOf(Looper.getMainLooper()).idle()
                ShadowToast.getTextOfLatestToast() != null
            }
        }

        assertEquals("Queda pendiente: se aplica el 16/12 a las 10:00", ShadowToast.getTextOfLatestToast())
        assertEquals(true, rules().single() is BlockDuringRule)
    }
}
