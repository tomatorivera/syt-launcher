package tomatorivera.syt.launcher.rules

import java.time.LocalDateTime

/*
 * The restrictions can still move by some alternatives (a pending change applying, a change being undone) without the
 * user waiting for a request. It must not loosen on any state reachable that way, or part of it would take effect
 * before its own 24 hours: a new "Permitir solo en" rule that changes nothing today adds free time once a pending
 * change or an undo lifts what blocks the target.
 *
 * Any combination of the alternatives can happen, so there are exponentially many states. They don't have to be tried
 * one by one: what blocks a target at a minute is the strongest of what each rule says on its own, and each
 * alternative changes one rule, prompt, level or setting. So it is enough to know, for each rule, the versions it can have.
 */

/** Whether [request] loosens on [current] or on anything reachable from it by any of the [alternatives]. */
internal fun loosensSomeReachable(current: Restrictions, request: ChangeRequest, alternatives: List<Operation>): Boolean =
    when (request) {
        is SaveRule -> ruleLoosensSomeReachable(current, request, request.rule.id, alternatives)
        is DeleteRule -> ruleLoosensSomeReachable(current, request, request.ruleId, alternatives)
        is SetRuleActive -> ruleLoosensSomeReachable(current, request, request.ruleId, alternatives)
        is RemoveReasonPrompt -> removalLoosensSomeReachable(current, request, alternatives)
        is SetMinReasonLength -> {
            val lengths = alternatives.filterIsInstance<SetMinReasonLength>().map { it.length } + current.minReasonLength
            lengths.any { request.length < it }
        }
        is SetNotificationLevel -> {
            val levels = alternatives.filter { it.entity == request.entity }
                .mapNotNull { current.after(it)?.notificationLevelOf(request.app) }
            (levels + current.notificationLevelOf(request.app)).any { request.level < it }
        }
        // They only add restrictions.
        is AddReasonPrompt, is CreateManualBlock, is ExtendManualBlock -> false
    }

/**
 * A removed prompt is missed most with its target marked and every other prompt that can be gone gone, since any of
 * them might cover it.
 */
private fun removalLoosensSomeReachable(
    current: Restrictions,
    request: RemoveReasonPrompt,
    alternatives: List<Operation>,
): Boolean {
    val removable = alternatives.filterIsInstance<RemoveReasonPrompt>().map { it.target }.toSet() - request.target
    val addable = alternatives.filter { it == AddReasonPrompt(request.target) }
    val worst = addable.fold(current.copy(reasonPrompts = current.reasonPrompts.filter { it.target !in removable })) {
            restrictions, add -> restrictions.after(add) ?: restrictions
    }
    val after = worst.after(request) ?: return false
    return classify(worst, after) == ChangeKind.Loosening
}

/**
 * Whether going from [from] to [to], which differ only in [entity], unblocks or unasks something on [from] or on anything
 * reachable from it by any of the [alternatives].
 */
internal fun loosens(entity: ChangedEntity, from: Restrictions, to: Restrictions, alternatives: List<Operation>): Boolean =
    when (entity) {
        is ChangedEntity.OfRule ->
            versionsLoosenSomeReachable(from, entity.ruleId, listOf(from.rule(entity.ruleId) to to.rule(entity.ruleId)), alternatives)
        is ChangedEntity.OfReasonPrompt -> {
            val prompt = ReasonPrompt(entity.target)
            prompt in from.reasonPrompts && prompt !in to.reasonPrompts &&
                removalLoosensSomeReachable(from, RemoveReasonPrompt(entity.target), alternatives)
        }
        ChangedEntity.MinReasonLength -> to.minReasonLength < from.minReasonLength
        is ChangedEntity.OfNotificationLevel -> to.notificationLevelOf(entity.app) < from.notificationLevelOf(entity.app)
        is ChangedEntity.OfManualBlock -> from.manualBlocks.any { block ->
            block.id == entity.blockId && to.manualBlocks.none { it.id == block.id && it.end >= block.end }
        }
    }

/** The versions one rule can have, a null one meaning that it doesn't exist. */
private typealias Versions = Set<Rule?>

private fun ruleLoosensSomeReachable(
    current: Restrictions,
    request: ChangeRequest,
    ruleId: Long,
    alternatives: List<Operation>,
): Boolean {
    val requested =
        if (ruleId == Rule.NEW_ID) setOf(null) else reachableVersions(current, alternatives)[ruleId] ?: setOf(null)
    // Only where the request can be made: on a version of its rule that it applies to.
    val changes = requested.mapNotNull { before ->
        val after = Restrictions(listOfNotNull(before)).after(request) ?: return@mapNotNull null
        before to after.rules.singleOrNull()
    }
    return versionsLoosenSomeReachable(current, ruleId, changes, alternatives)
}

