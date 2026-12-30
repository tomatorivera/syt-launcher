package tomatorivera.syt.launcher.rules

/** What a change does to the restrictions, as in CONTEXT.md; a [Neutral] one changes none of them. */
enum class ChangeKind { Loosening, Tightening, Neutral }

/**
 * Compares what [before] and [after] restrict, whatever the edit that led from one to the other. It loosens when some
 * target is blocked before and not after at some minute of the week, with or without Do Not Disturb, when some target
 * stops asking for a reason, when the minimum length of one goes down, or when the notifications of some app become
 * more visible; otherwise it tightens when some restriction is gained.
 *
 * Inactive rules are as good as missing. Manual blocks are not compared:
 * creating or extending one only tightens, and there is no request that shortens one.
 */
fun classify(before: Restrictions, after: Restrictions): ChangeKind {
    val rulesBefore = Restrictions(before.rules.filter { it.isActive })
    val rulesAfter = Restrictions(after.rules.filter { it.isActive })
    val targets = (rulesBefore.rules + rulesAfter.rules).flatMapTo(mutableSetOf()) { it.targets }
    if (after.minReasonLength < before.minReasonLength || someStopsAsking(before, after)) return ChangeKind.Loosening
    if (someShowsMore(before, after)) return ChangeKind.Loosening
    var gains = after.minReasonLength > before.minReasonLength ||
        someStopsAsking(after, before) ||
        someShowsMore(after, before)
    val said = tabulate(rulesBefore.rules + rulesAfter.rules)
    val minutes = said.values.firstOrNull()?.verdicts?.indices ?: IntRange.EMPTY
    for (target in targets) {
        val about = { restrictions: Restrictions -> restrictions.rules.filter { it.targets.cover(target) }.map(said::getValue) }
        val saidBefore = about(rulesBefore)
        val saidAfter = about(rulesAfter)
        for (minute in minutes) {
            val wasBlocked = saidBefore.togetherAt(minute).blocks
            val isBlocked = saidAfter.togetherAt(minute).blocks
            if (wasBlocked && !isBlocked) return ChangeKind.Loosening
            if (!wasBlocked && isBlocked) gains = true
        }
    }
    return if (gains) ChangeKind.Tightening else ChangeKind.Neutral
}

/** Whether some target marked in [before] is not asked for a reason in [after]. */
private fun someStopsAsking(before: Restrictions, after: Restrictions): Boolean =
    before.reasonPrompts.any { after.reasonPromptsCovering(it.target).isEmpty() }

/** Whether the notifications of some app are more visible in [after] than in [before]. */
private fun someShowsMore(before: Restrictions, after: Restrictions): Boolean =
    (before.notificationLevels.chosen.keys + after.notificationLevels.chosen.keys)
        .any {
            after.notificationLevels.of(it) < before.notificationLevels.of(it) ||
                after.notificationLevels.ofInstalled(it) < before.notificationLevels.ofInstalled(it)
        }
