package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** An edit of the configuration of the control, applied to one [entity]. */
sealed interface Operation

/** An [Operation] the user can ask for. */
sealed interface ChangeRequest : Operation

/** Creates [rule] (when its id is [Rule.NEW_ID]) or replaces the stored one with the same id. */
data class SaveRule(val rule: Rule) : ChangeRequest

data class DeleteRule(val ruleId: Long) : ChangeRequest

data class SetRuleActive(val ruleId: Long, val isActive: Boolean) : ChangeRequest

/** Marks [target] with a reason prompt. */
data class AddReasonPrompt(val target: Target) : ChangeRequest

data class RemoveReasonPrompt(val target: Target) : ChangeRequest

data class SetMinReasonLength(val length: Int) : ChangeRequest

data class SetNotificationLevel(val app: Target.App, val level: NotificationLevel) : ChangeRequest

/** A manual block of [targets] from [start] to [end]. */
data class CreateManualBlock(val targets: Set<Target>, val start: LocalDateTime, val end: LocalDateTime) : ChangeRequest

/** Makes a manual block last until [end], which must be later than it does now. */
data class ExtendManualBlock(val blockId: Long, val end: LocalDateTime) : ChangeRequest

// Operations that only an undo makes: some of them loosen, so the user can't ask for them.

/** Brings back a deleted [rule], with its id. */
data class RestoreRule(val rule: Rule) : Operation

/** Leaves [app] without a level of its own, as it was: at whatever the default is then. */
data class ClearNotificationLevel(val app: Target.App) : Operation

data class DeleteManualBlock(val blockId: Long) : Operation

data class SetManualBlockEnd(val blockId: Long, val end: LocalDateTime) : Operation

/** What an operation changes. Only one change at a time can be waiting for it. */
sealed interface ChangedEntity {
    data class OfRule(val ruleId: Long) : ChangedEntity
    data class OfReasonPrompt(val target: Target) : ChangedEntity
    data object MinReasonLength : ChangedEntity
    data class OfManualBlock(val blockId: Long) : ChangedEntity
    data class OfNotificationLevel(val app: Target.App) : ChangedEntity
}

/** Null for the creation of something that does not exist yet. */
val Operation.entity: ChangedEntity?
    get() = when (this) {
        is SaveRule -> rule.id.takeIf { it != Rule.NEW_ID }?.let(ChangedEntity::OfRule)
        is DeleteRule -> ChangedEntity.OfRule(ruleId)
        is SetRuleActive -> ChangedEntity.OfRule(ruleId)
        is AddReasonPrompt -> ChangedEntity.OfReasonPrompt(target)
        is RemoveReasonPrompt -> ChangedEntity.OfReasonPrompt(target)
        is SetMinReasonLength -> ChangedEntity.MinReasonLength
        is SetNotificationLevel -> ChangedEntity.OfNotificationLevel(app)
        is ClearNotificationLevel -> ChangedEntity.OfNotificationLevel(app)
        is CreateManualBlock -> null
        is ExtendManualBlock -> ChangedEntity.OfManualBlock(blockId)
        is RestoreRule -> ChangedEntity.OfRule(rule.id)
        is DeleteManualBlock -> ChangedEntity.OfManualBlock(blockId)
        is SetManualBlockEnd -> ChangedEntity.OfManualBlock(blockId)
    }

/** The restrictions with [operation] applied, or null when what it changes no longer exists or the value is not valid. */
fun Restrictions.after(operation: Operation): Restrictions? =
    when (operation) {
        is SaveRule -> withSaved(operation.rule)
        is DeleteRule -> rule(operation.ruleId)?.let { old -> copy(rules = rules - old) }
        is SetRuleActive -> rule(operation.ruleId)?.let { withSaved(it.withActive(operation.isActive)) }
        is AddReasonPrompt -> {
            val prompt = ReasonPrompt(operation.target)
            if (prompt in reasonPrompts) this else copy(reasonPrompts = reasonPrompts + prompt)
        }
        is RemoveReasonPrompt -> ReasonPrompt(operation.target).takeIf { it in reasonPrompts }
            ?.let { copy(reasonPrompts = reasonPrompts - it) }
        is SetMinReasonLength -> operation.length.takeIf(::isValidMinReasonLength)?.let { copy(minReasonLength = it) }
        is SetNotificationLevel -> copy(notificationLevels = notificationLevels.with(operation.app, operation.level))
        is ClearNotificationLevel -> copy(notificationLevels = notificationLevels.without(operation.app))
        is CreateManualBlock -> {
            // A stand-in id that no stored block has.
            val id = minOf(0, manualBlocks.minOfOrNull { it.id } ?: 0) - 1
            copy(manualBlocks = manualBlocks + ManualBlock(id, operation.targets, operation.start, operation.end))
        }
        is ExtendManualBlock -> manualBlock(operation.blockId)?.takeIf { operation.end > it.end }
            ?.let { withBlock(it.extendedTo(operation.end)) }
        is RestoreRule ->
            if (rule(operation.rule.id) == null) copy(rules = rules + operation.rule) else withSaved(operation.rule)
        is DeleteManualBlock -> manualBlock(operation.blockId)?.let { copy(manualBlocks = manualBlocks - it) }
        is SetManualBlockEnd -> manualBlock(operation.blockId)?.let { withBlock(it.extendedTo(operation.end)) }
    }

