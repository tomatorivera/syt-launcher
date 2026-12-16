package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import java.time.LocalDateTime

/** What the block screen needs to show, carried in the intent that opens it. */
data class BlockRequest(
    val packageName: String,
    val causeNames: List<String>,
    /** Null when the target is not released within the next week. */
    val releasesAt: LocalDateTime?,
    /** `uptimeMillis` of the accessibility event that triggered the block, to measure how long showing it took. */
    val eventUptimeMillis: Long,
) {
    fun toIntent(context: Context): Intent =
        Intent(context, BlockScreenActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            .putExtra(EXTRA_PACKAGE, packageName)
            .putExtra(EXTRA_CAUSE_NAMES, causeNames.toTypedArray())
            .putExtra(EXTRA_RELEASES_AT, releasesAt?.toString())
            .putExtra(EXTRA_EVENT_UPTIME, eventUptimeMillis)

    companion object {
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_CAUSE_NAMES = "cause_names"
        private const val EXTRA_RELEASES_AT = "releases_at"
        private const val EXTRA_EVENT_UPTIME = "event_uptime"

        /** The request carried by [intent], or null if it is incomplete. */
        fun from(intent: Intent): BlockRequest? {
            val packageName = intent.getStringExtra(EXTRA_PACKAGE) ?: return null
            val releasesAt = intent.getStringExtra(EXTRA_RELEASES_AT)?.let(LocalDateTime::parse)
            return BlockRequest(
                packageName = packageName,
                causeNames = intent.getStringArrayExtra(EXTRA_CAUSE_NAMES).orEmpty().toList(),
                releasesAt = releasesAt,
                eventUptimeMillis = intent.getLongExtra(EXTRA_EVENT_UPTIME, 0L),
            )
        }
    }
}
