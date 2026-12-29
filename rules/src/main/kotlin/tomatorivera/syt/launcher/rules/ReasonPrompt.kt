package tomatorivera.syt.launcher.rules

import java.time.LocalDateTime

/** A fixed mark on a target, without schedule, that requires writing a reason on each entry. It never lifts a block. */
data class ReasonPrompt(val target: Target)

/** The range the minimum length of a reason can be set to, and its value until the user changes it. */
val MIN_REASON_LENGTH_RANGE = 10..500

const val DEFAULT_MIN_REASON_LENGTH = 50

fun isValidMinReasonLength(length: Int): Boolean = length in MIN_REASON_LENGTH_RANGE

/** What the user wrote to justify an entry into [target], and when. */
data class Reason(val target: Target, val text: String, val at: LocalDateTime)