fun Restrictions.rule(id: Long): Rule? = rules.firstOrNull { it.id == id }

private fun Restrictions.manualBlock(id: Long): ManualBlock? = manualBlocks.firstOrNull { it.id == id }

private fun Restrictions.withBlock(changed: ManualBlock): Restrictions =
    copy(manualBlocks = manualBlocks.map { if (it.id == changed.id) changed else it })

private fun Restrictions.withSaved(saved: Rule): Restrictions? =
    when {
        // A rule that isn't stored yet gets a stand-in id that no stored one has.
        saved.id == Rule.NEW_ID -> copy(rules = rules + saved.withId(minOf(0, rules.minOfOrNull { it.id } ?: 0) - 1))
        rule(saved.id) == null -> null
        else -> copy(rules = rules.map { if (it.id == saved.id) saved else it })
    }

internal fun Rule.withId(newId: Long): Rule =
    when (this) {
        is AllowOnlyRule -> copy(id = newId)
        is BlockDuringRule -> copy(id = newId)
        is DoNotDisturbRule -> copy(id = newId)
    }

private fun Rule.withActive(active: Boolean): Rule =
    when (this) {
        is AllowOnlyRule -> copy(isActive = active)
        is BlockDuringRule -> copy(isActive = active)
        is DoNotDisturbRule -> copy(isActive = active)
    }

/** A change that loosens and waits until [dueAt] to be applied. */
data class PendingChange(val id: Long, val request: ChangeRequest, val requestedAt: Instant, val dueAt: Instant)

/** What has a change waiting: its undos wait until that is applied or cancelled. */
fun lockedEntities(pending: List<PendingChange>): Set<ChangedEntity> = pending.mapNotNullTo(mutableSetOf()) { it.request.entity }

/** Whether [entity] is one of the [lockedEntities]. What doesn't exist yet (null) never is. */
fun isLocked(entity: ChangedEntity?, pending: List<PendingChange>): Boolean = entity != null && entity in lockedEntities(pending)

/** The changes waiting that [request] takes the place of: those of what it changes. */
fun pendingReplacedBy(request: ChangeRequest, pending: List<PendingChange>): List<PendingChange> =
    request.entity?.let { entity -> pending.filter { it.request.entity == entity } }.orEmpty()

/** How an operation came to be applied, which says what it does to the windows of what it changes. */
enum class Applied {
    /** A pending change, after its wait: it loosened. */
    AfterWaiting,

    /** A request that tightened; it gets a window of its own. */
    Tightening,

    /** A request that restricts the same. */
    Neutral,

    /** An undo, or a request that an open window allowed. */
    TakingBack,
}

/**
 * The [windows] that stop making sense once [operation] is applied, leaving the restrictions as [after]. After taking
 * something back, or a removal, a window is kept only while the state it brings back is looser than the one in force in
 * something and stricter in nothing.
 *
 * - What waited and loosens ends the windows of what it changes.
 * - Another tightening or an edit that restricts the same keeps them: each one runs until its own time.
 * - A removal that restricts the same leaves nothing to take a change back from. One that tightens keeps the windows that
 *   can still bring something back.
 * - Taking something back ends the windows that it used up, and those of states that are stricter than the new one in
 *   something.
 */
