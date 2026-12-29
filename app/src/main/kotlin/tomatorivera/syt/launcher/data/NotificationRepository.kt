package tomatorivera.syt.launcher.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Target

/**
 * Stores where the notifications of each app go, an app without a row being [NotificationLevel.Normal], and the
 * filtered notifications, whose title and text go nowhere but the database (RF-64).
 */
class NotificationRepository(private val dao: NotificationDao) {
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

    /** The filtered notifications, the newest first. */
    val filtered: Flow<List<FilteredNotificationEntity>> = dao.observeFiltered()

    /** Stores [notification], replacing the one with the same key. */
    suspend fun saveFiltered(notification: FilteredNotificationEntity) {
        dao.saveFiltered(notification)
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
