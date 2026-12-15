package tomatorivera.syt.launcher.rules

import java.time.LocalDate
import java.time.LocalDateTime

/** Why a target is blocked. */
sealed interface BlockCause {
    /** What is blocking, to show to the user: for a rule, its name. */
    val name: String

    data class ByRule(val ruleId: Long, override val name: String) : BlockCause
}

/** Whether a target can be used. */
sealed interface Access {
    data object Allowed : Access

    /**
     * [releasesAt] is the first instant the target stops being blocked if nothing else changes, looking
     * [LOOKAHEAD_DAYS] days ahead; null when it does not release within that time.
     */
    data class Blocked(val causes: List<BlockCause>, val releasesAt: LocalDateTime?) : Access
}

/** How far ahead [evaluate] looks for the release and [nextChange] for an edge. */
const val LOOKAHEAD_DAYS = 8L

/**
 * Decides whether [target] can be used at [now]: blocked when some active "Bloquear en" rule is inside a slot,
 * or when it has active "Permitir solo en" rules and none is inside a slot. A target in [essentials] is never
 * blocked. Pure: the time comes in as a parameter.
 */
fun evaluate(
    restrictions: Restrictions,
    target: Target,
    now: LocalDateTime,
    essentials: Set<Target> = emptySet(),
): Access {
    if (target in essentials) return Access.Allowed
    val causes = blockingRulesAt(restrictions, target, now)
    if (causes.isEmpty()) return Access.Allowed
    return Access.Blocked(causes.map { BlockCause.ByRule(it.id, it.name) }, releaseOf(restrictions, target, now))
}

/**
 * The first instant after [now] at which some active rule starts or ends a slot, or null if there is none.
 * Whatever the engine decides can only change at those instants.
 */
fun nextChange(restrictions: Restrictions, now: LocalDateTime): LocalDateTime? =
    edgesAfter(activeSlotRules(restrictions), now).firstOrNull()

private fun activeSlotRules(restrictions: Restrictions): List<SlotRule> =
    restrictions.rules.filterIsInstance<SlotRule>().filter { it.isActive }

private fun SlotRule.coversAt(at: LocalDateTime): Boolean = slots.any { it.occurrenceCovering(at) != null }

/** The rules blocking [target] at [at]. */
private fun blockingRulesAt(restrictions: Restrictions, target: Target, at: LocalDateTime): List<SlotRule> {
    val rules = activeSlotRules(restrictions).filter { target in it.targets }
    val allowOnly = rules.filterIsInstance<AllowOnlyRule>()
    val denying = if (allowOnly.none { it.coversAt(at) }) allowOnly else emptyList()
    val blocking = rules.filterIsInstance<BlockDuringRule>().filter { it.coversAt(at) }
    return rules.filter { it in denying || it in blocking }
}

/** The first of the slot edges of the rules that blocks nothing, since the state only changes at an edge. */
private fun releaseOf(restrictions: Restrictions, target: Target, now: LocalDateTime): LocalDateTime? {
    val rules = activeSlotRules(restrictions).filter { target in it.targets }
    val limit = now.plusDays(LOOKAHEAD_DAYS)
    return edgesAfter(rules, now)
        .takeWhile { it <= limit }
        .firstOrNull { blockingRulesAt(restrictions, target, it).isEmpty() }
}

/** Starts and ends of the slots of [rules] after [now], in order. */
private fun edgesAfter(rules: List<SlotRule>, now: LocalDateTime): Sequence<LocalDateTime> {
    // One day back catches the slots that cross midnight into today.
    val firstDate = now.toLocalDate().minusDays(1)
    return generateSequence(firstDate) { it.plusDays(1) }
        .take((LOOKAHEAD_DAYS + 2).toInt())
        .flatMap { date -> edgesOfSlotsStartingOn(rules, date) }
        .filter { it > now }
        .sorted()
        .distinct()
}

private fun edgesOfSlotsStartingOn(rules: List<SlotRule>, date: LocalDate): Sequence<LocalDateTime> =
    rules.asSequence()
        .flatMap { it.slots.asSequence() }
        .mapNotNull { it.occurrenceStartingOn(date) }
        .flatMap { sequenceOf(it.start, it.end) }

/** Each time the block screen is shown: what was blocked, when, and why. */
data class BlockedAttempt(val target: Target, val at: LocalDateTime, val causes: List<BlockCause>)
