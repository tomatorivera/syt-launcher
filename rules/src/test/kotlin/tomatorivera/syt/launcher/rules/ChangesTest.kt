package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.Instant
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
    fun whatHasAPendingChangeRejectsAnyOtherRequest() {
        val waiting = listOf(pending(DeleteRule(1)))

        assertEquals(ChangeDecision.Locked, decide(current, SetRuleActive(1, false), waiting))
        assertEquals(ChangeDecision.Locked, decide(current, SaveRule(work.copy(name = "Job")), waiting))
        assertEquals(ChangeDecision.Locked, decide(current, DeleteRule(1), waiting))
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
        assertEquals(
            ChangeDecision.Locked,
            decide(marked, SetMinReasonLength(200), listOf(pending(SetMinReasonLength(50)))),
        )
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
