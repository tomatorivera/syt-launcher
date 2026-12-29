package tomatorivera.syt.launcher

import androidx.room.withTransaction
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.OperationCodec
import tomatorivera.syt.launcher.data.PendingChangeEntity
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.AddReasonPrompt
import tomatorivera.syt.launcher.rules.RemoveReasonPrompt
import tomatorivera.syt.launcher.rules.SetMinReasonLength
import tomatorivera.syt.launcher.rules.ChangeDecision
import tomatorivera.syt.launcher.rules.ChangeKind
import tomatorivera.syt.launcher.rules.ChangeRequest
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.SaveRule
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.rules.after
import tomatorivera.syt.launcher.rules.decide

/** What happened to a request. */
sealed interface ChangeResult {
    data object Applied : ChangeResult

    /** It loosens, so it applies at [dueAt]. */
    data class Delayed(val dueAt: Instant) : ChangeResult

    /** What it changes has a pending change. */
    data object Locked : ChangeResult

    /** What it changes no longer exists. */
    data object Missing : ChangeResult
}

/**
 * The single point through which the user's changes to the configuration go: the screens never write it themselves.
 * The domain [decide]s; a change that loosens is stored as pending for [delay] and the others are written at once.
 * Each step happens in one transaction, so a process that dies leaves either all of it or none. After a change,
 * [onChanged] sets the alarm again.
 */
class ConfigChanges(
    private val database: SytDatabase,
    private val rules: RuleRepository,
    private val reasons: ReasonRepository,
    private val clock: Clock,
    private val delay: Duration,
    private val onChanged: suspend (RescheduleReason) -> Unit,
) {
    private val log get() = DiagnosticLog.current
    private val changeDao get() = database.changeDao()

    // One change at a time: each is decided on what the previous one left.
    private val lock = Mutex()

    /** The changes waiting, the first to apply first. */
    val pending: Flow<List<PendingChange>> by lazy { changeDao.observePending().map { rows -> rows.map(::toPendingChange) } }

    /** Applies [request] or leaves it pending, as the domain decides. */
    suspend fun submit(request: ChangeRequest): ChangeResult = withContext(Dispatchers.Default) {
        val result = lock.withLock {
            applyDueLocked()
            database.withTransaction { decideAndWrite(request) }
        }
        when (result) {
            ChangeResult.Applied -> onChanged(appliedReason(request))
            is ChangeResult.Delayed -> onChanged(RescheduleReason.PendingChangesUpdated)
            ChangeResult.Locked, ChangeResult.Missing -> Unit
        }
        result
    }

    private fun appliedReason(request: ChangeRequest): RescheduleReason =
        when (request) {
            is SaveRule, is DeleteRule, is SetRuleActive -> RescheduleReason.RulesChanged
            is AddReasonPrompt, is RemoveReasonPrompt, is SetMinReasonLength -> RescheduleReason.ReasonPromptsChanged
        }

    private suspend fun decideAndWrite(request: ChangeRequest): ChangeResult =
        when (val decision = decide(current(), request, storedPending())) {
            ChangeDecision.Locked -> ChangeResult.Locked.also {
                log.warn(LogComponent.Rules, "Rejected ${describe(request)}: it has a pending change")
            }
            ChangeDecision.Missing -> ChangeResult.Missing.also {
                log.warn(LogComponent.Rules, "Rejected ${describe(request)}: it no longer exists")
            }
            ChangeDecision.Delay -> {
                val now = clock.instant()
                val dueAt = now + delay
                changeDao.insertPending(
                    PendingChangeEntity(0, OperationCodec.encode(request), now.toEpochMilli(), dueAt.toEpochMilli()),
                )
                log.info(LogComponent.Rules, "Requested ${describe(request)}: loosening, applies at ${local(dueAt)}")
                ChangeResult.Delayed(dueAt)
            }
            is ChangeDecision.Apply -> {
                write(request)
                log.info(LogComponent.Rules, "Requested ${describe(request)}: ${kindText(decision.kind)}, applied")
                ChangeResult.Applied
            }
        }

    /** Drops a pending change: what it would have changed stays as it is. */
    suspend fun cancel(id: Long) = withContext(Dispatchers.Default) {
        lock.withLock {
            database.withTransaction {
                val row = changeDao.pending().firstOrNull { it.id == id } ?: return@withTransaction
                changeDao.deletePending(id)
                log.info(LogComponent.Rules, "Cancelled pending change $id (${describe(toPendingChange(row).request)})")
            }
        }
        onChanged(RescheduleReason.PendingChangesUpdated)
    }

    /**
     * Applies the pending changes that are due and returns whether there was any. Doing it again changes nothing. It
     * doesn't call [onChanged]: it is part of setting the alarm.
     */
    suspend fun applyDue(): Boolean = withContext(Dispatchers.Default) { lock.withLock { applyDueLocked() } }

    private suspend fun applyDueLocked(): Boolean {
        val now = clock.instant()
        val due = storedPending().filter { it.dueAt <= now }
        // One transaction each: the change is written and stops being pending together.
        due.forEach { change -> database.withTransaction { apply(change) } }
        return due.isNotEmpty()
    }

    private suspend fun apply(change: PendingChange) {
        if (current().after(change.request) == null) {
            log.warn(LogComponent.Rules, "Discarded pending change ${change.id} (${describe(change.request)}): it no longer exists")
        } else {
            write(change.request)
            log.info(LogComponent.Rules, "Applied pending change ${change.id} (${describe(change.request)})")
        }
        changeDao.deletePending(change.id)
    }

    private suspend fun current(): Restrictions = Restrictions(
        rules = rules.getAll(),
        reasonPrompts = reasons.currentPrompts(),
        minReasonLength = reasons.currentMinLength(),
    )

    private suspend fun storedPending(): List<PendingChange> = changeDao.pending().map(::toPendingChange)

    private suspend fun write(request: ChangeRequest) {
        when (request) {
            is SaveRule -> rules.store(request.rule)
            is DeleteRule -> rules.remove(request.ruleId)
            is SetRuleActive -> rules.storeActive(request.ruleId, request.isActive)
            is AddReasonPrompt -> reasons.mark(setOf(request.target))
            is RemoveReasonPrompt -> reasons.unmark(request.target)
            is SetMinReasonLength -> reasons.setMinLength(request.length)
        }
    }

    private fun toPendingChange(row: PendingChangeEntity) = PendingChange(
        row.id,
        OperationCodec.decodeRequest(row.operation),
        Instant.ofEpochMilli(row.requestedAt),
        Instant.ofEpochMilli(row.dueAt),
    )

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
        }

    private fun kindText(kind: ChangeKind): String = kind.name.lowercase()
}
