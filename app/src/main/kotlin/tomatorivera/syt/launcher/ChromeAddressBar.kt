package tomatorivera.syt.launcher

import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads the address bar of Chrome from the node tree of its window, and remembers whether the last read found it
 * (for the report). It only reads the one node of the bar: nothing else of the page is looked at, and what it reads is
 * handed to the caller, never kept or logged here.
 *
 * Chrome's own ids are the part that can break with an update (docs/SRS-launcher.md §10): the bar is looked up by its id,
 * and if that fails, as the editable field inside the top toolbar.
 */
open class ChromeAddressBar {
    /** What a read found. */
    sealed interface Reading {
        /** Neither way of looking found the bar. */
        data object NotFound : Reading

        /** The bar has the focus: the user is typing, and what is in it is not an address yet. */
        data object Typing : Reading

        /** The bar's text, which can be null or empty (a new tab) or not an address at all. */
        data class Address(val text: String?) : Reading
    }

    /** Whether the last [read] found the bar; null before any. */
    @Volatile
    var lastReadWorked: Boolean? = null
        private set

    fun read(root: AccessibilityNodeInfo): Reading {
        val bar = byViewId(root) ?: inToolbar(root)
        lastReadWorked = bar != null
        return when {
            bar == null -> Reading.NotFound
            bar.isFocused -> Reading.Typing
            else -> Reading.Address(bar.text?.toString())
        }
    }

    /** The nodes under [root] with the view id [id]; open so that tests, whose nodes can't be searched, can walk the tree. */
    protected open fun findById(root: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> =
        root.findAccessibilityNodeInfosByViewId(id)

    private fun byViewId(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        findById(root, URL_BAR_ID).firstOrNull()

    /** The fallback: the first editable field inside the toolbar, which is where the bar is whatever its id. */
    private fun inToolbar(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        findById(root, TOOLBAR_ID).firstNotNullOfOrNull(::firstEditable)

    private fun firstEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (index in 0 until node.childCount) {
            val found = node.getChild(index)?.let(::firstEditable)
            if (found != null) return found
        }
        return null
    }

    companion object {
        const val CHROME_PACKAGE = "com.android.chrome"
        private const val URL_BAR_ID = "$CHROME_PACKAGE:id/url_bar"
        private const val TOOLBAR_ID = "$CHROME_PACKAGE:id/toolbar"
    }
}
