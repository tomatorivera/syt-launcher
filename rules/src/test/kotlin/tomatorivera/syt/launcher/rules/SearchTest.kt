package tomatorivera.syt.launcher.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SearchTest {
    private val names = listOf("Cámara", "Instagram", "WhatsApp", "Niño Ñandú")

    private fun search(query: String) = names.matching(query) { it }

    @Test
    fun aBlankQueryKeepsEverythingInItsOrder() {
        assertEquals(names, search(""))
        assertEquals(names, search("   "))
    }

    @Test
    fun caseAndAccentsAreIgnoredInBothTheQueryAndTheName() {
        assertEquals(listOf("Cámara"), search("camara"))
        assertEquals(listOf("Cámara"), search("CÁMA"))
        assertEquals(listOf("Niño Ñandú"), search("nino nandu"))
    }

    @Test
    fun anyPartOfTheNameMatchesAndTheEndsOfTheQueryAreTrimmed() {
        assertEquals(listOf("Instagram", "WhatsApp"), search("a").filter { it != "Cámara" && it != "Niño Ñandú" })
        assertEquals(listOf("Instagram"), search("  gram "))
        assertEquals(emptyList<String>(), search("telegram"))
    }
}
