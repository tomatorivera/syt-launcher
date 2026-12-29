package tomatorivera.syt.launcher.rules

import java.time.LocalDate

/** Why a text is not accepted as a reason (RF-43). */
enum class ReasonError { TooShort, NoSpaces, RepeatedCharacter, DominantCharacter, UsedToday }

/** A character this many times in a row is filler. */
const val MAX_REPEATED_CHARACTERS = 5

/** No character, spaces aside, may be more than this share of the text, in percent. */
const val MAX_CHARACTER_SHARE_PERCENT = 40

private val WHITESPACE = Regex("\\s+")

/** How long [text] is as a reason: without the spaces around it, counting each character once (an emoji is one). */
fun reasonLength(text: String): Int = text.trim().let { it.codePointCount(0, it.length) }

/**
 * What keeps [text] from being accepted, in the order of [ReasonError]; empty when it is accepted. The spaces around
 * it don't count, and upper and lower case are the same character. It can't repeat one of the [previous] reasons
 * written on [today], for any target.
 */
fun validateReason(text: String, minLength: Int, previous: List<Reason>, today: LocalDate): List<ReasonError> {
    val trimmed = text.trim().lowercase()
    val used = previous.filter { it.at.toLocalDate() == today }.mapTo(HashSet()) { comparable(it.text) }
    return listOfNotNull(
        ReasonError.TooShort.takeIf { reasonLength(text) < minLength },
        ReasonError.NoSpaces.takeIf { trimmed.none(Char::isWhitespace) },
        ReasonError.RepeatedCharacter.takeIf { hasLongRun(trimmed) },
        ReasonError.DominantCharacter.takeIf { hasDominantCharacter(trimmed) },
        ReasonError.UsedToday.takeIf { comparable(text) in used },
    )
}

/** What makes two reasons the same one. */
private fun comparable(text: String): String = text.trim().lowercase().replace(WHITESPACE, " ")

private fun hasLongRun(text: String): Boolean {
    var previous = -1
    var run = 0
    return text.codePoints().toArray().any { character ->
        run = if (character == previous) run + 1 else 1
        previous = character
        run >= MAX_REPEATED_CHARACTERS
    }
}

private fun hasDominantCharacter(text: String): Boolean {
    val characters = text.codePoints().toArray().filterNot(Character::isWhitespace)
    val mostCommon = characters.groupingBy { it }.eachCount().values.maxOrNull() ?: return false
    return mostCommon * 100 > characters.size * MAX_CHARACTER_SHARE_PERCENT
}
