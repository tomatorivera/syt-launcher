package tomatorivera.syt.launcher.rules

import java.time.LocalDateTime

/** A target that can't be used right now, and everything that blocks it. */
data class ActiveBlock(val target: Target, val causes: List<BlockCause>)

/**
 * Every target of an active rule or of a manual block that [evaluate] blocks at [now]. A domain is evaluated as
 * itself, so what only targets one of its subdomains appears under the subdomain.
 */
fun activeBlocks(
    restrictions: Restrictions,
    now: LocalDateTime,
    essentials: Set<Target> = emptySet(),
    doNotDisturb: Boolean = false,
): List<ActiveBlock> {
    val targets = restrictions.rules.filter { it.isActive }.flatMap { it.targets } +
        restrictions.manualBlocks.flatMap { it.targets }
    return targets.distinct().mapNotNull { target ->
        val access = evaluate(restrictions, target, now, essentials, doNotDisturb)
        (access as? Access.Blocked)?.let { ActiveBlock(target, it.causes) }
    }
}

/** A rule that applies right now. [onlyEssentialTargets] ones block nothing, since essential apps can't be blocked. */
data class ActiveRule(val rule: Rule, val onlyEssentialTargets: Boolean)

/**
 * The rules behind some of the [blocks], and the ones that would block now if their targets weren't all essential, in
 * the order of the rules.
 */
fun activeRules(
    restrictions: Restrictions,
    blocks: List<ActiveBlock>,
    now: LocalDateTime,
    essentials: Set<Target> = emptySet(),
    doNotDisturb: Boolean = false,
): List<ActiveRule> {
    val blocking = blocks.flatMap { it.causes }.ruleIds()
    return restrictions.rules.mapNotNull { rule ->
        val wouldBlockEssentials = rule.targets.all { it in essentials } &&
            rule.targets.any { rule.id in causesAt(restrictions, it, now, doNotDisturb).ruleIds() }
        when {
            rule.id in blocking -> ActiveRule(rule, onlyEssentialTargets = false)
            wouldBlockEssentials -> ActiveRule(rule, onlyEssentialTargets = true)
            else -> null
        }
    }
}

private fun List<BlockCause>.ruleIds(): Set<Long> = filterIsInstance<BlockCause.OfRule>().map { it.ruleId }.toSet()
