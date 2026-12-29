package tomatorivera.syt.launcher

import android.view.accessibility.AccessibilityNodeInfo
import org.robolectric.Shadows.shadowOf

private const val CHROME = ChromeAddressBar.CHROME_PACKAGE

/** Makes Chrome's window, with [address] in its bar, the one the service finds on screen. */
fun ControlService.showsInChrome(address: String, change: AccessibilityNodeInfo.() -> Unit = {}) {
    val bar = AccessibilityNodeInfo().apply {
        packageName = CHROME
        viewIdResourceName = "$CHROME:id/url_bar"
        isEditable = true
        text = address
        change()
    }
    val root = AccessibilityNodeInfo().apply { packageName = CHROME }
    shadowOf(root).addChild(bar)
    shadowOf(this).setRootInActiveWindow(root)
}
