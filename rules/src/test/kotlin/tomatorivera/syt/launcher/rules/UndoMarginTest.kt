package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tomatorivera.syt.launcher.rules.NotificationLevel.Filtered
import tomatorivera.syt.launcher.rules.NotificationLevel.Ignored
import tomatorivera.syt.launcher.rules.NotificationLevel.Normal

private val instagram = Target.App("com.instagram.android")
private val twitter = Target.App("com.twitter.android")
private val start = Instant.parse("2026-12-15T10:00:00Z")
private val WAIT: Duration = Duration.ofHours(24)

private fun slot(from: Int, to: Int) = ScheduledSlot.everyDay(TimeSlot(LocalTime.of(from, 0), LocalTime.of(to, 0)))

private fun blockDuring(id: Long, from: Int, to: Int, targets: Set<Target> = setOf(instagram)) =
    BlockDuringRule(id, "Block", true, targets, listOf(slot(from, to)))

private fun allowOnly(id: Long, from: Int, to: Int, targets: Set<Target> = setOf(instagram)) =
    AllowOnlyRule(id, "Allow", true, targets, listOf(slot(from, to)))

/** The configuration as it is kept, doing with each decision of the domain exactly what it says. */
private class Store(var current: Restrictions = Restrictions(emptyList())) {
    var now: Instant = start
        private set
    var pending = emptyList<PendingChange>()
        private set
    var windows = emptyList<UndoWindow>()
        private set
    private var lastId = 100L

    val open get() = windows.filter { it.isOpenAt(now) }

    fun request(request: ChangeRequest): ChangeDecision {
        val decision = decide(current, request, pending, open)
        when (decision) {
            ChangeDecision.Missing, is ChangeDecision.Keep -> Unit
            ChangeDecision.CancelPending -> pending = pending - pendingReplacedBy(request, pending).toSet()
            ChangeDecision.Delay -> {
                pending = pending - pendingReplacedBy(request, pending).toSet()
                pending = pending + PendingChange(++lastId, request, now, now + WAIT)
            }
            is ChangeDecision.Apply -> apply(
                request,
                if (decision.kind == ChangeKind.Tightening) Applied.Tightening else Applied.Neutral,
            )
            ChangeDecision.TakeBack -> apply(request, Applied.TakingBack)
        }
        return decision
    }

    private fun apply(request: ChangeRequest, how: Applied) {
        val before = current
        var createdId: Long? = null
        current = when {
            request is SaveRule && request.rule.id == Rule.NEW_ID -> {
                val id = ++lastId
                createdId = id
                checkNotNull(before.after(RestoreRule(request.rule.withId(id))))
            }
            request is CreateManualBlock -> checkNotNull(before.after(request))
                .also { createdId = it.manualBlocks.last().id }
            else -> checkNotNull(before.after(request))
        }
        pending = pending - pendingReplacedBy(request, pending).toSet()
        windows = windows - windowsClosedBy(request, current, how, windows, pending).toSet()
        if (how == Applied.Tightening) {
            windows = windows + UndoWindow(++lastId, request, revertOf(request, before, createdId), now + UNDO_WINDOW)
        }
    }

    fun undoDecision(window: UndoWindow): UndoDecision = decideUndo(current, window, pending, now)

    fun undo(window: UndoWindow): UndoDecision {
        val decision = undoDecision(window)
        if (decision == UndoDecision.Apply) {
            val operation = undoOperation(current, window)
            current = checkNotNull(current.after(operation))
            windows = windows - window
            windows = windows - windowsClosedBy(operation, current, Applied.TakingBack, windows, pending).toSet()
        }
        return decision
    }

    /** The undo offered for [entity]: one, the one that goes furthest back. */
    fun offered(entity: ChangedEntity): UndoWindow? = undoableEntries(open).singleOrNull { it.revert.entity == entity }

    fun minutesLater(minutes: Long) {
        now += Duration.ofMinutes(minutes)
        val due = pending.filter { it.dueAt <= now }
        due.forEach { change ->
            current.after(change.request)?.let {
                current = it
                windows = windows - windowsClosedBy(change.request, it, Applied.AfterWaiting, windows, pending).toSet()
            }
        }
        pending = pending - due.toSet()
        windows = windows.filter { it.isOpenAt(now) }
    }
}

private val TIGHTENS = ChangeDecision.Apply(ChangeKind.Tightening)

class UndoMarginTest {
    private fun level(value: NotificationLevel, app: Target.App = instagram) = SetNotificationLevel(app, value)

    private fun Store.level() = current.notificationLevelOf(instagram)

