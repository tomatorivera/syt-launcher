package tomatorivera.syt.launcher

import android.content.Intent
import androidx.core.net.toUri

/**
 * The intent behind "Abrir pestaña nueva": Chrome opens [NEUTRAL_URL] in a new tab, so the tab that stayed on the blocked
 * site is no longer the one in front. It is one function so that the method is easy to swap if Chrome changes how it
 * treats the intent: the URL, the extra and the package are the only things that matter.
 */
fun chromeNewTabIntent(): Intent =
    Intent(Intent.ACTION_VIEW, NEUTRAL_URL.toUri())
        .setPackage(ChromeAddressBar.CHROME_PACKAGE)
        .putExtra(EXTRA_CREATE_NEW_TAB, true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** A page that no rule is likely to block. */
private const val NEUTRAL_URL = "https://www.google.com/"

/** Chrome's extra for opening the URL of a VIEW intent in a new tab instead of reusing the current one. */
private const val EXTRA_CREATE_NEW_TAB = "com.android.chrome.create_new_tab"
