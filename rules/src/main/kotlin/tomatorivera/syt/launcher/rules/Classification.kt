package tomatorivera.syt.launcher.rules

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** What a change does to the restrictions, as in CONTEXT.md; a [Neutral] one changes none of them. */
enum class ChangeKind { Loosening, Tightening, Neutral }

/**
 * Compares what [before] and [after] restrict, whatever the edit that led from one to the other. It loosens when some
 * target is blocked before and not after at some minute of the week, with or without Do Not Disturb, when some target
 * stops asking for a reason, or when the minimum length of one goes down; otherwise it tightens when some restriction
 * is gained. Inactive rules are as good as missing. Manual blocks are not compared:
 * creating or extending one only tightens, and there is no request that shortens one.
 */
fun classify(before: Restrictions, after: Restrictions): ChangeKind {
    val rulesBefore = Restrictions(before.rules.filter { it.isActive })
    val rulesAfter = Restrictions(after.rules.filter { it.isActive })
    val targets = (rulesBefore.rules + rulesAfter.rules).flatMapTo(mutableSetOf()) { it.targets }
    val instants = instantsOfChange(rulesBefore.rules + rulesAfter.rules)
    if (after.minReasonLength < before.minReasonLength || someStopsAsking(before, after)) return ChangeKind.Loosening
    var gains = after.minReasonLength > before.minReasonLength || someStopsAsking(after, before)
    for (target in targets) {
        for (at in instants) {
            for (doNotDisturb in listOf(false, true)) {
                val wasBlocked = causesAt(rulesBefore, target, at, doNotDisturb).isNotEmpty()
                val isBlocked = causesAt(rulesAfter, target, at, doNotDisturb).isNotEmpty()
                if (wasBlocked && !isBlocked) return ChangeKind.Loosening
                if (!wasBlocked && isBlocked) gains = true
            }
        }
    }
    return if (gains) ChangeKind.Tightening else ChangeKind.Neutral
}

/** Whether some target marked in [before] is not asked for a reason in [after]. */
private fun someStopsAsking(before: Restrictions, after: Restrictions): Boolean =
    before.reasonPrompts.any { after.reasonPromptsCovering(it.target).isEmpty() }

/** A Monday, the start of the week the slots are compared over. */
private val WEEK_START: LocalDateTime = LocalDate.of(2024, 1, 1).atStartOfDay()

private val WEEK_MINUTES = ChronoUnit.MINUTES.between(WEEK_START, WEEK_START.plusWeeks(1))

/**
 * The instants of one week that stand for all its minutes: what the rules block only changes where a slot starts or
 * ends, so looking at those (and at the start of the week) is the same as looking at every minute.
 */
private fun instantsOfChange(rules: List<Rule>): List<LocalDateTime> {
    val edges = rules.flatMap { it.slots }.flatMap { slot ->
        (0L until 7).mapNotNull { slot.occurrenceStartingOn(WEEK_START.toLocalDate().plusDays(it)) }
            .flatMap { listOf(it.start, it.end) }
    }
    // A slot of the last day that crosses midnight ends at the start of the week.
    return (edges.map { WEEK_START.plusMinutes(ChronoUnit.MINUTES.between(WEEK_START, it) % WEEK_MINUTES) } + WEEK_START)
        .distinct()
}
