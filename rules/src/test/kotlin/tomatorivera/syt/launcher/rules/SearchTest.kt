package tomatorivera.syt.launcher.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SearchTest {
    private val names = listOf("Cámara", "Instagram", "WhatsApp", "Niño Ñandú")

    private val index = SearchIndex(names) { it }

    private fun search(query: String) = index.matching(query)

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
        assertEquals(names, search("a"))
        assertEquals(listOf("Instagram", "WhatsApp"), search("s"))
        assertEquals(listOf("Instagram"), search("  gram "))
        assertEquals(emptyList<String>(), search("telegram"))
    }

    @Test
    fun theNamesAreReadOnceHoweverMuchIsTyped() {
        var reads = 0
        val counted = SearchIndex(names) { reads++; it }

        counted.matching("c")
        counted.matching("ca")

        assertEquals(names.size, reads)
    }
}