fun windowsClosedBy(
    operation: Operation,
    after: Restrictions,
    applied: Applied,
    windows: List<UndoWindow>,
    pending: List<PendingChange>,
): List<UndoWindow> {
    // Creating something closes nothing: there was nothing to take back.
    val entity = operation.entity ?: return emptyList()
    val own = windows.filter { it.revert.entity == entity }
    val removes = operation is DeleteRule || operation is RemoveReasonPrompt
    return when {
        applied == Applied.AfterWaiting || removes && applied == Applied.Neutral -> own
        applied == Applied.TakingBack || removes -> {
            val alternatives = alternativesFor(entity, pending, windows)
            own.filterNot { window ->
                val before = after.reverted(window.revert)
                !loosens(entity, from = before, to = after, alternatives) &&
                    loosens(entity, from = after, to = before, alternatives)
            }
        }
        else -> emptyList()
    }
}

/**
 * One window for each thing that can be undone. Of those open at once it is the first that was opened, which goes
 * furthest back. A manual block offers the last one instead: its changes are undone one by one, so that taking back an
 * extension doesn't remove the whole block.
 */
fun undoableEntries(open: List<UndoWindow>): List<UndoWindow> =
    open.groupBy { it.revert.entity }.map { (entity, same) ->
        if (entity is ChangedEntity.OfManualBlock) same.maxBy { it.id } else same.minBy { it.id }
    }

/**
 * What undoing this can do, whatever happens before: the undo of a rule's edit brings the rule back when it was deleted
 * since, which only a change that didn't wait leaves possible.
 */
private fun Operation.evenIfDeleted(): Operation = if (this is SaveRule) RestoreRule(rule) else this

/** The restrictions as they were for what [revert] brings back, also when that was deleted since. */
private fun Restrictions.reverted(revert: Operation): Restrictions = after(revert.evenIfDeleted()) ?: this

/** What can happen to anything but [entity] without waiting for a request. */
private fun alternativesFor(entity: ChangedEntity?, pending: List<PendingChange>, windows: List<UndoWindow>): List<Operation> =
    (pending.map { it.request } + windows.map { it.revert.evenIfDeleted() }).filter { entity == null || it.entity != entity }

/** How long after a tightening change it can be undone without waiting. */
val UNDO_WINDOW: Duration = Duration.ofMinutes(10)

/**
 * A tightening change that can still be undone: [revert] brings what [request] changed back to how it was right before
 * it. Further changes of the same thing don't replace it or lengthen it, so several can be open at once; its id grows with
 * each one.
 */
data class UndoWindow(val id: Long, val request: ChangeRequest, val revert: Operation, val expiresAt: Instant) {
    fun isOpenAt(now: Instant): Boolean = now < expiresAt
}

/**
 * How to undo [request], applied on [before]; [createdId] is the id of what it created, when it created something.
 * It brings the whole entity back as it was, whatever was edited since.
 */
fun revertOf(request: ChangeRequest, before: Restrictions, createdId: Long?): Operation {
    fun previousRule(id: Long) = requireNotNull(before.rule(id)) { "Rule $id was not there before the change" }
    return when (request) {
        is SaveRule ->
            if (request.rule.id == Rule.NEW_ID) DeleteRule(requireNotNull(createdId)) else SaveRule(previousRule(request.rule.id))
        is DeleteRule -> RestoreRule(previousRule(request.ruleId))
        // The whole rule: an edit that changes nothing while it is off must not come back with it.
        is SetRuleActive -> SaveRule(previousRule(request.ruleId))
        is AddReasonPrompt -> RemoveReasonPrompt(request.target)
        is RemoveReasonPrompt -> AddReasonPrompt(request.target)
        is SetMinReasonLength -> SetMinReasonLength(before.minReasonLength)
        is SetNotificationLevel -> revertOfLevel(request.app, before.notificationLevels)
        is CreateManualBlock -> DeleteManualBlock(requireNotNull(createdId))
        is ExtendManualBlock -> SetManualBlockEnd(
            request.blockId,
            requireNotNull(before.manualBlock(request.blockId)) { "The extended block was not there before" }.end,
        )
    }
}

/**
 * After the initial choice, the default an app with an icon was at is put back as its own level, so it stays even if the
 * app loses the icon. With no level to put back, the app goes back to whatever it gets without one.
 */
private fun revertOfLevel(app: Target.App, before: NotificationLevels): Operation {
    val byDefault = before.default.takeIf { before.isInitialChoiceMade && app in before.appsWithIcon }
    val previous = before.chosen[app] ?: byDefault
    return if (previous == null) ClearNotificationLevel(app) else SetNotificationLevel(app, previous)
}

