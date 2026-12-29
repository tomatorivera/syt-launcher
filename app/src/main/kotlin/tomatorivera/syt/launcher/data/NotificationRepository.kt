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
import org.json.JSONException
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.ConversationMessage
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.NotificationLevels
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.conversationText
import tomatorivera.syt.launcher.rules.expiryCutoff
import tomatorivera.syt.launcher.rules.mergeConversation

/**
 * Stores where the notifications of each app go, as [NotificationLevels] describes it, and the
 * filtered notifications, whose title and text go nowhere but the database (RF-64). The link that opens each one is
 * only kept in memory, so it doesn't survive a restart, and only while the notification is stored.
 */
class NotificationRepository(
    private val dao: NotificationDao,
    private val clock: Clock,
    private val retentionDays: () -> Int,
) {
    val levels: Flow<NotificationLevels> = dao.observeLevels().map(::toLevels)

    /** The levels now, for a change that reads and writes them in one transaction. */
    suspend fun currentLevels(): NotificationLevels = toLevels(dao.levels())

    suspend fun setLevel(app: Target.App, level: NotificationLevel) {
        if (app in currentLevels().with(app, level).chosen) {
            dao.saveLevel(NotificationLevelEntity(app.packageName, level.storedName))
        } else {
            clearLevel(app)
        }
    }

    suspend fun clearLevel(app: Target.App) = dao.deleteLevel(app.packageName)

    /** Stores what the initial choice left, [levels]; in one transaction with reading what it was made on. */
    suspend fun saveInitialChoice(levels: NotificationLevels) {
        levels.chosen.forEach { (app, level) -> dao.saveLevel(NotificationLevelEntity(app.packageName, level.storedName)) }
        dao.saveInitialChoice(InitialNotificationChoiceEntity(id = 1, madeAt = clock.instant().toEpochMilli()))
    }

    /** For the test build only: as if the initial choice had never been made. */
    suspend fun forgetInitialChoice() {
        dao.deleteInitialChoice()
        // Without the choice they say nothing, and they would be kept by the next one.
        dao.deleteLevelsAt(NotificationLevel.Normal.storedName)
    }

    // By notification key. Changed together with what is stored, one change at a time.
    private val links = ConcurrentHashMap<String, PendingIntent>()
    private val changing = Mutex()

    // Off the caller's thread, so that the change under way never waits for a busy main thread to let the next one in.
    private suspend fun oneAtATime(change: suspend () -> Unit) = withContext(Dispatchers.IO) { changing.withLock { change() } }

    /** What opens the content of the stored notification [key], if it is still known. */
    fun linkOf(key: String): PendingIntent? = links[key]

    /** The filtered notifications stored after [cutoff], the newest posted first. */
    fun filtered(cutoff: Instant): Flow<List<FilteredNotificationEntity>> = dao.observeFiltered(cutoff.toEpochMilli())

    /** Stores [notification] as it is, replacing the one with the same key, and deletes the expired ones. */
    suspend fun saveFiltered(notification: FilteredNotificationEntity, link: PendingIntent? = null) {
        oneAtATime { replace(notification, link) }
    }

    /**
     * Stores a notification just taken off the panel, which brings [incoming] messages. As [saveFiltered], except that
     * the messages of the stored conversation with its key are kept. One that can't be read starts again.
     */
    suspend fun savePosted(
        notification: FilteredNotificationEntity,
        incoming: List<ConversationMessage>,
        link: PendingIntent? = null,
    ) {
        oneAtATime { replace(withConversation(notification, incoming), link) }
    }

    private suspend fun replace(notification: FilteredNotificationEntity, link: PendingIntent?) {
        dao.saveFiltered(notification)
        if (link == null) links.remove(notification.key) else links[notification.key] = link
        // It is stored by now: failing to delete the others must not say otherwise.
        try {
            deleteExpired()
        } catch (e: SQLiteException) {
            DiagnosticLog.current.error(LogComponent.Database, "Could not delete the expired notifications", e)
        }
    }

    /** Discards the notifications in [shown], each a key and when it was stored: not one stored again since. */
    suspend fun discardAll(shown: List<Pair<String, Long>>) {
        oneAtATime {
            shown.forEach { (key, storedAt) -> dao.deleteFilteredStoredAt(key, storedAt) }
            forgetLinksOfDeleted()
        }
    }

    /** Deletes what has been kept for longer than the retention chosen. */
    suspend fun purgeExpired() {
        oneAtATime { deleteExpired() }
    }

    private suspend fun withConversation(
        notification: FilteredNotificationEntity,
        incoming: List<ConversationMessage>,
    ): FilteredNotificationEntity {
        // An expired one that is still there is no longer part of the conversation.
        val cutoff = cutoff()
        val previous = dao.filtered(notification.key)?.takeIf { it.storedAt > cutoff }
        val messages = mergeConversation(
            stored = messagesToContinue(previous),
            incoming = incoming,
            plainText = notification.text,
            postedAt = Instant.ofEpochMilli(notification.postedAt),
        )
        if (messages.isEmpty()) return notification
        return notification.copy(text = conversationText(messages), messages = encodeConversation(messages))
    }

    /**
     * The messages of the stored [notification], to show them; none if they can't be read. Its row is read again each
     * time the list changes, so that is logged once.
     */
    fun messagesToShow(notification: FilteredNotificationEntity): List<ConversationMessage> =
        try {
            decodeConversation(notification.messages)
        } catch (e: JSONException) {
            if (unreadable.add(notification.key to notification.storedAt)) {
                logUnreadable(notification.packageName, e, "showing its text only")
            }
            emptyList()
        }

    // The rows already logged as unreadable, each a key and when it was stored.
    private val unreadable = ConcurrentHashMap.newKeySet<Pair<String, Long>>()

    /**
     * The messages of [previous] that a new notification adds to; none if there are none or they can't be read, or the
     * chat would not be updated again until it expired.
     */
    private fun messagesToContinue(previous: FilteredNotificationEntity?): List<ConversationMessage> =
        try {
            decodeConversation(previous?.messages.orEmpty())
        } catch (e: JSONException) {
            logUnreadable(previous?.packageName, e, "starting it again")
            emptyList()
        }

    // Without the exception itself: its message can quote the content (RF-64).
    private fun logUnreadable(packageName: String?, e: JSONException, consequence: String) =
        DiagnosticLog.current.error(
            LogComponent.Database,
            "A stored conversation of $packageName could not be read (${e.javaClass.simpleName}), $consequence",
        )

    private suspend fun cutoff(): Long {
        // The first read of the retention goes to disk.
        val days = withContext(Dispatchers.IO) { retentionDays() }
        return expiryCutoff(clock.instant(), days).toEpochMilli()
    }

    private suspend fun deleteExpired() {
        dao.deleteFilteredUpTo(cutoff())
        forgetLinksOfDeleted()
    }

    private suspend fun forgetLinksOfDeleted() {
        if (links.isNotEmpty()) links.keys.retainAll(dao.filteredKeys().toSet())
    }

    private fun toLevels(rows: List<NotificationLevelRow>): NotificationLevels =
        NotificationLevels(
            chosen = rows.mapNotNull { row ->
                val packageName = row.packageName ?: return@mapNotNull null
                val level = requireNotNull(row.level) { "A stored level of $packageName is empty" }
                Target.App(packageName) to notificationLevelOf(level)
            }.toMap(),
            isInitialChoiceMade = rows.any { it.packageName == null },
        )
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
