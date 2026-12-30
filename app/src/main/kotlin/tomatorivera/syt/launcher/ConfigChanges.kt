package tomatorivera.syt.launcher

import androidx.room.withTransaction
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.ManualBlockRepository
import tomatorivera.syt.launcher.data.NotificationRepository
import tomatorivera.syt.launcher.data.OperationCodec
import tomatorivera.syt.launcher.data.PendingChangeEntity
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.data.UndoWindowEntity
import tomatorivera.syt.launcher.data.storedName
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.AddReasonPrompt
import tomatorivera.syt.launcher.rules.Applied
import tomatorivera.syt.launcher.rules.ChangeDecision
import tomatorivera.syt.launcher.rules.ChangeKind
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.ClearNotificationLevel
import tomatorivera.syt.launcher.rules.CreateManualBlock
import tomatorivera.syt.launcher.rules.DeleteManualBlock
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.ExtendManualBlock
import tomatorivera.syt.launcher.rules.Operation
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.RemoveReasonPrompt
import tomatorivera.syt.launcher.rules.RestoreRule
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.SaveRule
import tomatorivera.syt.launcher.rules.SetManualBlockEnd
import tomatorivera.syt.launcher.rules.SetMinReasonLength
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.UNDO_WINDOW
import tomatorivera.syt.launcher.rules.UndoDecision
import tomatorivera.syt.launcher.rules.UndoWindow
import tomatorivera.syt.launcher.rules.after
import tomatorivera.syt.launcher.rules.decide
import tomatorivera.syt.launcher.rules.decideUndo
import tomatorivera.syt.launcher.rules.pendingReplacedBy
import tomatorivera.syt.launcher.rules.revertOf
import tomatorivera.syt.launcher.rules.undoOperation
import tomatorivera.syt.launcher.rules.windowsClosedBy

/** What happened to a request. */
sealed interface ChangeResult {
    data object Applied : ChangeResult

    /** Like [Applied], in the place of a change that was waiting, which is no more. */
    data object AppliedCancellingWait : ChangeResult

    /** It tightens, and can be undone until [expiresAt]; [cancelledWait] when a change was waiting in its place. */
    data class Undoable(val expiresAt: Instant, val cancelledWait: Boolean = false) : ChangeResult

    /** It loosens, so it applies at [dueAt]. */
    data class Delayed(val dueAt: Instant) : ChangeResult

    /** It asked for what is in force, so the change that was waiting is no more. */
    data object Cancelled : ChangeResult

    /** The window to undo it has passed. */
    data object Expired : ChangeResult

    /** What it would undo has a pending change. */
    data object Locked : ChangeResult

    /** What it changes no longer exists. */
    data object Missing : ChangeResult
}

// A change that started goes on to set the alarm, whatever happens to who asked for it.
private val CHANGE_CONTEXT = Dispatchers.Default + NonCancellable

/**
 * The single point through which the user's changes to the configuration go: the screens never write it themselves.
 * The domain [decide]s; a change that loosens is stored as pending for [delay], in the place of any other of the same
 * thing, and the others are written at once.
 * Each step happens in one transaction, so a process that dies leaves either all of it or none. After a change,
 * [onChanged] sets the alarm again, even if the screen that asked is closed meanwhile.
 */