    @Test
    fun withinTheMarginWhatIsNotLooserThanBeforeTheChangeAppliesAtOnce() {
        val store = Store()
        assertEquals(TIGHTENS, store.request(level(Ignored)))

        assertEquals(ChangeDecision.TakeBack, store.request(level(Filtered)))
        assertEquals(Filtered, store.level())
        assertEquals(ChangeDecision.TakeBack, store.request(level(Normal)))
        assertEquals(Normal, store.level())
        assertEquals(emptyList<UndoWindow>(), store.open)
    }

    @Test
    fun looserThanBeforeTheChangeWaitsEvenInsideTheMargin() {
        val store = Store()
        store.request(level(Filtered))
        store.minutesLater(20)
        store.request(level(Ignored))

        assertEquals(ChangeDecision.Delay, store.request(level(Normal)))
        assertEquals(Ignored, store.level())
        assertEquals(ChangeDecision.TakeBack, store.request(level(Filtered)))
    }

    @Test
    fun aSecondTighteningDoesNotLoseTheFirstMargin() {
        val store = Store()
        store.request(level(Filtered))
        store.request(level(Ignored))
        assertEquals(2, store.open.size)

        assertEquals(ChangeDecision.TakeBack, store.request(level(Normal)))
        assertEquals(emptyList<UndoWindow>(), store.open)
    }

    @Test
    fun eachMarginEndsAtItsOwnTimeAndNothingLengthensIt() {
        val store = Store()
        store.request(level(Filtered))
        store.minutesLater(9)
        store.request(level(Ignored))
        store.minutesLater(2)

        assertEquals(ChangeDecision.Delay, store.request(level(Normal)))
        assertEquals(ChangeDecision.TakeBack, store.request(level(Filtered)))
        // Taking back opens no margin of its own.
        assertEquals(emptyList<UndoWindow>(), store.open)
        assertEquals(ChangeDecision.Delay, store.request(level(Normal)))
    }

    @Test
    fun takingBackPartOfTheWayDoesNotLengthenTheFirstMargin() {
        val store = Store()
        store.request(level(Filtered))
        store.minutesLater(5)
        store.request(level(Ignored))
        store.minutesLater(4)
        store.request(level(Filtered))
        store.minutesLater(1)

        assertEquals(ChangeDecision.Delay, store.request(level(Normal)))
    }

    @Test
    fun afterTheMarginLooseningWaits() {
        val store = Store()
        store.request(level(Ignored))
        store.minutesLater(10)

        assertEquals(ChangeDecision.Delay, store.request(level(Normal)))
    }

    @Test
    fun choosingTheValueInForceCancelsTheWait() {
        val store = Store()
        store.request(level(Ignored))
        store.minutesLater(10)
        store.request(level(Normal))

        assertEquals(ChangeDecision.CancelPending, store.request(level(Ignored)))
        assertEquals(emptyList<PendingChange>(), store.pending)
    }

    @Test
    fun choosingTheAwaitedValueAgainKeepsItsTime() {
        val store = Store()
        store.request(level(Ignored))
        store.minutesLater(10)
        store.request(level(Normal))
        val waiting = store.pending.single()
        store.minutesLater(60)

        assertEquals(ChangeDecision.Keep(waiting), store.request(level(Normal)))
        assertEquals(listOf(waiting), store.pending)
    }

    @Test
    fun choosingAnotherValueReplacesTheWaitWithItsOwnFullOne() {
        val store = Store()
        store.request(level(Ignored))
        store.minutesLater(10)
        store.request(level(Normal))
        store.minutesLater(60)

        assertEquals(ChangeDecision.Delay, store.request(level(Filtered)))
        val waiting = store.pending.single()
        assertEquals(level(Filtered), waiting.request)
        assertEquals(store.now + WAIT, waiting.dueAt)
    }

    @Test
    fun theValueInForceOfARuleAndASettingAlsoCancel() {
        val rule = blockDuring(1, 9, 17)
        val store = Store(Restrictions(listOf(rule), minReasonLength = 100))
        store.request(DeleteRule(1))
        store.request(SetMinReasonLength(50))

        assertEquals(ChangeDecision.CancelPending, store.request(SaveRule(rule)))
        assertEquals(ChangeDecision.CancelPending, store.request(SetMinReasonLength(100)))
        assertEquals(emptyList<PendingChange>(), store.pending)
    }

