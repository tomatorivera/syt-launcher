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

/** A manual block of [targets] from [start] to [end]. */
data class CreateManualBlock(val targets: Set<Target>, val start: LocalDateTime, val end: LocalDateTime) : ChangeRequest

/** Makes a manual block last until [end], which must be later than it does now. */
data class ExtendManualBlock(val blockId: Long, val end: LocalDateTime) : ChangeRequest

// Operations that only an undo makes: some of them loosen, so the user can't ask for them.

/** Brings back a deleted [rule], with its id. */
data class RestoreRule(val rule: Rule) : Operation

data class DeleteManualBlock(val blockId: Long) : Operation

data class SetManualBlockEnd(val blockId: Long, val end: LocalDateTime) : Operation

/** What an operation changes. Only one change at a time can be waiting for it. */
sealed interface ChangedEntity {
    data class OfRule(val ruleId: Long) : ChangedEntity
    data class OfReasonPrompt(val target: Target) : ChangedEntity
    data object MinReasonLength : ChangedEntity
    data class OfManualBlock(val blockId: Long) : ChangedEntity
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

private fun Rule.withId(newId: Long): Rule =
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

/** How long after a tightening change it can be undone without waiting. */
val UNDO_WINDOW: Duration = Duration.ofMinutes(10)

/**
 * A tightening change that can still be undone: [revert] brings what [request] changed back to how it was right before
 * it. Another tightening change of the same entity replaces it, so only the last one can be undone.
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
        is CreateManualBlock -> DeleteManualBlock(requireNotNull(createdId))
        is ExtendManualBlock -> SetManualBlockEnd(
            request.blockId,
            requireNotNull(before.manualBlock(request.blockId)) { "The extended block was not there before" }.end,
        )
    }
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

fun decideUndo(current: Restrictions, window: UndoWindow, pending: List<PendingChange>, now: Instant): UndoDecision =
    when {
        !window.isOpenAt(now) -> UndoDecision.Expired
        pending.any { it.request.entity == window.revert.entity } -> UndoDecision.Locked
        current.after(window.revert) == null -> UndoDecision.Missing
        else -> UndoDecision.Apply
    }

/** What to do with a request. */
sealed interface ChangeDecision {
    /** What it changes already has a change waiting; nothing can be done until it is applied or cancelled. */
    data object Locked : ChangeDecision

    /** What it changes no longer exists. */
    data object Missing : ChangeDecision

    /** It loosens: it waits. */
    data object Delay : ChangeDecision

    /** It applies at once; [kind] is never [ChangeKind.Loosening]. */
    data class Apply(val kind: ChangeKind) : ChangeDecision
}

/**
 * Decides what to do with [request] on [current], knowing what is still [pending] and what can still be undone
 * ([undoable], only open windows). Creating or extending a manual block always tightens.
 */
fun decide(
    current: Restrictions,
    request: ChangeRequest,
    pending: List<PendingChange>,
    undoable: List<UndoWindow> = emptyList(),
): ChangeDecision {
    val after = current.after(request) ?: return ChangeDecision.Missing
    val entity = request.entity
    if (entity != null && pending.any { it.request.entity == entity }) return ChangeDecision.Locked
    if (request is CreateManualBlock || request is ExtendManualBlock) return ChangeDecision.Apply(ChangeKind.Tightening)
    // The undo of the same entity goes away or stays as it is with this request, so it is not a way around it.
    val alternatives = pending.map { it.request } +
        undoable.map { it.revert }.filter { entity == null || it.entity != entity }
    if (loosensSomeReachable(current, request, alternatives)) return ChangeDecision.Delay
    return when (val kind = classify(current, after)) {
        ChangeKind.Loosening -> ChangeDecision.Delay
        else -> ChangeDecision.Apply(kind)
    }
}

/**
 * The restrictions can still move by [alternatives] (a pending change applying, a change being undone) without the
 * user waiting for this request. It must not loosen on any of those, or part of it would take effect before its own 24 hours: a new
 * "Permitir solo en" rule that changes nothing today adds free time once a pending change or an undo lifts what blocks
 * the target. Only the alternatives about the same targets matter; with too many to try, it counts as loosening.
 */
private fun loosensSomeReachable(current: Restrictions, request: ChangeRequest, alternatives: List<Operation>): Boolean {
    val related = alternatives.filter { current.interact(request, it) }
    if (related.size > MAX_RELATED_ALTERNATIVES) return true
    return (1 until (1 shl related.size)).any { chosen ->
        val base = related.filterIndexed { index, _ -> chosen and (1 shl index) != 0 }
            .fold(current) { restrictions, alternative -> restrictions.after(alternative) ?: restrictions }
        val after = base.after(request)
        after != null && classify(base, after) == ChangeKind.Loosening
    }
}

/** Whether applying one operation can change what the other one does: they are about targets that cover each other. */
private fun Restrictions.interact(one: Operation, other: Operation): Boolean {
    if (one is SetMinReasonLength || other is SetMinReasonLength) return one.entity == other.entity
    val targets = targetsTouchedBy(one)
    return targetsTouchedBy(other).any { theirs -> targets.any { it.covers(theirs) || theirs.covers(it) } }
}

/** Every combination of the related alternatives is tried, so there is a limit to how many. */
private const val MAX_RELATED_ALTERNATIVES = 10

/** The targets whose restrictions [operation] can change: those before it and those after it. */
private fun Restrictions.targetsTouchedBy(operation: Operation): Set<Target> =
    when (operation) {
        is SaveRule -> operation.rule.targets + rule(operation.rule.id)?.targets.orEmpty()
        is DeleteRule -> rule(operation.ruleId)?.targets.orEmpty()
        is SetRuleActive -> rule(operation.ruleId)?.targets.orEmpty()
        is AddReasonPrompt -> setOf(operation.target)
        is RemoveReasonPrompt -> setOf(operation.target)
        is SetMinReasonLength -> emptySet()
        is RestoreRule -> operation.rule.targets + rule(operation.rule.id)?.targets.orEmpty()
        // Manual blocks are not compared, so they never matter here.
        is CreateManualBlock, is ExtendManualBlock, is DeleteManualBlock, is SetManualBlockEnd -> emptySet()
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
