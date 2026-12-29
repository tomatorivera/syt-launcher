package tomatorivera.syt.launcher.rules

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReasonValidationTest {
    private val today = LocalDate.of(2026, 12, 15)

    private fun validate(text: String, minLength: Int = 10, previous: List<Reason> = emptyList()) =
        validateReason(text, minLength, previous, today)

    private fun written(text: String, at: LocalDateTime) = Reason(Target.App("com.instagram.android"), text, at)

    private val accepted = emptyList<ReasonError>()

    @Test
    fun aSentenceWithTheMinimumLengthIsAccepted() {
        assertEquals(accepted, validate("quiero ver si me respondieron", 29))
    }

    @Test
    fun aReasonShorterThanTheMinimumIsRejected() {
        assertEquals(listOf(ReasonError.TooShort), validate("to see it"))
        assertEquals(accepted, validate("to see it!"))
        assertEquals(listOf(ReasonError.TooShort), validate("to see it!", 500))
    }

    @Test
    fun theSpacesAroundItDoNotCountForTheLengthNorAsItsSpace() {
        assertEquals(listOf(ReasonError.TooShort), validate("   to see it   "))
        assertEquals(listOf(ReasonError.NoSpaces), validate("  abcdefghij  "))
        assertEquals(9, reasonLength("  to see it \n"))
    }

    @Test
    fun aTextWithoutSpacesIsRejected() {
        assertEquals(listOf(ReasonError.NoSpaces), validate("averaversimeescribieron"))
    }

    @Test
    fun aLineBreakIsASpace() {
        assertEquals(accepted, validate("ver algo\npendiente"))
    }

    @Test
    fun aCharacterFiveTimesInARowIsRejected() {
        assertEquals(accepted, validate("going to find the meeeeting notes"))
        assertEquals(listOf(ReasonError.RepeatedCharacter), validate("going to find the meeeeeting notes"))
        assertEquals(listOf(ReasonError.RepeatedCharacter), validate("going to find the meEeEeting notes"))
    }

    @Test
    fun aCharacterOverFortyPercentOfTheTextWithoutSpacesIsRejected() {
        // "a" is 4 of the 10 characters, exactly 40 %; then 5 of 10.
        assertEquals(accepted, validate("ab ac ad ae fg"))
        assertEquals(listOf(ReasonError.DominantCharacter), validate("ab ac ad ae af"))
    }

    @Test
    fun severalFailuresAreAllReported() {
        assertEquals(
            listOf(ReasonError.TooShort, ReasonError.NoSpaces, ReasonError.RepeatedCharacter, ReasonError.DominantCharacter),
            validate("aaaaaa"),
        )
    }

    @Test
    fun aReasonAlreadyUsedTodayIsRejectedWhateverItsCaseAndSpacing() {
        val previous = listOf(written("Answer a friend", today.atStartOfDay()))

        assertEquals(listOf(ReasonError.UsedToday), validate("  answer   A FRIEND ", previous = previous))
        assertEquals(accepted, validate("answer a friend again", previous = previous))
    }

    @Test
    fun theSameReasonAsYesterdaysIsAccepted() {
        val previous = listOf(written("answer a friend", today.minusDays(1).atTime(23, 59)))

        assertEquals(accepted, validate("answer a friend", previous = previous))
    }
}