    @Test
    fun aRuleGoesBackToAnyStateBeforeAnOpenMargin() {
        val store = Store(Restrictions(listOf(blockDuring(1, 9, 10))))
        store.request(SaveRule(blockDuring(1, 9, 12)))
        store.request(SaveRule(blockDuring(1, 9, 14)))

        assertEquals(ChangeDecision.Delay, store.request(SaveRule(blockDuring(1, 11, 14))))
        assertEquals(ChangeDecision.TakeBack, store.request(SaveRule(blockDuring(1, 9, 11))))
        assertEquals(ChangeDecision.TakeBack, store.request(SaveRule(blockDuring(1, 9, 10))))
        assertEquals(ChangeDecision.Delay, store.request(DeleteRule(1)))
    }

    @Test
    fun theSwitchOfARuleTurnsBackInsideTheMargin() {
        val inactive = blockDuring(1, 9, 17).copy(isActive = false)
        val store = Store(Restrictions(listOf(inactive)))
        store.request(SetRuleActive(1, true))

        assertEquals(ChangeDecision.TakeBack, store.request(SetRuleActive(1, false)))
    }

    @Test
    fun aCreatedRuleCanBeDeletedInsideItsMarginHoweverItWasEditedSince() {
        val store = Store()
        store.request(SaveRule(blockDuring(Rule.NEW_ID, 9, 10)))
        val id = store.current.rules.single().id
        store.request(SaveRule(blockDuring(id, 9, 12)))

        assertEquals(ChangeDecision.TakeBack, store.request(DeleteRule(id)))
        assertEquals(emptyList<UndoWindow>(), store.open)
    }

    @Test
    fun theOnlyUndoOfferedGoesBackToTheOldestStateStillOpen() {
        val store = Store(Restrictions(listOf(blockDuring(1, 9, 10))))
        store.request(SaveRule(blockDuring(1, 9, 12)))
        store.minutesLater(5)
        store.request(SaveRule(blockDuring(1, 9, 14)))

        val oldest = checkNotNull(store.offered(ChangedEntity.OfRule(1)))
        store.undo(oldest)

        assertEquals(listOf<Rule>(blockDuring(1, 9, 10)), store.current.rules)
        assertEquals(emptyList<UndoWindow>(), store.open)
    }

    @Test
    fun onceTheOldestMarginEndsTheNextOneIsOffered() {
        val store = Store(Restrictions(listOf(blockDuring(1, 9, 10))))
        store.request(SaveRule(blockDuring(1, 9, 12)))
        store.minutesLater(5)
        store.request(SaveRule(blockDuring(1, 9, 14)))
        store.minutesLater(5)

        store.undo(checkNotNull(store.offered(ChangedEntity.OfRule(1))))

        assertEquals(listOf<Rule>(blockDuring(1, 9, 12)), store.current.rules)
    }

    @Test
    fun aDeletionThatTightenedStillLetsAnOlderStateComeBack() {
        val store = Store(Restrictions(listOf(allowOnly(1, 20, 22), allowOnly(2, 13, 14))))
        store.request(SaveRule(allowOnly(1, 20, 21)))
        assertEquals(TIGHTENS, store.request(DeleteRule(1)))

        store.undo(checkNotNull(store.offered(ChangedEntity.OfRule(1))))

        assertEquals(allowOnly(1, 20, 22), store.current.rule(1))
        assertEquals(emptyList<UndoWindow>(), store.open)
    }

    @Test
    fun undoingACreationDoesNotLeaveAWayToBringTheRuleBack() {
        val store = Store(Restrictions(listOf(allowOnly(1, 13, 14))))
        store.request(SaveRule(blockDuring(Rule.NEW_ID, 13, 14)))
        val id = store.current.rules.last().id
        store.request(SaveRule(blockDuring(id, 9, 14)))

        store.undo(checkNotNull(store.offered(ChangedEntity.OfRule(id))))

        assertEquals(1, store.current.rules.size)
        assertEquals(emptyList<UndoWindow>(), store.open)
    }

    @Test
    fun freeTimeThatWasNotThereBeforeTheChangeIsNotTakingItBack() {
        val store = Store(Restrictions(listOf(allowOnly(1, 13, 14))))
        store.request(SaveRule(blockDuring(Rule.NEW_ID, 13, 14)))
        val id = store.current.rules.last().id

        // Before the rule was created, 20 to 22 was blocked.
        assertEquals(ChangeDecision.Delay, store.request(SaveRule(allowOnly(id, 20, 22))))
    }

