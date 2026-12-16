package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/** The longest a manual block can last, counted from the moment it is created or extended. */
val MAX_MANUAL_BLOCK: Duration = Duration.ofHours(24)

/** A one-off block of [targets] from [start] until [end] (the instant it ends is free). It is not a rule. */
data class ManualBlock(val id: Long, val targets: Set<Target>, val start: LocalDateTime, val end: LocalDateTime) {
    fun isInProgressAt(at: LocalDateTime): Boolean = start <= at && at < end

    /** The same block lasting until [newEnd]. */
    fun extendedTo(newEnd: LocalDateTime): ManualBlock = copy(end = newEnd)

    companion object {
        const val NEW_ID = 0L
    }
}

/** Why a manual block can't be created or extended. */
sealed interface ManualBlockError {
    data object NoTargets : ManualBlockError

    /** The end is not after the current time. */
    data object EndNotInTheFuture : ManualBlockError

    /** The end is more than [MAX_MANUAL_BLOCK] after the current time. */
    data object EndTooFar : ManualBlockError

    /** Some [targets] are essential apps, which can never be blocked. */
    data class EssentialTargets(val targets: Set<Target>) : ManualBlockError

    /** An extension must end later than the block does. */
    data object EndNotLater : ManualBlockError
}

/** All the reasons a manual block of [targets] until [end] can't start at [now]; empty when it can. */
fun validateManualBlock(
    targets: Set<Target>,
    end: LocalDateTime,
    now: LocalDateTime,
    essentials: Set<Target> = emptySet(),
): List<ManualBlockError> = buildList {
    if (targets.isEmpty()) add(ManualBlockError.NoTargets)
    val essentialTargets = targets.intersect(essentials)
    if (essentialTargets.isNotEmpty()) add(ManualBlockError.EssentialTargets(essentialTargets))
    addAll(endErrors(end, now))
}

/** All the reasons [block] can't be extended to [newEnd] at [now]; empty when it can. */
fun validateExtension(block: ManualBlock, newEnd: LocalDateTime, now: LocalDateTime): List<ManualBlockError> = buildList {
    if (newEnd <= block.end) add(ManualBlockError.EndNotLater)
    addAll(endErrors(newEnd, now))
}

private fun endErrors(end: LocalDateTime, now: LocalDateTime): List<ManualBlockError> = when {
    end <= now -> listOf(ManualBlockError.EndNotInTheFuture)
    Duration.between(now, end) > MAX_MANUAL_BLOCK -> listOf(ManualBlockError.EndTooFar)
    else -> emptyList()
}

/** The end of a manual block for a chosen time of day: the next time it is that time, tomorrow if it already passed today. */
fun endOfManualBlock(chosen: LocalTime, now: LocalDateTime): LocalDateTime {
    val today = now.toLocalDate().atTime(chosen)
    return if (today > now) today else today.plusDays(1)
}
