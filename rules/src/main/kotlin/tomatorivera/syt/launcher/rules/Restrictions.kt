package tomatorivera.syt.launcher.rules

/** Everything the engine evaluates. For now only rules; manual blocks and reason prompts join later. */
data class Restrictions(val rules: List<Rule>) {
    /** The rules that have [target] among their targets, active or not. */
    fun rulesTargeting(target: Target): List<Rule> = rules.filter { target in it.targets }

}

/** The rules that have some of the [essentials] among their targets: those targets never apply. */
fun rulesWithEssentialTargets(restrictions: Restrictions, essentials: Set<Target>): List<Rule> =
    restrictions.rules.filter { rule -> rule.targets.any { it in essentials } }
