package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

private val instagram = Target.App("com.instagram.android")
private val now = Instant.parse("2026-12-15T10:00:00Z")

private fun slot(from: Int, to: Int) = ScheduledSlot.everyDay(TimeSlot(LocalTime.of(from, 0), LocalTime.of(to, 0)))

private val work = BlockDuringRule(1, "Work", true, setOf(instagram), listOf(slot(9, 17)))

private fun pending(request: ChangeRequest, id: Long = 1) = PendingChange(id, request, now, now + Duration.ofHours(24))

class ChangesTest {
    private val current = Restrictions(listOf(work))

    @Test
    fun aLooseningRequestIsDelayedAndTheOthersApply() {
        assertEquals(ChangeDecision.Delay, decide(current, DeleteRule(1), emptyList()))
        assertEquals(ChangeDecision.Delay, decide(current, SetRuleActive(1, false), emptyList()))
        assertEquals(ChangeDecision.Apply(ChangeKind.Neutral), decide(current, SaveRule(work.copy(name = "Job")), emptyList()))
        assertEquals(
            ChangeDecision.Apply(ChangeKind.Tightening),
            decide(current, SaveRule(work.copy(id = Rule.NEW_ID, slots = listOf(slot(18, 20)))), emptyList()),
        )
    }

    @Test
    fun whatHasAPendingChangeTakesAnotherRequestInItsPlace() {
        val delete = pending(DeleteRule(1))
        val waiting = listOf(delete)

        assertEquals(ChangeDecision.Delay, decide(current, SetRuleActive(1, false), waiting))
        assertEquals(ChangeDecision.CancelPending, decide(current, SaveRule(work), waiting))
        assertEquals(ChangeDecision.Keep(delete), decide(current, DeleteRule(1), waiting))
        assertEquals(waiting, pendingReplacedBy(SetRuleActive(1, false), waiting))
        assertEquals(emptyList<PendingChange>(), pendingReplacedBy(SetRuleActive(2, false), waiting))
    }

    @Test
    fun whatNoLongerExistsCannotBeChanged() {
        assertEquals(ChangeDecision.Missing, decide(current, DeleteRule(7), emptyList()))
        assertEquals(ChangeDecision.Missing, decide(current, SetRuleActive(7, true), emptyList()))
        assertEquals(ChangeDecision.Missing, decide(current, SaveRule(work.copy(id = 7)), emptyList()))
        assertNull(current.after(DeleteRule(7)))
    }

    @Test
    fun aRuleThatIsOnlyHarmlessUntilAPendingChangeAppliesIsDelayed() {
        // Instagram is blocked all day, and that rule is waiting to become "only from 00:00 to 01:00".
        val allDay = BlockDuringRule(1, "All day", true, setOf(instagram), listOf(slot(0, 23), slot(23, 0)))
        val restrictions = Restrictions(listOf(allDay))
        val waiting = listOf(pending(SaveRule(AllowOnlyRule(1, "Night", true, setOf(instagram), listOf(slot(0, 1))))))
        // Today it changes nothing, but once the pending one applies it would add eight free hours, with no wait.
        val more = SaveRule(AllowOnlyRule(Rule.NEW_ID, "Morning", true, setOf(instagram), listOf(slot(10, 18))))

        assertEquals(ChangeDecision.Apply(ChangeKind.Neutral), decide(restrictions, more, emptyList()))
        assertEquals(ChangeDecision.Delay, decide(restrictions, more, waiting))
    }

    @Test
    fun aPendingChangeOfOtherTargetsDoesNotDelayARequest() {
        val other = work.copy(id = 2, targets = setOf(Target.App("com.twitter.android")))
        val restrictions = Restrictions(listOf(work, other))

        val decision = decide(restrictions, SaveRule(work.copy(id = Rule.NEW_ID)), listOf(pending(DeleteRule(2))))

        assertEquals(ChangeDecision.Apply(ChangeKind.Neutral), decision)
    }

