package tomatorivera.syt.launcher.rules

/** A user-configured condition that blocks its [targets] while it holds. Only blocks: it never asks for a reason. */
sealed interface Rule {
    /** Stored identity; [NEW_ID] while the rule has not been saved yet. */
    val id: Long
    val name: String
    val isActive: Boolean
    val targets: Set<Target>
    val type: RuleType

    /** The slots that define the rule; empty for a rule that has none ("No molestar"). */
    val slots: List<ScheduledSlot>

    companion object {
        const val NEW_ID = 0L
    }
}

/** The kinds of rule, named as in CONTEXT.md. */
enum class RuleType { AllowOnly, BlockDuring, DoNotDisturb }

/** A rule defined by [slots]. */
sealed interface SlotRule : Rule

/** "Permitir solo en": blocks its targets except during its [slots]; days without a slot are blocked all day. */
data class AllowOnlyRule(
    override val id: Long,
    override val name: String,
    override val isActive: Boolean,
    override val targets: Set<Target>,
    override val slots: List<ScheduledSlot>,
) : SlotRule {
    override val type: RuleType get() = RuleType.AllowOnly
}

/** "Bloquear en": blocks its targets during its [slots]. */
data class BlockDuringRule(
    override val id: Long,
    override val name: String,
    override val isActive: Boolean,
    override val targets: Set<Target>,
    override val slots: List<ScheduledSlot>,
) : SlotRule {
    override val type: RuleType get() = RuleType.BlockDuring
}

/** "No molestar": blocks its targets while Android's Do Not Disturb is on, whichever its mode. Has no slots. */
data class DoNotDisturbRule(
    override val id: Long,
    override val name: String,
    override val isActive: Boolean,
    override val targets: Set<Target>,
) : Rule {
    override val type: RuleType get() = RuleType.DoNotDisturb
    override val slots: List<ScheduledSlot> get() = emptyList()
}
