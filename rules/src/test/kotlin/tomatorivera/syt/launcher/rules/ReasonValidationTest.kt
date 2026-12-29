package tomatorivera.syt.launcher.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReasonValidationTest {
    @Test
    fun aReasonShorterThanTheMinimumIsRejected() {
        assertEquals(listOf(ReasonError.TooShort), validateReason("to see it", 10))
        assertEquals(emptyList<ReasonError>(), validateReason("to see it!", 10))
    }

    @Test
    fun theSpacesAroundItDoNotCount() {
        assertEquals(listOf(ReasonError.TooShort), validateReason("   to see it   ", 10))
        assertEquals(9, reasonLength("  to see it \n"))
    }
}
