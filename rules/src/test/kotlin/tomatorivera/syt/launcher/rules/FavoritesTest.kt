package tomatorivera.syt.launcher.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FavoritesTest {
    private val favorites = listOf("a", "b", "c")
    private val all = favorites.toSet()

    @Test
    fun movesOnePlaceUpOrDown() {
        assertEquals(listOf("b", "a", "c"), movedFavorite(favorites, "b", -1, all))
        assertEquals(listOf("a", "c", "b"), movedFavorite(favorites, "b", 1, all))
    }

    @Test
    fun movingPastAnEndChangesNothing() {
        assertEquals(favorites, movedFavorite(favorites, "a", -1, all))
        assertEquals(favorites, movedFavorite(favorites, "c", 1, all))
    }

    @Test
    fun aHiddenFavoriteKeepsItsPlaceAndIsNotCounted() {
        assertEquals(listOf("c", "b", "a"), movedFavorite(favorites, "c", -1, setOf("a", "c")))
    }

    @Test
    fun somethingThatIsNotShownDoesNotMove() {
        assertEquals(favorites, movedFavorite(favorites, "b", -1, setOf("a", "c")))
        assertEquals(favorites, movedFavorite(favorites, "z", 1, all))
    }

    @Test
    fun pickingKeepsTheOrderAddsAtTheEndAndKeepsWhatWasNotOffered() {
        val favorites = listOf("a", "gone", "b")

        assertEquals(listOf("gone", "b", "c"), pickedFavorites(favorites, listOf("c", "b"), shown = setOf("a", "b")))
        assertEquals(favorites, pickedFavorites(favorites, listOf("a", "b"), shown = setOf("a", "b")))
    }
}