class ConfigChanges(
    private val database: SytDatabase,
    private val rules: RuleRepository,
    private val reasons: ReasonRepository,
    private val manualBlocks: ManualBlockRepository,
    private val notifications: NotificationRepository,
    /** The apps with a launcher icon, which the default notification level reaches; waits until they are read. */
    private val appsWithIcon: suspend () -> Set<Target.App>,
    private val clock: Clock,
    private val delay: Duration,
    private val onChanged: suspend (RescheduleReason) -> Unit,
) {
    private val log get() = DiagnosticLog.current
    private val changeDao get() = database.changeDao()

    // One change at a time: each is decided on what the previous one left.
    private val lock = Mutex()

    /** The changes waiting, the first to apply first. */
    val pending: Flow<List<PendingChange>> by lazy { changeDao.observePending().map { rows -> rows.mapNotNull(::toPendingChange) } }

    /** The tightening changes whose window hasn't been cleaned up; whether it is still open depends on the time. */
    val undoWindows: Flow<List<UndoWindow>> by lazy { changeDao.observeUndoWindows().map { rows -> rows.mapNotNull(::toUndoWindow) } }

    /** What a transaction did, to be logged once it is committed. */
    private data class Outcome(val result: ChangeResult, val message: String, val isRejection: Boolean = false)

    private fun tell(outcome: Outcome): ChangeResult {
        if (outcome.isRejection) log.warn(LogComponent.Rules, outcome.message) else log.info(LogComponent.Rules, outcome.message)
        return outcome.result
    }

    /** Applies [request] or leaves it pending, as the domain decides. */
    suspend fun submit(request: ChangeRequest): ChangeResult = withContext(CHANGE_CONTEXT) {
        applyDue()
        val result = lock.withLock { tell(database.withTransaction { decideAndWrite(request) }) }
        when (result) {
            ChangeResult.Applied, ChangeResult.AppliedCancellingWait, is ChangeResult.Undoable ->
                onChanged(appliedReason(request))
            is ChangeResult.Delayed, ChangeResult.Cancelled -> onChanged(RescheduleReason.PendingChangesUpdated)
            ChangeResult.Locked, ChangeResult.Missing, ChangeResult.Expired -> Unit
        }
        result
    }

    /**
     * Confirms the initial choice with [notifying] as the apps that go on notifying. It only hides, so it applies at
     * once, leaving nothing to wait for or undo. False if it was already made.
     */
    suspend fun confirmInitialNotificationChoice(notifying: Set<Target.App>): Boolean = withContext(CHANGE_CONTEXT) {
        applyDue()
        val confirmed = lock.withLock {
            database.withTransaction {
                val levels = notifications.currentLevels().withInitialChoice(notifying)
                if (levels != null) notifications.saveInitialChoice(levels)
                levels != null
            }
        }
        if (confirmed) {
            log.info(LogComponent.Rules, "Initial notification choice confirmed with ${notifying.size} apps that notify")
            onChanged(RescheduleReason.NotificationLevelsChanged)
        } else {
            log.warn(LogComponent.Rules, "Rejected the initial notification choice: it was already made")
        }
        confirmed
    }

    /** Takes back the change of an undo window, at once. */
    suspend fun undo(id: Long): ChangeResult = withContext(CHANGE_CONTEXT) {
        applyDue()
        var reverted: Operation? = null
        val result = lock.withLock {
            val outcome = database.withTransaction {
                val window = storedUndoWindows().firstOrNull { it.id == id }
                    ?: return@withTransaction Outcome(ChangeResult.Expired, "There is nothing left to undo", isRejection = true)
                val what = describe(window.request)
                val current = current()
                val refused = when (decideUndo(current, window, storedPending(), clock.instant())) {
                    UndoDecision.Apply -> null
                    UndoDecision.Expired -> ChangeResult.Expired
                    UndoDecision.Locked -> ChangeResult.Locked
                    UndoDecision.Missing -> ChangeResult.Missing
                }
                if (refused != null) {
                    Outcome(refused, "Could not undo $what: $refused", isRejection = true)
                } else {
                    val operation = undoOperation(current, window)
                    write(operation)
                    changeDao.deleteUndoWindow(id)
                    closeUndoWindows(operation, Applied.TakingBack)
                    reverted = operation
                    Outcome(ChangeResult.Applied, "Undone: $what")
                }
            }
            tell(outcome)
        }
        reverted?.let { onChanged(appliedReason(it)) }
        result
    }

    private fun appliedReason(operation: Operation): RescheduleReason =
        when (operation) {
            is SaveRule, is DeleteRule, is SetRuleActive, is RestoreRule -> RescheduleReason.RulesChanged
            is AddReasonPrompt, is RemoveReasonPrompt, is SetMinReasonLength -> RescheduleReason.ReasonPromptsChanged
            is CreateManualBlock, is ExtendManualBlock, is DeleteManualBlock, is SetManualBlockEnd ->
                RescheduleReason.ManualBlockChanged
            is SetNotificationLevel, is ClearNotificationLevel -> RescheduleReason.NotificationLevelsChanged
        }

    private suspend fun decideAndWrite(request: ChangeRequest): Outcome {
        val pending = storedPending()
        val replaced = pendingReplacedBy(request, pending)
        return when (val decision = decide(current(), request, pending, openUndoWindows())) {
            ChangeDecision.Missing ->
                Outcome(ChangeResult.Missing, "Rejected ${describe(request)}: it no longer exists", isRejection = true)
            is ChangeDecision.Keep -> Outcome(
                ChangeResult.Delayed(decision.waiting.dueAt),
                "Requested ${describe(request)}: it already waits as pending change ${decision.waiting.id}",
            )
            ChangeDecision.CancelPending -> {
                drop(replaced)
                Outcome(ChangeResult.Cancelled, "Requested ${describe(request)}: in force, pending change cancelled")
            }
            ChangeDecision.Delay -> {
                drop(replaced)
                val now = clock.instant()
                val dueAt = now + delay
                changeDao.insertPending(
                    PendingChangeEntity(0, OperationCodec.encode(request), now.toEpochMilli(), dueAt.toEpochMilli()),
                )
                val instead = replaced.joinToString("") { ", in the place of pending change ${it.id}" }
                Outcome(
                    ChangeResult.Delayed(dueAt),
                    "Requested ${describe(request)}: loosening, applies at ${local(dueAt)}$instead",
                )
            }
            is ChangeDecision.Apply -> {
                drop(replaced)
                val tightens = decision.kind == ChangeKind.Tightening
                val how = if (tightens) Applied.Tightening else Applied.Neutral
                apply(request, how, kindText(decision.kind), cancelledWait = replaced.isNotEmpty())
            }
            ChangeDecision.TakeBack -> {
                drop(replaced)
                apply(request, Applied.TakingBack, "taking a change back", cancelledWait = replaced.isNotEmpty())
            }
        }
    }

    private suspend fun drop(pending: List<PendingChange>) = pending.forEach { changeDao.deletePending(it.id) }

    /** Writes a change that doesn't wait and, when it tightens, keeps how to undo it. */
    private suspend fun apply(request: ChangeRequest, how: Applied, what: String, cancelledWait: Boolean): Outcome {
        val before = current()
        val createdId = write(request)
        // The id of what was just created isn't part of the request.
        val created = createdId?.let { " as $it" }.orEmpty()
        val message = "Requested ${describe(request)}: $what, applied$created"
        closeUndoWindows(request, how)
        if (how != Applied.Tightening) {
            val result = if (cancelledWait) ChangeResult.AppliedCancellingWait else ChangeResult.Applied
            return Outcome(result, message)
        }
        val revert = revertOf(request, before, createdId)
        val expiresAt = clock.instant() + UNDO_WINDOW
        changeDao.insertUndoWindow(
            UndoWindowEntity(0, OperationCodec.encode(request), OperationCodec.encode(revert), expiresAt.toEpochMilli()),
        )
        return Outcome(ChangeResult.Undoable(expiresAt, cancelledWait), message)
    }

    private suspend fun closeUndoWindows(operation: Operation, how: Applied) {
        windowsClosedBy(operation, current(), how, openUndoWindows(), storedPending())
            .forEach { changeDao.deleteUndoWindow(it.id) }
    }

    /** Drops a pending change: what it would have changed stays as it is. */
    suspend fun cancel(id: Long) = withContext(CHANGE_CONTEXT) {
        lock.withLock {
            database.withTransaction {
                val change = storedPending().firstOrNull { it.id == id } ?: return@withTransaction null
                changeDao.deletePending(id)
                change
            }?.let { log.info(LogComponent.Rules, "Cancelled pending change $id (${describe(it.request)})") }
        }
        onChanged(RescheduleReason.PendingChangesUpdated)
    }

    /**
     * Applies the pending changes that are due and returns whether there was any. Doing it again changes nothing. When
     * there was, [onChanged] sets the alarm again, whatever happens to who asked.
     */
    suspend fun applyDue(): Boolean = withContext(CHANGE_CONTEXT) {
        val applied = applyDueAt(clock.instant())
        if (applied) onChanged(RescheduleReason.PendingChangesApplied)
        applied
    }

    /** [applyDue] as part of setting the alarm, which is done by the caller, for what is due at [now]. */
    suspend fun applyDueAt(now: Instant): Boolean = lock.withLock {
        changeDao.deleteExpiredUndoWindows(now.toEpochMilli())
        val due = storedPending().filter { it.dueAt <= now }
        // One transaction each: the change is written and stops being pending together.
        due.forEach { change -> tell(database.withTransaction { applyPending(change) }) }
        due.isNotEmpty()
    }

    private suspend fun applyPending(change: PendingChange): Outcome {
        val what = "pending change ${change.id} (${describe(change.request)})"
        val outcome = if (current().after(change.request) == null) {
            Outcome(ChangeResult.Missing, "Discarded $what: it no longer exists", isRejection = true)
        } else {
            write(change.request)
            closeUndoWindows(change.request, Applied.AfterWaiting)
            Outcome(ChangeResult.Applied, "Applied $what")
        }
        changeDao.deletePending(change.id)
        return outcome
    }

    private suspend fun current(): Restrictions = Restrictions(
        rules = rules.getAll(),
        manualBlocks = manualBlocks.getAll(),
        reasonPrompts = reasons.currentPrompts(),
        minReasonLength = reasons.currentMinLength(),
        notificationLevels = notifications.currentLevels().copy(appsWithIcon = appsWithIcon()),
    )

    private suspend fun storedPending(): List<PendingChange> = changeDao.pending().mapNotNull(::toPendingChange)

    private suspend fun openUndoWindows(): List<UndoWindow> = storedUndoWindows().filter { it.isOpenAt(clock.instant()) }

    private suspend fun storedUndoWindows(): List<UndoWindow> = changeDao.undoWindows().mapNotNull(::toUndoWindow)

    /** Stores what [operation] does and returns the id of what it created, if it created something. */
    private suspend fun write(operation: Operation): Long? {
        when (operation) {
            is SaveRule -> return rules.store(operation.rule)
            is DeleteRule -> rules.remove(operation.ruleId)
            is SetRuleActive -> rules.storeActive(operation.ruleId, operation.isActive)
            is AddReasonPrompt -> reasons.mark(setOf(operation.target))
            is RemoveReasonPrompt -> reasons.unmark(operation.target)
            is SetMinReasonLength -> reasons.setMinLength(operation.length)
            is SetNotificationLevel -> notifications.setLevel(operation.app, operation.level)
            is ClearNotificationLevel -> notifications.clearLevel(operation.app)
            is CreateManualBlock -> return manualBlocks.store(operation.targets, operation.start, operation.end)
            is ExtendManualBlock -> manualBlocks.storeExtension(operation.blockId, operation.end)
            is RestoreRule -> rules.restore(operation.rule)
            is DeleteManualBlock -> manualBlocks.remove(operation.blockId)
            is SetManualBlockEnd -> manualBlocks.storeRestoredEnd(operation.blockId, operation.end)
        }
        return null
    }

    private fun toUndoWindow(row: UndoWindowEntity): UndoWindow? = readable("undo window ${row.id}") {
        UndoWindow(
            row.id,
            OperationCodec.decodeRequest(row.request),
            OperationCodec.decode(row.revert),
            Instant.ofEpochMilli(row.expiresAt),
        )
    }

    private fun toPendingChange(row: PendingChangeEntity): PendingChange? = readable("pending change ${row.id}") {
        PendingChange(
            row.id,
            OperationCodec.decodeRequest(row.operation),
            Instant.ofEpochMilli(row.requestedAt),
            Instant.ofEpochMilli(row.dueAt),
        )
    }

    /**
     * A row that can't be read is as if it weren't there, so the others go on working. That never loosens: its change
     * is not applied or undone.
     */
    private fun <T> readable(what: String, read: () -> T): T? =
        try {
            read()
        } catch (e: RuntimeException) {
            // Whatever the parsing of a damaged row throws.
            log.error(LogComponent.Database, "Ignored $what, which can't be read", e)
            null
        }

    private fun local(instant: Instant): LocalDateTime = LocalDateTime.ofInstant(instant, clock.zone)

    /** What a request is, for the log: without names, which the user writes freely. */
    private fun describe(request: ChangeRequest): String =
        when (request) {
            is SaveRule -> with(request.rule) {
                val which = if (id == Rule.NEW_ID) "a new rule" else "rule $id"
                "saving $which ($type, ${targets.size} targets, ${slots.size} slots)"
            }
            is DeleteRule -> "deleting rule ${request.ruleId}"
            is SetRuleActive -> "${if (request.isActive) "activating" else "deactivating"} rule ${request.ruleId}"
            // Without the target, like the rest of the log about reason prompts.
            is AddReasonPrompt -> "adding a reason prompt"
            is RemoveReasonPrompt -> "removing a reason prompt"
            is SetMinReasonLength -> "setting the minimum reason length to ${request.length}"
            // The app and the level are what the log of notifications may say (RF-64).
            is SetNotificationLevel ->
                "setting the notification level of ${request.app.packageName} to ${request.level.storedName}"
            is CreateManualBlock -> "a manual block until ${request.end} (${request.targets.size} targets)"
            is ExtendManualBlock -> "extending manual block ${request.blockId} until ${request.end}"
        }

    private fun kindText(kind: ChangeKind): String = kind.name.lowercase()
}
