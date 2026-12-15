package tomatorivera.syt.launcher.rules

/** A user-configured condition that blocks its [targets] while it holds. Only blocks: it never asks for a reason. */
sealed interface Rule {
    /** Stored identity; [NEW_ID] while the rule has not been saved yet. */
    val id: Long
    val name: String
    val isActive: Boolean
    val targets: Set<Target>
    val type: RuleType

    companion object {
        const val NEW_ID = 0L
    }
}

/** The kinds of rule, named as in CONTEXT.md. */
enum class RuleType { BlockDuring }

/** "Bloquear en": blocks its targets during its [slots]. */
data class BlockDuringRule(
    override val id: Long,
    override val name: String,
    override val isActive: Boolean,
    override val targets: Set<Target>,
    val slots: List<ScheduledSlot>,
) : Rule {
    override val type: RuleType get() = RuleType.BlockDuring
}