    @Test
    fun reasonPromptsAndTheMinimumFollowTheSameRules() {
        val marked = Restrictions(emptyList(), reasonPrompts = listOf(ReasonPrompt(instagram)), minReasonLength = 100)
        val tightening = ChangeDecision.Apply(ChangeKind.Tightening)

        assertEquals(ChangeDecision.Delay, decide(marked, RemoveReasonPrompt(instagram), emptyList()))
        assertEquals(ChangeDecision.Delay, decide(marked, SetMinReasonLength(99), emptyList()))
        assertEquals(tightening, decide(marked, SetMinReasonLength(101), emptyList()))
        assertEquals(tightening, decide(marked, AddReasonPrompt(Target.Domain("youtube.com")), emptyList()))
        assertEquals(ChangeDecision.Apply(ChangeKind.Neutral), decide(marked, AddReasonPrompt(instagram), emptyList()))
        assertEquals(ChangeDecision.Missing, decide(marked, RemoveReasonPrompt(Target.App("a.b")), emptyList()))
        assertEquals(ChangeDecision.Missing, decide(marked, SetMinReasonLength(5), emptyList()))
        assertEquals(tightening, decide(marked, SetMinReasonLength(200), listOf(pending(SetMinReasonLength(50)))))
    }

    @Test
    fun aDomainPromptThatOnlyAPendingRemovalWouldMakeNecessaryCannotBeDroppedAtOnce() {
        val marked = Restrictions(
            emptyList(),
            reasonPrompts = listOf(ReasonPrompt(Target.Domain("youtube.com")), ReasonPrompt(Target.Domain("m.youtube.com"))),
        )
        val waiting = listOf(pending(RemoveReasonPrompt(Target.Domain("youtube.com"))))

        assertEquals(ChangeDecision.Delay, decide(marked, RemoveReasonPrompt(Target.Domain("m.youtube.com")), waiting))
    }

    private fun window(request: ChangeRequest, before: Restrictions, createdId: Long? = null) =
        UndoWindow(1, request, revertOf(request, before, createdId), now + UNDO_WINDOW)

    private fun undo(current: Restrictions, window: UndoWindow): Restrictions? {
        assertEquals(UndoDecision.Apply, decideUndo(current, window, emptyList(), now))
        return current.after(window.revert)
    }

    @Test
    fun aChangeCanBeUndoneInsideItsWindowAndNotAfter() {
        val request = SaveRule(work.copy(slots = listOf(slot(8, 18))))
        val changed = current.after(request)!!
        val window = window(request, current)

        assertEquals(current, undo(changed, window))
        assertEquals(UndoDecision.Apply, decideUndo(changed, window, emptyList(), now + Duration.ofSeconds(599)))
        assertEquals(UndoDecision.Expired, decideUndo(changed, window, emptyList(), now + Duration.ofMinutes(10)))
        assertEquals(UndoDecision.Locked, decideUndo(changed, window, listOf(pending(DeleteRule(1))), now))
        // A deleted rule comes back; a manual block that is gone does not.
        assertEquals(RestoreRule(work), undoOperation(Restrictions(emptyList()), window))
        val extended = UndoWindow(2, ExtendManualBlock(4, LocalDateTime.of(2026, 12, 15, 12, 0)), SetManualBlockEnd(4, LocalDateTime.of(2026, 12, 15, 11, 0)), now + UNDO_WINDOW)
        assertEquals(UndoDecision.Missing, decideUndo(Restrictions(emptyList()), extended, emptyList(), now))
    }

    @Test
    fun theUndoOfTheSecondOfTwoTighteningChangesRevertsOnlyThatOne() {
        val once = current.after(SaveRule(work.copy(slots = listOf(slot(8, 17)))))!!
        val request = SaveRule(work.copy(slots = listOf(slot(8, 18))))

        assertEquals(once, undo(once.after(request)!!, window(request, once)))
    }

    @Test
    fun aCreationADeletionAndAReasonSettingAreUndone() {
        val created = SaveRule(work.copy(id = Rule.NEW_ID))
        assertEquals(DeleteRule(2), revertOf(created, current, 2))

        val allow = AllowOnlyRule(2, "Lunch", true, setOf(instagram), listOf(slot(13, 14)))
        val two = Restrictions(listOf(allow, allow.copy(id = 3, slots = listOf(slot(20, 21)))))
        assertEquals(ChangeDecision.Apply(ChangeKind.Tightening), decide(two, DeleteRule(3), emptyList()))
        assertEquals(two, undo(two.after(DeleteRule(3))!!, window(DeleteRule(3), two)))

        assertEquals(SetMinReasonLength(50), revertOf(SetMinReasonLength(80), current, null))
        assertEquals(RemoveReasonPrompt(instagram), revertOf(AddReasonPrompt(instagram), current, null))
    }

