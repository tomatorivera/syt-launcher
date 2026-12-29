package tomatorivera.syt.launcher

import android.view.accessibility.AccessibilityNodeInfo
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.hostOfAddressBarText

/**
 * Follows the site Chrome shows: reads its address bar and says which host is worth evaluating, which is the one that
 * is new since the last time. The host is only kept in memory, to tell that it changed, and is never logged or stored
 * (RF-64). One instance per connection of the control service, so the missing-bar warning is once per connection.
 */
class ChromeSiteWatcher(private val addressBar: ChromeAddressBar) {
    private var lastHost: String? = null

    /** The host of the last page read from the address bar, or null when that page had none. */
    var shownHost: String? = null
        private set

    private var warnedAboutMissingBar = false

    /** Chrome came back to the front showing whatever site it had, which has to be looked at again. */
    fun forgetHost() {
        lastHost = null
    }

    /**
     * The host shown in Chrome's [root] window, or null when there is nothing to evaluate: the bar isn't there (warned
     * about once), the user is typing in it, the text isn't an address, or the host is the same as the last one read
     * (unless [force]: the rules or the time may have changed under it).
     */
    fun hostToEvaluate(root: AccessibilityNodeInfo, force: Boolean): String? {
        when (val reading = addressBar.read(root)) {
            ChromeAddressBar.Reading.NotFound -> {
                warnAboutMissingBar()
                return null
            }
            ChromeAddressBar.Reading.Typing -> return null
            is ChromeAddressBar.Reading.Address -> {
                val host = reading.text?.let(::hostOfAddressBarText)
                shownHost = host
                if (host == lastHost && !force) return null
                lastHost = host
                return host
            }
        }
    }

    private fun warnAboutMissingBar() {
        if (warnedAboutMissingBar) return
        warnedAboutMissingBar = true
        DiagnosticLog.current.warn(LogComponent.Accessibility, "Chrome is in the foreground but its address bar was not found")
    }
}
