package tomatorivera.syt.launcher.rules

/** Why a rule can't be saved. */
sealed interface RuleError {
    data object MissingName : RuleError
    data object NoTargets : RuleError
    data object NoSlots : RuleError

    /** The slot at [index] ends at or before its start. */
    data class SlotEndNotAfterStart(val index: Int) : RuleError
}

/** All the reasons [rule] can't be saved; empty when it can. */
fun validate(rule: Rule): List<RuleError> = buildList {
    if (rule.name.isBlank()) add(RuleError.MissingName)
    if (rule.targets.isEmpty()) add(RuleError.NoTargets)
    if (rule is BlockDuringRule) {
        if (rule.slots.isEmpty()) add(RuleError.NoSlots)
        rule.slots.forEachIndexed { index, scheduled ->
            if (scheduled.slot.end <= scheduled.slot.start) add(RuleError.SlotEndNotAfterStart(index))
        }
    }
}