    @Test
    fun aManualBlockIsCancelledAndAnExtensionGivesBackTheOldEnd() {
        val start = LocalDateTime.of(2026, 12, 15, 10, 0)
        val create = CreateManualBlock(setOf(instagram), start, start.plusHours(1))
        assertEquals(ChangeDecision.Apply(ChangeKind.Tightening), decide(current, create, emptyList()))
        val blocked = current.copy(manualBlocks = listOf(ManualBlock(4, setOf(instagram), start, start.plusHours(1))))
        assertEquals(current, undo(blocked, window(create, current, 4)))

        val extend = ExtendManualBlock(4, start.plusHours(2))
        assertEquals(blocked, undo(blocked.after(extend)!!, window(extend, blocked)))
    }

    @Test
    fun aManualBlockCannotBeShortenedByARequest() {
        val start = LocalDateTime.of(2026, 12, 15, 10, 0)
        val blocked = current.copy(manualBlocks = listOf(ManualBlock(4, setOf(instagram), start, start.plusHours(2))))

        assertEquals(ChangeDecision.Missing, decide(blocked, ExtendManualBlock(4, start.plusHours(1)), emptyList()))
    }

    @Test
    fun aRuleThatUndoingAnotherChangeWouldTurnIntoFreeTimeIsDelayed() {
        // Block everything, add free hours "that change nothing", then undo the block: they must not be free.
        val block = SaveRule(BlockDuringRule(Rule.NEW_ID, "All day", true, setOf(instagram), listOf(slot(0, 23), slot(23, 0))))
        val free = Restrictions(listOf(AllowOnlyRule(1, "Lunch", true, setOf(instagram), listOf(slot(13, 14)))))
        val blocked = Restrictions(free.rules + BlockDuringRule(2, "All day", true, setOf(instagram), listOf(slot(0, 23), slot(23, 0))))
        val undoable = listOf(UndoWindow(1, block, revertOf(block, free, 2), now + UNDO_WINDOW))
        val more = SaveRule(AllowOnlyRule(Rule.NEW_ID, "Night", true, setOf(instagram), listOf(slot(20, 22))))

        assertEquals(ChangeDecision.Apply(ChangeKind.Neutral), decide(blocked, more, emptyList()))
        assertEquals(ChangeDecision.Delay, decide(blocked, more, emptyList(), undoable))
    }

    @Test
    fun undoingGivesBackExactlyWhatThereWasEvenAfterANeutralEdit() {
        val lunch = AllowOnlyRule(2, "Lunch", true, setOf(instagram), listOf(slot(13, 14)))
        val dinner = AllowOnlyRule(3, "Dinner", true, setOf(instagram), listOf(slot(20, 21)))
        val inactive = work.copy(isActive = false)
        val start = LocalDateTime.of(2026, 12, 15, 10, 0)
        val block = ManualBlock(4, setOf(instagram), start, start.plusHours(1))
        val cases = listOf<Pair<Restrictions, ChangeRequest>>(
            current to SaveRule(work.copy(id = Rule.NEW_ID, slots = listOf(slot(18, 20)))),
            current to SaveRule(work.copy(slots = listOf(slot(8, 18)))),
            Restrictions(listOf(inactive)) to SetRuleActive(1, true),
            Restrictions(listOf(lunch, dinner)) to SetRuleActive(3, false),
            Restrictions(listOf(lunch, dinner)) to DeleteRule(3),
            current to AddReasonPrompt(instagram),
            current to SetMinReasonLength(current.minReasonLength + 1),
            current to CreateManualBlock(setOf(instagram), start, start.plusHours(1)),
            current.copy(manualBlocks = listOf(block)) to ExtendManualBlock(4, start.plusHours(2)),
            current to SetNotificationLevel(instagram, NotificationLevel.Ignored),
        )

        cases.forEach { (before, request) ->
            assertEquals(ChangeDecision.Apply(ChangeKind.Tightening), decide(before, request, emptyList()), "$request")
            var changed = before.after(request)!!
            val createdId = (changed.rules.map { it.id } + changed.manualBlocks.map { it.id })
                .minOrNull()!!.takeIf { it < 0 }
            val window = window(request, before, createdId)

            neutralEdits(changed, request.entity ?: window.revert.entity!!).forEach { edit ->
                assertEquals(ChangeDecision.Apply(ChangeKind.Neutral), decide(changed, edit, emptyList(), listOf(window)), "$edit")
                changed = changed.after(edit)!!
            }

            assertEquals(before, undo(changed, window), "$request")
        }
    }

