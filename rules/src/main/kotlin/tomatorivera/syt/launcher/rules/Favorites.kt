package tomatorivera.syt.launcher.rules

/**
 * [favorites] (package names, in the order the user chose) with [packageName] moved [offset] places among those that
 * are [shown]: an uninstalled favorite is not on screen, so moving never counts it, and it keeps its place. Moving
 * past either end, or something that isn't shown, changes nothing.
 */
fun movedFavorite(favorites: List<String>, packageName: String, offset: Int, shown: Set<String>): List<String> {
    val visible = favorites.filter { it in shown }
    val from = visible.indexOf(packageName)
    if (from < 0) return favorites
    val to = from + offset
    if (to !in visible.indices) return favorites
    val reordered = visible.toMutableList().apply { add(to, removeAt(from)) }.iterator()
    return favorites.map { if (it in shown) reordered.next() else it }
}

/**
 * [favorites] after the user marked [picked] having started from those [shown]: the unmarked ones leave, the newly
 * marked go at the end, and one that isn't shown, as an uninstalled one, stays where it is.
 */
fun pickedFavorites(favorites: List<String>, picked: List<String>, shown: Set<String>): List<String> =
    favorites.filter { it !in shown || it in picked } + picked.filter { it !in favorites }
