package tomatorivera.syt.launcher.rules

import java.time.LocalDate
import java.time.LocalDateTime

/** Why a target is blocked. */
sealed interface BlockCause {
    /** A cause that is a rule, identified by [ruleId]; its [name] is kept to show it even after the rule is gone. */
    sealed interface OfRule : BlockCause {
        val ruleId: Long
        val name: String
    }

    /** A slot rule. */
    data class ByRule(override val ruleId: Long, override val name: String) : OfRule

    /** A "No molestar" rule, while Do Not Disturb is on. */
    data class ByDoNotDisturb(override val ruleId: Long, override val name: String) : OfRule

    /** A manual block, which lasts until [end]. */
    data class ByManualBlock(val blockId: Long, val end: LocalDateTime) : BlockCause
}

/** Whether a target can be used. */
sealed interface Access {
    data object Allowed : Access

    /**
     * It can be used, and has a reason prompt: [prompt] is the marked target (for a site, the marked domain). Whether
     * a reason has to be written now depends on the entry ([EntryTracker]).
     */
    data class HasReasonPrompt(val prompt: Target) : Access

    /**
     * [releasesAt] is the first instant the target stops being blocked if nothing else changes, looking
     * [LOOKAHEAD_DAYS] days ahead; null when it does not release within that time. When Do Not Disturb is
     * among the causes ([awaitsDoNotDisturb]) it is computed as if it were already off: the target is not released
     * before that, and it is null if nothing else blocks it.
     */
    data class Blocked(val causes: List<BlockCause>, val releasesAt: LocalDateTime?) : Access {
        /** Whether the release also waits for Do Not Disturb to be turned off. */
        val awaitsDoNotDisturb: Boolean get() = causes.any { it is BlockCause.ByDoNotDisturb }
    }
}

/** How far ahead [evaluate] looks for the release and [nextChange] for an edge. */
const val LOOKAHEAD_DAYS = 8L

/**
 * Decides whether [target] can be used at [now]: blocked when it has an active "No molestar" rule and
 * [doNotDisturb] is on, or some active "Bloquear en" rule is inside a slot, or it has active "Permitir solo en" rules
 * and none is inside a slot, or a manual block is in progress. Do Not Disturb wins over the allowed slots. A target
 * in [essentials] is never blocked and never asks for a reason. A target that isn't blocked and has a reason prompt
 * says so. Pure: the time and the Do Not Disturb state come in as parameters.
 */
fun evaluate(
    restrictions: Restrictions,
    target: Target,
    now: LocalDateTime,
    essentials: Set<Target> = emptySet(),
    doNotDisturb: Boolean = false,
): Access {
    if (target in essentials) return Access.Allowed
    val causes = causesAt(restrictions, target, now, doNotDisturb)
    if (causes.isEmpty()) return accessWithoutBlock(restrictions, target)
    return Access.Blocked(causes, releaseOf(restrictions, target, now))
}

private fun accessWithoutBlock(restrictions: Restrictions, target: Target): Access {
    // When a domain and one of its subdomains are both marked, the more specific one is the one asked about.
    val prompt = restrictions.reasonPromptsCovering(target).maxByOrNull { it.target.id.length } ?: return Access.Allowed
    return Access.HasReasonPrompt(prompt.target)
}

/** Which of [targets] [evaluate] blocks at [now]. */
fun blockedTargets(
    restrictions: Restrictions,
    targets: Collection<Target>,
    now: LocalDateTime,
    essentials: Set<Target> = emptySet(),
    doNotDisturb: Boolean = false,
): Set<Target> =
    targets.filterTo(mutableSetOf()) { evaluate(restrictions, it, now, essentials, doNotDisturb) is Access.Blocked }

/**
 * The first instant after [now] at which some active rule starts or ends a slot, or a manual block starts or ends,
 * or null if there is none. Whatever the engine decides can only change at those instants, except Do Not Disturb,
 * which is not a time.
 */
fun nextChange(restrictions: Restrictions, now: LocalDateTime): LocalDateTime? =
    edgesAfter(activeSlotRules(restrictions), restrictions.manualBlocks, now).firstOrNull()

private fun activeSlotRules(restrictions: Restrictions): List<SlotRule> =
    restrictions.rules.filterIsInstance<SlotRule>().filter { it.isActive }

private fun SlotRule.coversAt(at: LocalDateTime): Boolean = slots.any { it.occurrenceCovering(at) != null }

/** What blocks [target] at [at]: the rules, in their order, then the manual blocks in progress. */
internal fun causesAt(restrictions: Restrictions, target: Target, at: LocalDateTime, doNotDisturb: Boolean): List<BlockCause> {
    val rules = restrictions.rules.filter { it.isActive && it.targets.cover(target) }
    val allowOnly = rules.filterIsInstance<AllowOnlyRule>()
    val denying = if (allowOnly.none { it.coversAt(at) }) allowOnly else emptyList()
    val byRules = rules.mapNotNull { rule ->
        when (rule) {
            is DoNotDisturbRule -> BlockCause.ByDoNotDisturb(rule.id, rule.name).takeIf { doNotDisturb }
            is AllowOnlyRule -> BlockCause.ByRule(rule.id, rule.name).takeIf { rule in denying }
            is BlockDuringRule -> BlockCause.ByRule(rule.id, rule.name).takeIf { rule.coversAt(at) }
        }
    }
    val byManualBlocks = restrictions.manualBlocksTargeting(target)
        .filter { it.isInProgressAt(at) }
        .map { BlockCause.ByManualBlock(it.id, it.end) }
    return byRules + byManualBlocks
}

/**
 * The first of the edges of the rules and manual blocks of [target] that blocks nothing, since the state only changes
 * at an edge. Counted as if Do Not Disturb were off, and null when nothing but it blocks [target] now.
 */
private fun releaseOf(restrictions: Restrictions, target: Target, now: LocalDateTime): LocalDateTime? {
    if (causesAt(restrictions, target, now, doNotDisturb = false).isEmpty()) return null
    val rules = activeSlotRules(restrictions).filter { it.targets.cover(target) }
    val limit = now.plusDays(LOOKAHEAD_DAYS)
    return edgesAfter(rules, restrictions.manualBlocksTargeting(target), now)
        .takeWhile { it <= limit }
        .firstOrNull { causesAt(restrictions, target, it, doNotDisturb = false).isEmpty() }
}

/** Starts and ends of the slots of [rules] and of the [manualBlocks] after [now], in order. */
private fun edgesAfter(rules: List<SlotRule>, manualBlocks: List<ManualBlock>, now: LocalDateTime): Sequence<LocalDateTime> {
    // One day back catches the slots that cross midnight into today.
    val firstDate = now.toLocalDate().minusDays(1)
    val slotEdges = generateSequence(firstDate) { it.plusDays(1) }
        .take((LOOKAHEAD_DAYS + 2).toInt())
        .flatMap { date -> edgesOfSlotsStartingOn(rules, date) }
    val manualEdges = manualBlocks.asSequence().flatMap { sequenceOf(it.start, it.end) }
    return (slotEdges + manualEdges)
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
