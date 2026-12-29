package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import kotlin.random.Random
import kotlin.system.measureTimeMillis
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private val now = Instant.parse("2026-12-15T10:00:00Z")

private val instagram = Target.App("com.instagram.android")

private fun app(index: Int) = Target.App("com.example.app$index")

private fun pending(request: ChangeRequest, id: Long) = PendingChange(id, request, now, now.plusSeconds(86_400))

private fun undoable(revert: Operation, id: Long) =
    UndoWindow(id, DeleteRule(id), revert, now + UNDO_WINDOW)

/** What [decide] says about the changes that may still happen without waiting for a request. */
class ReachabilityTest {
    @Test
    fun manyMarkedAppsDoNotDelayARuleThatBlocksThem() {
        val apps = (1..11).map(::app)
        val marked = Restrictions(emptyList(), reasonPrompts = apps.map(::ReasonPrompt))
        val windows = apps.mapIndexed { index, app -> undoable(RemoveReasonPrompt(app), index + 1L) }
        val block = SaveRule(BlockDuringRule(Rule.NEW_ID, "Block", true, apps.toSet(), listOf(everyDay(9, 17))))

        assertEquals(ChangeDecision.Apply(ChangeKind.Tightening), decide(marked, block, emptyList(), windows))
    }

    @Test
    fun manyRulesOfTheSameAppDoNotDelayARuleThatOnlyBlocksMore() {
        val rules = (1L..30L).map { BlockDuringRule(it, "Block $it", true, setOf(instagram), listOf(everyDay(9, 10))) }
        val windows = rules.map { undoable(DeleteRule(it.id), it.id) }
        val block = SaveRule(BlockDuringRule(Rule.NEW_ID, "More", true, setOf(instagram), listOf(everyDay(12, 13))))

        assertEquals(ChangeDecision.Apply(ChangeKind.Tightening), decide(Restrictions(rules), block, emptyList(), windows))
    }

    @Test
    fun deciding40RulesOf30TargetsWithAsManyChangesWaitingTakesUnderASecond() {
        val random = Random(1)
        val targets = (1..30).map(::app)
        fun slot(): ScheduledSlot {
            val start = random.nextInt(0, 22 * 60)
            val end = start + random.nextInt(1, 100)
            return ScheduledSlot(
                TimeSlot(LocalTime.of(start / 60, start % 60), LocalTime.of(end / 60, end % 60)),
                DayOfWeek.entries.toSet(),
            )
        }
        // Each rule with its own targets, so that no two targets are alike.
        fun someTargets() = targets.filter { random.nextInt(3) != 0 }.toSet()
        val rules = (1L..40L).map {
            if (it % 2 == 0L) {
                BlockDuringRule(it, "Rule $it", true, someTargets(), listOf(slot(), slot()))
            } else {
                AllowOnlyRule(it, "Rule $it", true, someTargets(), listOf(slot(), slot()))
            }
        }
        // Every rule has something that may still happen to it: half are waiting to go and half can be undone.
        val waiting = rules.take(20).map { pending(DeleteRule(it.id), it.id) }
        val windows = rules.drop(20).map { undoable(DeleteRule(it.id), it.id) }
        val request = SaveRule(BlockDuringRule(Rule.NEW_ID, "New", true, targets.toSet(), listOf(slot())))
        lateinit var decision: ChangeDecision

        val elapsed = measureTimeMillis { decision = decide(Restrictions(rules), request, waiting, windows) }

        assertEquals(ChangeDecision.Apply(ChangeKind.Tightening), decision)
        assertTrue(elapsed < 1_000, "took $elapsed ms")
    }

    /** Against trying every combination of the changes, which is what the answer means. */
    @Test
    fun aRequestIsDelayedExactlyWhenSomeCombinationOfTheChangesWouldLoosenWithIt() {
        val random = Random(33)
        var delayed = 0
        repeat(1_500) { case ->
            val current = randomRestrictions(random)
            val request = randomRequest(random, current)
            if (current.after(request) == null) return@repeat
            val others = (1..random.nextInt(0, 6)).map { randomRequest(random, current) }
            val waiting = others.filterIndexed { index, _ -> index % 2 == 0 }
                .filter { it.entity == null || it.entity != request.entity }
                .distinctBy { it.entity ?: it }
                .mapIndexed { index, other -> pending(other, index + 1L) }
            val windows = others.filterIndexed { index, _ -> index % 2 == 1 }
                .filter { current.after(it) != null && it.entity != null }
                .distinctBy { it.entity }
                .mapIndexed { index, other -> UndoWindow(index + 1L, other, revertOf(other, current, null), now + UNDO_WINDOW) }
            val alternatives = waiting.map { it.request } +
                windows.map { it.revert }.filter { request.entity == null || it.entity != request.entity }

            val loosens = (0 until (1 shl alternatives.size)).any { chosen ->
                val base = alternatives.filterIndexed { index, _ -> chosen and (1 shl index) != 0 }
                    .fold(current) { restrictions, alternative -> restrictions.after(alternative) ?: restrictions }
                base.after(request)?.let { classify(base, it) } == ChangeKind.Loosening
            }

            val decision = decide(current, request, waiting, windows)
            assertEquals(loosens, decision == ChangeDecision.Delay, "case $case: $current $request $alternatives")
            if (loosens) delayed++
        }
        // Both answers have to come up for the comparison to mean anything.
        assertTrue(delayed in 200..1_300, "delayed $delayed")
    }

    private fun everyDay(from: Int, to: Int) = ScheduledSlot.everyDay(TimeSlot(LocalTime.of(from, 0), LocalTime.of(to, 0)))

    private val pool = listOf(instagram, Target.Domain("youtube.com"), Target.Domain("m.youtube.com"))

    private fun randomTargets(random: Random) = pool.filter { random.nextBoolean() }.toSet().ifEmpty { setOf(pool.random(random)) }

    private fun randomRule(random: Random, id: Long): Rule {
        val slots = listOf(
            random.nextInt(0, 6).let { everyDay(it * 4, (it * 4 + 4 * random.nextInt(1, 4)) % 24) },
        ).filter { it.slot.start != it.slot.end }.ifEmpty { listOf(everyDay(9, 17)) }
        val active = random.nextInt(4) != 0
        val targets = randomTargets(random)
        return when (random.nextInt(5)) {
            0, 1 -> BlockDuringRule(id, "Rule $id", active, targets, slots)
            2, 3 -> AllowOnlyRule(id, "Rule $id", active, targets, slots)
            else -> DoNotDisturbRule(id, "Rule $id", active, targets)
        }
    }

    private fun randomRestrictions(random: Random) = Restrictions(
        rules = (1L..random.nextLong(1, 5)).map { randomRule(random, it) },
        reasonPrompts = pool.filter { random.nextBoolean() }.map(::ReasonPrompt),
        minReasonLength = random.nextInt(50, 53),
    )

    private fun randomRequest(random: Random, current: Restrictions): ChangeRequest {
        val id = current.rules.random(random).id
        return when (random.nextInt(8)) {
            0 -> SaveRule(randomRule(random, Rule.NEW_ID))
            1, 2 -> SaveRule(randomRule(random, id))
            3 -> DeleteRule(id)
            4 -> SetRuleActive(id, random.nextBoolean())
            5 -> AddReasonPrompt(pool.random(random))
            6 -> RemoveReasonPrompt(pool.random(random))
            else -> SetMinReasonLength(random.nextInt(50, 53))
        }
    }
}
