package tomatorivera.syt.launcher

import java.time.Clock
import tomatorivera.syt.launcher.rules.EntryTracker
import tomatorivera.syt.launcher.rules.Target

/**
 * What the control service knows about reasons: the entries into the targets, and what the reason screen is asking
 * about. It is asking from the moment the screen is launched until it is hidden, a reason is accepted or something else
 * takes the place of the target; meanwhile the events of what it covers are late ones. Used from the main thread only,
 * and kept in memory, so a restarted process asks again.
 */
class ReasonGate(private val clock: Clock) {
    private val entries = EntryTracker()

    /** What the reason screen is asking about (for a site, the host); null when it isn't up nor on its way. */
    var askingAbout: Target? = null
        private set

    /** Whether the reason screen covers [packageName]: the app asked about, or Chrome when it asks about a site. */
    fun covers(packageName: String): Boolean =
        when (val target = askingAbout) {
            null -> false
            is Target.App -> target.packageName == packageName
            is Target.Domain -> ChromeAddressBar.isChrome(packageName)
        }

    fun needsReason(prompt: Target): Boolean = entries.needsReason(prompt, clock.instant())

    /** The reason screen was launched to ask about [target]. */
    fun onAsked(target: Target) {
        askingAbout = target
    }

    /** The reason screen is visible, asking about [prompt]. */
    fun onScreenShown(prompt: Target) {
        // For a site it was launched with the host, which says more than the marked domain the screen has.
        if (askingAbout == null) askingAbout = prompt
    }

    /** The reason screen is gone, or another screen takes its place. */
    fun stopAsking() {
        askingAbout = null
    }

    fun onReasonAccepted(target: Target) {
        entries.onReasonAccepted(target, clock.instant())
        stopAsking()
    }

    fun onForeground(app: Target.App) = entries.onForeground(app, clock.instant())

    fun onSite(sites: Set<Target.Domain>) = entries.onSite(sites, clock.instant())

    /** The user is in no target, so the time out of them starts counting. */
    fun onLeft() {
        stopAsking()
        entries.onLeft(clock.instant())
    }
}
