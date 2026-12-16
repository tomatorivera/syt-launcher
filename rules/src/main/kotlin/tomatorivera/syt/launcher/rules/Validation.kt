package tomatorivera.syt.launcher.rules

/** Why a rule can't be saved. */
sealed interface RuleError {
    data object MissingName : RuleError
    data object NoTargets : RuleError
    data object NoSlots : RuleError

    /** Some [targets] are essential apps, which can never be blocked. */
    data class EssentialTargets(val targets: Set<Target>) : RuleError

    /** The slot at [index] starts and ends at the same time, so it is unclear whether it means never or all day. */
    data class SlotStartEqualsEnd(val index: Int) : RuleError

    /** The slot at [index] applies on no day. */
    data class SlotWithoutDays(val index: Int) : RuleError
}

/** All the reasons [rule] can't be saved; empty when it can. */
fun validate(rule: Rule, essentials: Set<Target> = emptySet()): List<RuleError> = buildList {
    if (rule.name.isBlank()) add(RuleError.MissingName)
    if (rule.targets.isEmpty()) add(RuleError.NoTargets)
    val essentialTargets = rule.targets.intersect(essentials)
    if (essentialTargets.isNotEmpty()) add(RuleError.EssentialTargets(essentialTargets))
    if (rule is SlotRule) {
        if (rule.slots.isEmpty()) add(RuleError.NoSlots)
        rule.slots.forEachIndexed { index, scheduled ->
            if (scheduled.slot.start == scheduled.slot.end) add(RuleError.SlotStartEqualsEnd(index))
            if (scheduled.days.isEmpty()) add(RuleError.SlotWithoutDays(index))
        }
    }
}
