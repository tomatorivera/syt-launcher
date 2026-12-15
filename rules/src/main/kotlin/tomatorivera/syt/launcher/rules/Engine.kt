package tomatorivera.syt.launcher.rules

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

    /** [releasesAt] is the first instant the target stops being blocked if nothing else changes. */
    data class Blocked(val causes: List<BlockCause>, val releasesAt: LocalDateTime) : Access
}

/** Decides whether [target] can be used at [now]. Pure: the time comes in as a parameter. */
fun evaluate(restrictions: Restrictions, target: Target, now: LocalDateTime): Access {
    val causes = blockingRulesAt(restrictions, target, now)
    if (causes.isEmpty()) return Access.Allowed
    var release = now
    var blocking = causes
    // Each step moves forward to the end of the farthest slot, so the loop crosses adjacent slots and ends
    // at the first free minute (slots don't cross midnight and end before 24:00).
    while (blocking.isNotEmpty()) {
        release = blocking.maxOf { it.second }
        blocking = blockingRulesAt(restrictions, target, release)
    }
    return Access.Blocked(causes.map { BlockCause.ByRule(it.first.id, it.first.name) }, release)
}

/** The rules blocking [target] at [at], each with the end of the slot that applies. */
private fun blockingRulesAt(
    restrictions: Restrictions,
    target: Target,
    at: LocalDateTime,
): List<Pair<Rule, LocalDateTime>> =
    restrictions.rules.mapNotNull { rule ->
        if (!rule.isActive || target !in rule.targets) return@mapNotNull null
        val slotEnd = when (rule) {
            is BlockDuringRule -> rule.slots
                .filter { at.dayOfWeek in it.days && at.toLocalTime() in it.slot }
                .maxOfOrNull { at.toLocalDate().atTime(it.slot.end) }
        }
        slotEnd?.let { rule to it }
    }

/** Each time the block screen is shown: what was blocked, when, and why. */
data class BlockedAttempt(val target: Target, val at: LocalDateTime, val causes: List<BlockCause>)
