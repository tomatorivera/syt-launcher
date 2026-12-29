package tomatorivera.syt.launcher.data

import android.app.PendingIntent
import android.database.sqlite.SQLiteException
import java.time.Clock
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.expiryCutoff

/**
 * Stores where the notifications of each app go, an app without a row being [NotificationLevel.Normal], and the
 * filtered notifications, whose title and text go nowhere but the database (RF-64). The link that opens each one is
 * only kept in memory, so it doesn't survive a restart, and only while the notification is stored.
 */
class NotificationRepository(
    private val dao: NotificationDao,
    private val clock: Clock,
    private val retentionDays: () -> Int,
) {
    val levels: Flow<Map<Target.App, NotificationLevel>> = dao.observeLevels().map(::toLevels)

    /** The levels now, for a change that reads and writes them in one transaction. */
    suspend fun currentLevels(): Map<Target.App, NotificationLevel> = toLevels(dao.levels())

    suspend fun setLevel(app: Target.App, level: NotificationLevel) {
        if (level == NotificationLevel.Normal) {
            dao.deleteLevel(app.packageName)
        } else {
            dao.saveLevel(NotificationLevelEntity(app.packageName, level.storedName))
        }
    }

    // By notification key. Changed together with what is stored, one change at a time.
    private val links = ConcurrentHashMap<String, PendingIntent>()
    private val changing = Mutex()

    /** What opens the content of the stored notification [key], if it is still known. */
    fun linkOf(key: String): PendingIntent? = links[key]

    /** The filtered notifications stored after [cutoff], the newest posted first. */
    fun filtered(cutoff: Instant): Flow<List<FilteredNotificationEntity>> = dao.observeFiltered(cutoff.toEpochMilli())

    /** Stores [notification], replacing the one with the same key, and deletes the expired ones. */
    suspend fun saveFiltered(notification: FilteredNotificationEntity, link: PendingIntent? = null) {
        changing.withLock {
            dao.saveFiltered(notification)
            if (link == null) links.remove(notification.key) else links[notification.key] = link
            // It is stored by now: failing to delete the others must not say otherwise.
            try {
                deleteExpired()
            } catch (e: SQLiteException) {
                DiagnosticLog.current.error(LogComponent.Database, "Could not delete the expired notifications", e)
            }
        }
    }

    suspend fun discard(key: String) {
        changing.withLock {
            dao.deleteFiltered(key)
            links.remove(key)
        }
    }

    /** Discards the notifications in [shown], each a key and when it was stored: not one stored again since. */
    suspend fun discardAll(shown: List<Pair<String, Long>>) {
        changing.withLock {
            shown.forEach { (key, storedAt) -> dao.deleteFilteredStoredAt(key, storedAt) }
            forgetLinksOfDeleted()
        }
    }

    /** Deletes what has been kept for longer than the retention chosen. */
    suspend fun purgeExpired() {
        changing.withLock { deleteExpired() }
    }

    private suspend fun deleteExpired() {
        // The first read of the retention goes to disk.
        val days = withContext(Dispatchers.IO) { retentionDays() }
        dao.deleteFilteredUpTo(expiryCutoff(clock.instant(), days).toEpochMilli())
        forgetLinksOfDeleted()
    }

    private suspend fun forgetLinksOfDeleted() {
        if (links.isNotEmpty()) links.keys.retainAll(dao.filteredKeys().toSet())
    }

    private fun toLevels(rows: List<NotificationLevelEntity>): Map<Target.App, NotificationLevel> =
        rows.associate { Target.App(it.packageName) to notificationLevelOf(it.level) }
}

/** How a level is written in the database and in stored operations. */
val NotificationLevel.storedName: String
    get() = when (this) {
        NotificationLevel.Normal -> "normal"
        NotificationLevel.Filtered -> "filtered"
        NotificationLevel.Ignored -> "ignored"
    }

fun notificationLevelOf(storedName: String): NotificationLevel =
    requireNotNull(NotificationLevel.entries.firstOrNull { it.storedName == storedName }) {
        "Unknown notification level: $storedName"
    }