/** Whether an undo can be done. */
enum class UndoDecision {
    Apply,

    /** The window has passed. */
    Expired,

    /** What it would change has a pending change, which must be cancelled first. */
    Locked,

    /** What it would change no longer exists. */
    Missing,
}

/**
 * The operation that undoing [window] applies. It is its revert, except for a rule that was edited and then deleted:
 * going back to before the edit brings the rule back.
 */
fun undoOperation(current: Restrictions, window: UndoWindow): Operation {
    val revert = window.revert
    return if (revert is SaveRule && current.rule(revert.rule.id) == null) revert.evenIfDeleted() else revert
}

fun decideUndo(current: Restrictions, window: UndoWindow, pending: List<PendingChange>, now: Instant): UndoDecision =
    when {
        !window.isOpenAt(now) -> UndoDecision.Expired
        isLocked(window.revert.entity, pending) -> UndoDecision.Locked
        current.after(undoOperation(current, window)) == null -> UndoDecision.Missing
        else -> UndoDecision.Apply
    }

/** What to do with a request. */
sealed interface ChangeDecision {
    /** What it changes no longer exists. */
    data object Missing : ChangeDecision

    /** It asks for what is in force while a change of it waits: that change is cancelled. */
    data object CancelPending : ChangeDecision

    /** It is what already waits, which keeps its time. */
    data class Keep(val waiting: PendingChange) : ChangeDecision

    /** It loosens: it waits, in the place of any other change of the same thing. */
    data object Delay : ChangeDecision

    /** It applies at once; [kind] is never [ChangeKind.Loosening]. */
    data class Apply(val kind: ChangeKind) : ChangeDecision

    /** It loosens what is in force, but an open window allows it: it applies at once and gets no window of its own. */
    data object TakeBack : ChangeDecision
}

/**
 * Decides what to do with [request] on [current], knowing what is still [pending] and what can still be undone
 * ([undoable], only open windows). Creating or extending a manual block always tightens. A change waiting for the same
 * thing doesn't stand in the way: the request takes its place ([pendingReplacedBy]).
 *
 * What would loosen still applies at once if it leaves that thing no looser than it was right before a change whose window
 * is open.
 */
fun decide(
    current: Restrictions,
    request: ChangeRequest,
    pending: List<PendingChange>,
    undoable: List<UndoWindow> = emptyList(),
): ChangeDecision {
    val after = current.after(request) ?: return ChangeDecision.Missing
    val entity = request.entity
    val replaced = pendingReplacedBy(request, pending)
    if (replaced.isNotEmpty()) {
        replaced.firstOrNull { it.request == request }?.let { return ChangeDecision.Keep(it) }
        if (isSame(entity, current, after)) return ChangeDecision.CancelPending
    }
    if (request is CreateManualBlock || request is ExtendManualBlock) return ChangeDecision.Apply(ChangeKind.Tightening)
    // The undo of the same entity goes away or stays as it is with this request, so it is not a way around it.
    val alternatives = alternativesFor(entity, pending, undoable)
    if (!loosensSomeReachable(current, request, alternatives)) {
        val kind = classify(current, after)
        if (kind != ChangeKind.Loosening) return ChangeDecision.Apply(kind)
    }
    val allowed = entity != null && undoable.filter { it.revert.entity == entity }
        .any { !loosens(entity, from = current.reverted(it.revert), to = after, alternatives) }
    return if (allowed) ChangeDecision.TakeBack else ChangeDecision.Delay
}

/** Whether [entity] is in [after] as it is in [current]. */
private fun isSame(entity: ChangedEntity?, current: Restrictions, after: Restrictions): Boolean =
    if (entity is ChangedEntity.OfNotificationLevel) {
        current.notificationLevelOf(entity.app) == after.notificationLevelOf(entity.app)
    } else {
        current == after
    }

/**
 * The first instant after [now] at which the control service has something to do: a slot or a manual block starts or
 * ends (in the local time of [zone]), or a pending change is due. Null if there is none. A pending change already due
 * doesn't count: it is applied before asking.
 */
fun nextWakeUp(restrictions: Restrictions, pending: List<PendingChange>, now: Instant, zone: ZoneId): Instant? {
    val edge = nextChange(restrictions, now.atZone(zone).toLocalDateTime())?.atZone(zone)?.toInstant()
    val due = pending.map { it.dueAt }.filter { it > now }.minOrNull()
    return listOfNotNull(edge, due).minOrNull()
}