/** Whether some of the [changes] of the rule [ruleId] unblocks something, whatever the other rules are. */
private fun versionsLoosenSomeReachable(
    current: Restrictions,
    ruleId: Long,
    changes: List<Pair<Rule?, Rule?>>,
    alternatives: List<Operation>,
): Boolean {
    val versions = reachableVersions(current, alternatives) - ruleId
    // Each pending creation is a rule of its own, which may or may not come to exist.
    val creations = alternatives.filter { it.ruleId() == Rule.NEW_ID }.map { setOf(null, applied(null, it)) }
    return someChangeUnblocks(changes, versions.values + creations)
}

/** Every version each stored rule can have, by any number of the [alternatives] in any order. */
private fun reachableVersions(current: Restrictions, alternatives: List<Operation>): Map<Long, Versions> {
    val versions = mutableMapOf<Long, Versions>()
    current.rules.forEach { versions[it.id] = setOf(it) }
    do {
        var grew = false
        alternatives.forEach { alternative ->
            val id = alternative.ruleId()?.takeIf { it != Rule.NEW_ID } ?: return@forEach
            val before = versions[id] ?: setOf(null)
            val after = before + before.map { applied(it, alternative) }
            grew = grew || after.size > before.size
            versions[id] = after
        }
    } while (grew)
    return versions
}

/** Whether going from the first to the second version of some change unblocks something, whatever the others are. */
private fun someChangeUnblocks(changes: List<Pair<Rule?, Rule?>>, others: List<Versions>): Boolean {
    val changed = changes.flatMap { listOfNotNull(it.first, it.second) }
    val all = changed + others.flatMap { it.filterNotNull() }
    val said = tabulate(all)
    val minutes = said.values.firstOrNull()?.verdicts?.indices ?: return false
    val changesSaid = changes.map { (before, after) -> said[before] to said[after] }
    val othersSaid = others.map { versions -> versions.map { said[it] } }
    val targets = all.flatMapTo(mutableSetOf()) { it.targets }.filter { target -> changed.any { it.targets.cover(target) } }
    // Targets that the same rules are about get the same answer.
    return targets.distinctBy { target -> all.map { it.targets.cover(target) } }.any { target ->
        // A version that doesn't cover the target is as good as a rule that isn't there.
        fun Said?.ifCovering() = this?.takeIf { it.rule.targets.cover(target) }
        val covering = changesSaid.map { (before, after) -> before.ifCovering() to after.ifCovering() }
        val coveringOthers = othersSaid
            .map { versions -> versions.map { it.ifCovering() }.distinct() }
            .filter { versions -> versions.any { it != null } }
        minutes.any { unblocksAt(covering, coveringOthers, it) }
    }
}

private fun unblocksAt(changes: List<Pair<Said?, Said?>>, others: List<List<Said?>>, minute: Int): Boolean {
    fun verdict(said: Said?) = if (said == null) Verdict.Silent else said.verdicts[minute]
    // What the other rules can say together, adding one rule at a time: a bit per verdict.
    var reachable = 1 shl Verdict.Silent.ordinal
    for (versions in others) {
        var next = 0
        for (version in versions) {
            val says = verdict(version).ordinal
            // Whatever was weaker becomes what this one says; what was stronger stays.
            val weaker = (2 shl says) - 1
            next = next or (reachable and weaker.inv())
            if (reachable and weaker != 0) next = next or (1 shl says)
        }
        reachable = next
    }
    return changes.any { (before, after) ->
        val was = verdict(before)
        val becomes = verdict(after)
        Verdict.entries.any { reachable and (1 shl it.ordinal) != 0 && maxOf(it, was).blocks && !maxOf(it, becomes).blocks }
    }
}

private fun Operation.ruleId(): Long? =
    when (this) {
        is SaveRule -> rule.id
        is DeleteRule -> ruleId
        is SetRuleActive -> ruleId
        is RestoreRule -> rule.id
        is AddReasonPrompt, is RemoveReasonPrompt, is SetMinReasonLength, is SetNotificationLevel,
        is ClearNotificationLevel,
        is CreateManualBlock, is ExtendManualBlock, is DeleteManualBlock, is SetManualBlockEnd,
        -> null
    }

/** What [operation] makes of one rule, which stays as it is when the operation can't be applied to it. */
private fun applied(rule: Rule?, operation: Operation): Rule? {
    val alone = Restrictions(listOfNotNull(rule))
    return (alone.after(operation) ?: alone).rules.singleOrNull()
}
