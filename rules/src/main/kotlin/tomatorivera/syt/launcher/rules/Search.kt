package tomatorivera.syt.launcher.rules

import java.text.Normalizer

private val MARKS = Regex("\\p{Mn}+")

private fun searchKey(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/** The items whose [name] has [query] in it, ignoring case and accents; all of them for a blank query. */
fun <T> List<T>.matching(query: String, name: (T) -> String): List<T> {
    val wanted = searchKey(query.trim())
    return if (wanted.isEmpty()) this else filter { wanted in searchKey(name(it)) }
}