    @Test
    fun theReasonPromptAndTheMinimumFollowTheMargin() {
        val store = Store(Restrictions(emptyList(), minReasonLength = 50))
        store.request(AddReasonPrompt(instagram))
        store.request(SetMinReasonLength(80))
        store.request(SetMinReasonLength(120))

        assertEquals(ChangeDecision.TakeBack, store.request(RemoveReasonPrompt(instagram)))
        assertEquals(ChangeDecision.Delay, store.request(SetMinReasonLength(49)))
        assertEquals(ChangeDecision.TakeBack, store.request(SetMinReasonLength(60)))
        assertEquals(ChangeDecision.TakeBack, store.request(SetMinReasonLength(50)))
    }

    @Test
    fun aRuleDeletedInsideItsMarginIsBroughtBackByTheUndoStillOffered() {
        val store = Store(Restrictions(listOf(allowOnly(1, 10, 12), allowOnly(2, 14, 16))))
        store.request(SaveRule(allowOnly(1, 10, 12, setOf(instagram, twitter))))

        assertEquals(ChangeDecision.TakeBack, store.request(DeleteRule(1)))
        val window = checkNotNull(store.offered(ChangedEntity.OfRule(1)))

        assertEquals(UndoDecision.Apply, store.undo(window))
        assertEquals(allowOnly(1, 10, 12), store.current.rule(1))
    }

    @Test
    fun otherDecisionsCountTheDeletedRuleThatAnUndoCanBringBack() {
        val block = blockDuring(3, 10, 11)
        val store = Store(Restrictions(listOf(allowOnly(1, 10, 12), allowOnly(2, 14, 16), block)))
        store.request(SaveRule(allowOnly(1, 10, 12, setOf(instagram, twitter))))
        store.request(DeleteRule(1))

        // It changes nothing now, but would free 10 to 11 once the first rule is back.
        assertEquals(ChangeDecision.Delay, store.request(DeleteRule(3)))
    }

    @Test
    fun aRuleDeletedAfterAWaitIsNotBroughtBack() {
        val store = Store(Restrictions(listOf(blockDuring(1, 9, 10))))
        store.request(SaveRule(blockDuring(1, 9, 12)))
        val window = store.open.single()

        val closed = windowsClosedBy(DeleteRule(1), Restrictions(emptyList()), Applied.AfterWaiting, listOf(window), emptyList())

        assertEquals(listOf(window), closed)
    }

    @Test
    fun manualBlocksUndoTheLatestChangeFirstAndThenTheOneBefore() {
        val from = LocalDateTime.of(2026, 12, 15, 10, 0)
        val store = Store(Restrictions(emptyList(), listOf(ManualBlock(4, setOf(instagram), from, from.plusHours(1)))))
        store.request(ExtendManualBlock(4, from.plusHours(2)))
        store.request(ExtendManualBlock(4, from.plusHours(3)))

        store.undo(checkNotNull(store.offered(ChangedEntity.OfManualBlock(4))))
        assertEquals(from.plusHours(2), store.current.manualBlocks.single().end)

        store.undo(checkNotNull(store.offered(ChangedEntity.OfManualBlock(4))))
        assertEquals(from.plusHours(1), store.current.manualBlocks.single().end)
        assertEquals(emptyList<UndoWindow>(), store.open)
    }

    @Test
    fun aCreatedAndThenExtendedBlockUndoesTheExtensionAndThenTheCreation() {
        val from = LocalDateTime.of(2026, 12, 15, 10, 0)
        val store = Store()
        store.request(CreateManualBlock(setOf(instagram), from, from.plusHours(1)))
        val id = store.current.manualBlocks.single().id
        store.minutesLater(5)
        store.request(ExtendManualBlock(id, from.plusHours(2)))

        store.undo(checkNotNull(store.offered(ChangedEntity.OfManualBlock(id))))
        assertEquals(from.plusHours(1), store.current.manualBlocks.single().end)

        store.undo(checkNotNull(store.offered(ChangedEntity.OfManualBlock(id))))
        assertEquals(emptyList<ManualBlock>(), store.current.manualBlocks)
    }

    /**
     * Random sequences of requests, undos, waits and cancellations. Whatever leaves something looser at once must leave it
     * no looser than it was right before a change that tightened it, made less than a margin ago, with nothing of it
     * applied after waiting since. That record is kept here, apart from the windows of the domain.
     */
    @Test
    fun nothingIsEverLooserThanBeforeAnOpenMarginWithoutHavingWaited() {
        repeat(SEQUENCES) { seed -> Walk(Random(seed), seed).run() }
    }
}

private const val SEQUENCES = 3_000
private const val STEPS = 14

