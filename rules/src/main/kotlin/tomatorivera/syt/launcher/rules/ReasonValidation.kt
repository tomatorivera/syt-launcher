package tomatorivera.syt.launcher.rules

/** Why a text is not accepted as a reason. */
enum class ReasonError { TooShort }

/** How long [text] is as a reason: without the spaces around it, counting each character once (an emoji is one). */
fun reasonLength(text: String): Int = text.trim().let { it.codePointCount(0, it.length) }

/** What keeps [text] from being accepted when the minimum is [minLength]; empty when it is accepted. */
fun validateReason(text: String, minLength: Int): List<ReasonError> =
    listOfNotNull(ReasonError.TooShort.takeIf { reasonLength(text) < minLength })
