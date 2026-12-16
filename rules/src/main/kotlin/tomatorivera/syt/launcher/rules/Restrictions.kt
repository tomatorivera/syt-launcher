package tomatorivera.syt.launcher.rules

/** Everything the engine evaluates: the rules and the manual blocks. Reason prompts join later. */
data class Restrictions(val rules: List<Rule>, val manualBlocks: List<ManualBlock> = emptyList()) {
    /** The rules that have [target] among their targets, active or not. */
    fun rulesTargeting(target: Target): List<Rule> = rules.filter { target in it.targets }

    /** The manual blocks that have [target] among their targets, whether in progress or not. */
    fun manualBlocksTargeting(target: Target): List<ManualBlock> = manualBlocks.filter { target in it.targets }

}

/** The rules that have some of the [essentials] among their targets: those targets never apply. */
fun rulesWithEssentialTargets(restrictions: Restrictions, essentials: Set<Target>): List<Rule> =
    restrictions.rules.filter { rule -> rule.targets.any { it in essentials } }
