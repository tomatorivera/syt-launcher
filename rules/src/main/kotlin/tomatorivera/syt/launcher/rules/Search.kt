package tomatorivera.syt.launcher.rules

import java.text.Normalizer

private val MARKS = Regex("\\p{Mn}+")

private fun searchKey(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/** [items] that can be searched by [name], which is prepared once and not with every letter typed. */
class SearchIndex<T>(private val items: List<T>, name: (T) -> String) {
    private val keys = items.map { searchKey(name(it)) }

    /** The items whose name has [query] in it, ignoring case and accents; all of them for a blank query. */
    fun matching(query: String): List<T> {
        val wanted = searchKey(query.trim())
        return if (wanted.isEmpty()) items else items.filterIndexed { index, _ -> wanted in keys[index] }
    }
}
