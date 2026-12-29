package tomatorivera.syt.launcher.rules

/**
 * Everything the engine evaluates: the rules, the manual blocks, the reason prompts, the shortest reason accepted and
 * where the notifications of each app go.
 */
data class Restrictions(
    val rules: List<Rule>,
    val manualBlocks: List<ManualBlock> = emptyList(),
    val reasonPrompts: List<ReasonPrompt> = emptyList(),
    val minReasonLength: Int = DEFAULT_MIN_REASON_LENGTH,
    /** The apps whose level is not [NotificationLevel.Normal]. */
    val notificationLevels: Map<Target.App, NotificationLevel> = emptyMap(),
) {
    fun notificationLevelOf(app: Target.App): NotificationLevel = notificationLevels[app] ?: NotificationLevel.Normal

    /** The rules that target [target] (a domain target also covers its subdomains), active or not. */
    fun rulesTargeting(target: Target): List<Rule> = rules.filter { it.targets.cover(target) }

    /** The manual blocks that target [target], whether in progress or not. */
    fun manualBlocksTargeting(target: Target): List<ManualBlock> = manualBlocks.filter { it.targets.cover(target) }

    /** The reason prompts of [target]; a domain's prompt also covers its subdomains. */
    fun reasonPromptsCovering(target: Target): List<ReasonPrompt> = reasonPrompts.filter { it.target.covers(target) }

    /** Every domain that some rule, manual block or reason prompt targets. */
    val domains: Set<Target.Domain> by lazy {
        val targets = rules.flatMap { it.targets } + manualBlocks.flatMap { it.targets } + reasonPrompts.map { it.target }
        targets.filterIsInstance<Target.Domain>().toSet()
    }

    /**
     * The target domain that covers [host], the most specific one when several do, or null when [host] is not the
     * target of any rule, manual block or reason prompt. The only thing that may be logged or stored about a visited host is this.
     */
    fun domainCovering(host: String): Target.Domain? =
        domains.filter { it.covers(Target.Domain(host)) }.maxByOrNull { it.name.length }
}

/** Whether some of these targets covers [target]. */
internal fun Set<Target>.cover(target: Target): Boolean = any { it.covers(target) }

/** The rules that have some of the [essentials] among their targets: those targets never apply. */
fun rulesWithEssentialTargets(restrictions: Restrictions, essentials: Set<Target>): List<Rule> =
    restrictions.rules.filter { rule -> rule.targets.any { it in essentials } }
