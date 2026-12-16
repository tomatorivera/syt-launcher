package tomatorivera.syt.launcher.rules

/** Everything the engine evaluates: the rules and the manual blocks. Reason prompts join later. */
data class Restrictions(val rules: List<Rule>, val manualBlocks: List<ManualBlock> = emptyList()) {
    /** The rules that target [target] (a domain target also covers its subdomains), active or not. */
    fun rulesTargeting(target: Target): List<Rule> = rules.filter { it.targets.cover(target) }

    /** The manual blocks that target [target], whether in progress or not. */
    fun manualBlocksTargeting(target: Target): List<ManualBlock> = manualBlocks.filter { it.targets.cover(target) }

    /** Every domain that some rule or manual block targets. */
    val domains: Set<Target.Domain> by lazy {
        (rules.flatMap { it.targets } + manualBlocks.flatMap { it.targets }).filterIsInstance<Target.Domain>().toSet()
    }

    /**
     * The target domain that covers [host], the most specific one when several do, or null when [host] is not the
     * target of any rule or manual block. The only thing that may be logged or stored about a visited host is this.
     */
    fun domainCovering(host: String): Target.Domain? =
        domains.filter { it.covers(Target.Domain(host)) }.maxByOrNull { it.name.length }
}

/** Whether some of these targets covers [target]. */
internal fun Set<Target>.cover(target: Target): Boolean = any { it.covers(target) }

/** The rules that have some of the [essentials] among their targets: those targets never apply. */
fun rulesWithEssentialTargets(restrictions: Restrictions, essentials: Set<Target>): List<Rule> =
    restrictions.rules.filter { rule -> rule.targets.any { it in essentials } }
