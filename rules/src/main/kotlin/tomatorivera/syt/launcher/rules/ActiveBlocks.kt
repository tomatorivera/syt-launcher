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

/** The rules that are behind some of the [blocks], in the order of the rules. */
fun rulesBehind(restrictions: Restrictions, blocks: List<ActiveBlock>): List<Rule> {
    val ids = blocks.flatMap { it.causes }.filterIsInstance<BlockCause.OfRule>().map { it.ruleId }.toSet()
    return restrictions.rules.filter { it.id in ids }
}
