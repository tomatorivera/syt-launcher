package tomatorivera.syt.launcher.rules

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/*
 * Comparing restrictions asks, for many targets and minutes, whether they are blocked. What one rule says about a
 * minute doesn't depend on the target, so it is worked out once per rule, with the engine, and then only combined.
 */

/**
 * What a rule, or several together, say about a target at a minute. The order matters: what several say is the
 * strongest of what each does, as one allowed slot lifts the other "Permitir solo en" rules and nothing lifts a block.
 */
internal enum class Verdict(val blocks: Boolean) {
    Silent(false),

    /** A "Permitir solo en" rule outside its slots. */
    Withholds(true),

    /** A "Permitir solo en" rule inside a slot. */
    Allows(false),

    Blocks(true),
}

/**
 * What one version of a rule says about its targets at each minute of a [tabulate]d table: each instant with Do Not
 * Disturb off and then on. It says nothing about other targets.
 */
internal class Said(val rule: Rule, val verdicts: List<Verdict>)

/** What [rules] block taken together. */
internal fun List<Said>.togetherAt(minute: Int): Verdict {
    var together = Verdict.Silent
    for (said in this) together = maxOf(together, said.verdicts[minute])
    return together
}

/** What each of [rules] says at every minute that stands for some of the week, the same ones for all. */
internal fun tabulate(rules: List<Rule>): Map<Rule, Said> {
    val instants = instantsOfChange(rules)
    return rules.distinct().associateWith { rule ->
        Said(rule, instants.flatMap { at -> listOf(false, true).map { verdictOf(rule, at, it) } })
    }
}

private fun verdictOf(rule: Rule, at: LocalDateTime, doNotDisturb: Boolean): Verdict {
    val target = rule.targets.firstOrNull()
    if (!rule.isActive || target == null) return Verdict.Silent
    val blocked = causesAt(Restrictions(listOf(rule)), target, at, doNotDisturb).isNotEmpty()
    return when {
        rule is AllowOnlyRule -> if (blocked) Verdict.Withholds else Verdict.Allows
        blocked -> Verdict.Blocks
        else -> Verdict.Silent
    }
}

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