/** What [entity] is in some restrictions, to be put back into others. */
private fun Restrictions.with(entity: ChangedEntity, from: Restrictions): Restrictions = when (entity) {
    is ChangedEntity.OfRule ->
        copy(rules = rules.filter { it.id != entity.ruleId } + listOfNotNull(from.rule(entity.ruleId)))
    is ChangedEntity.OfReasonPrompt -> copy(
        reasonPrompts = reasonPrompts.filter { it.target != entity.target } +
            from.reasonPrompts.filter { it.target == entity.target },
    )
    ChangedEntity.MinReasonLength -> copy(minReasonLength = from.minReasonLength)
    is ChangedEntity.OfNotificationLevel ->
        copy(notificationLevels = notificationLevels.with(entity.app, from.notificationLevelOf(entity.app)))
    is ChangedEntity.OfManualBlock -> error("Not walked")
}

private class Walk(private val random: Random, private val seed: Int) {
    private val store = Store(Restrictions(listOf(blockDuring(1, 9, 12), allowOnly(2, 13, 14)), minReasonLength = 50))

    private data class Before(val entity: ChangedEntity, val restrictions: Restrictions, val at: Instant)

    private var tightened = emptyList<Before>()
    private val history = mutableListOf<String>()

    private fun request(): ChangeRequest {
        val ids = store.current.rules.map { it.id } + 1L + 2L
        val id = ids.random(random)
        val from = listOf(9, 13).random(random)
        val to = from + listOf(1, 3).random(random)
        return when (random.nextInt(8)) {
            0 -> SaveRule(if (random.nextBoolean()) blockDuring(id, from, to) else allowOnly(id, from, to))
            1 -> SaveRule(if (random.nextBoolean()) blockDuring(Rule.NEW_ID, from, to) else allowOnly(Rule.NEW_ID, from, to))
            2 -> DeleteRule(id)
            3 -> SetRuleActive(id, random.nextBoolean())
            4 -> AddReasonPrompt(listOf(instagram, twitter).random(random))
            5 -> RemoveReasonPrompt(listOf(instagram, twitter).random(random))
            6 -> SetMinReasonLength(listOf(40, 50, 60, 70).random(random))
            else -> SetNotificationLevel(instagram, NotificationLevel.entries.random(random))
        }
    }

    fun run() {
        repeat(STEPS) {
            val previous = store.current
            val pendingBefore = store.pending
            when (random.nextInt(10)) {
                0, 1 -> {
                    val window = store.open.randomOrNull(random) ?: return@repeat
                    history += "undo ${window.request}"
                    if (store.undo(window) == UndoDecision.Apply) check(previous, window.revert.entity)
                }
                2 -> {
                    val minutes = listOf(1L, 6L, 11L, 24L * 60).random(random)
                    history += "wait $minutes"
                    val due = store.pending.filter { it.dueAt <= store.now + Duration.ofMinutes(minutes) }
                    store.minutesLater(minutes)
                    // What was applied after waiting ends the margins of what it changed.
                    due.forEach { change -> tightened = tightened.filter { it.entity != change.request.entity } }
                    assertTrue(store.pending.none { it in due }) { describe() }
                }
                else -> {
                    val request = request()
                    history += "$request"
                    val decision = store.request(request)
                    history += "  -> $decision"
                    if (decision is ChangeDecision.Apply || decision == ChangeDecision.TakeBack) {
                        val entity = request.entity
                            ?: ChangedEntity.OfRule(store.current.rules.map { it.id }.single { previous.rule(it) == null })
                        check(previous, entity, openedMargin = decision == TIGHTENS)
                    } else {
                        assertEquals(previous, store.current) { describe() }
                    }
                }
            }
            store.open.forEach { window ->
                assertTrue(store.undoDecision(window) != UndoDecision.Missing) {
                    "offers an undo that can't be done: ${window.request} ${describe()}"
                }
            }
            assertTrue(store.pending.mapNotNull { it.request.entity }.let { it.size == it.toSet().size }) {
                "two changes waiting for one thing: $pendingBefore ${describe()}"
            }
        }
    }

    private fun check(previous: Restrictions, entity: ChangedEntity?, openedMargin: Boolean = false) {
        val changed = requireNotNull(entity)
        val current = store.current
        if (classify(previous, current) != ChangeKind.Loosening) {
            if (openedMargin) tightened = tightened + Before(changed, previous, store.now)
            return
        }
        val covered = tightened.any {
            it.entity == changed && store.now < it.at + UNDO_WINDOW &&
                classify(previous.with(changed, it.restrictions), current) != ChangeKind.Loosening
        }
        assertTrue(covered) { "looser than before any open margin: ${describe()}" }
    }

    private fun describe() = "seed $seed\n${history.joinToString("\n")}"
}
