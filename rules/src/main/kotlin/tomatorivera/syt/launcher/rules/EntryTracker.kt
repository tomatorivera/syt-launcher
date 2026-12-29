package tomatorivera.syt.launcher.rules

import java.time.Duration
import java.time.Instant

/** Coming back to a target after more than this out of it is a new entry. */
val ENTRY_GAP: Duration = Duration.ofMinutes(5)

/**
 * Follows the entries into the targets with a reason prompt, from facts told with their time: which app and sites the
 * user is in, that they left, and that a reason was accepted. It answers whether a target needs a reason now. A site
 * shown in a browser keeps the browser in: both are targets of their own. State is kept in memory only.
 */
class EntryTracker {
    private var app: Target.App? = null
    private var sites = emptySet<Target.Domain>()

    // The targets with an accepted reason, and when the user left each; null while inside, which never expires.
    private val leftAt = HashMap<Target, Instant?>()

    /** [app] came to the foreground. Staying in the same app keeps the sites known in it. */
    fun onForeground(app: Target.App, at: Instant) {
        if (app != this.app) sites = emptySet()
        this.app = app
        update(at)
    }

    /** The browser in the foreground shows a site that counts as using [sites] (none for any other page). */
    fun onSite(sites: Set<Target.Domain>, at: Instant) {
        this.sites = sites
        update(at)
    }

    /** The user is in no target: another screen came up or the screen turned off. */
    fun onLeft(at: Instant) {
        app = null
        sites = emptySet()
        update(at)
    }

    fun onReasonAccepted(target: Target, at: Instant) {
        leftAt[target] = at
        update(at)
    }

    fun needsReason(target: Target, at: Instant): Boolean = target !in leftAt || hasExpired(leftAt[target], at)

    private fun update(at: Instant) {
        val present: Set<Target> = sites + listOfNotNull(app)
        val entries = leftAt.iterator()
        while (entries.hasNext()) {
            val entry = entries.next()
            val left = entry.value
            when {
                entry.key !in present -> if (left == null) entry.setValue(at)
                hasExpired(left, at) -> entries.remove()
                else -> entry.setValue(null)
            }
        }
    }

    private fun hasExpired(left: Instant?, at: Instant): Boolean = left != null && Duration.between(left, at) > ENTRY_GAP
}