    /** Edits of [entity] that change no restriction, which leave its undo open. A manual block has none. */
    private fun neutralEdits(restrictions: Restrictions, entity: ChangedEntity): List<ChangeRequest> =
        when (entity) {
            is ChangedEntity.OfRule -> when (val rule = restrictions.rule(entity.ruleId)) {
                null -> emptyList()
                is AllowOnlyRule -> listOfNotNull(
                    SaveRule(rule.copy(name = "Renamed")),
                    // While it is inactive its slots count for nothing.
                    SaveRule(rule.copy(name = "Renamed", slots = listOf(slot(0, 23)))).takeIf { !rule.isActive },
                )
                is BlockDuringRule -> listOf(SaveRule(rule.copy(name = "Renamed")))
                is DoNotDisturbRule -> listOf(SaveRule(rule.copy(name = "Renamed")))
            }
            is ChangedEntity.OfReasonPrompt -> listOf(AddReasonPrompt(entity.target))
            ChangedEntity.MinReasonLength -> listOf(SetMinReasonLength(restrictions.minReasonLength))
            is ChangedEntity.OfManualBlock -> emptyList()
            is ChangedEntity.OfNotificationLevel ->
                listOf(SetNotificationLevel(entity.app, restrictions.notificationLevelOf(entity.app)))
        }

    @Test
    fun whatWaitedAndARemovalThatRestrictsTheSameCloseTheWindowsOfWhatTheyChange() {
        val windows = listOf(window(SaveRule(work.copy(slots = listOf(slot(8, 18)))), current))
        fun closed(operation: Operation, applied: Applied) = windowsClosedBy(operation, current, applied, windows, emptyList())

        assertEquals(windows, closed(SetRuleActive(1, false), Applied.AfterWaiting))
        assertEquals(windows, closed(DeleteRule(1), Applied.Neutral))
        assertEquals(emptyList<UndoWindow>(), closed(SaveRule(work.copy(name = "Job")), Applied.Tightening))
        assertEquals(emptyList<UndoWindow>(), closed(SaveRule(work.copy(name = "Job")), Applied.Neutral))
        assertEquals(emptyList<UndoWindow>(), closed(DeleteRule(2), Applied.AfterWaiting))
    }

    @Test
    fun whatHasAChangeWaitingIsLocked() {
        val waiting = listOf(pending(DeleteRule(1)), pending(SaveRule(work.copy(id = Rule.NEW_ID)), id = 2))

        assertEquals(setOf(ChangedEntity.OfRule(1)), lockedEntities(waiting))
        assertEquals(true, isLocked(ChangedEntity.OfRule(1), waiting))
        assertEquals(false, isLocked(ChangedEntity.OfRule(2), waiting))
        assertEquals(false, isLocked(null, waiting))
    }

    @Test
    fun theNextWakeUpIsTheNextEdgeOrPendingChange() {
        val zone = ZoneId.of("UTC")
        val soon = pending(DeleteRule(1)).copy(dueAt = now + Duration.ofMinutes(1))
        val late = pending(DeleteRule(1)).copy(dueAt = now + Duration.ofDays(2))

        assertEquals(Instant.parse("2026-12-15T17:00:00Z"), nextWakeUp(current, emptyList(), now, zone))
        assertEquals(now + Duration.ofMinutes(1), nextWakeUp(current, listOf(late, soon), now, zone))
        assertEquals(Instant.parse("2026-12-15T17:00:00Z"), nextWakeUp(current, listOf(late), now, zone))
        assertEquals(late.dueAt, nextWakeUp(Restrictions(emptyList()), listOf(late), now, zone))
        assertNull(nextWakeUp(Restrictions(emptyList()), listOf(soon), now + Duration.ofMinutes(1), zone))
    }
}
