package tomatorivera.syt.launcher

import android.app.Notification
import android.database.sqlite.SQLiteException
import android.os.BadParcelableException
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tomatorivera.syt.launcher.data.FilteredNotificationEntity
import tomatorivera.syt.launcher.data.storedName
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.NotificationAction
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.NotificationLevels
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.groupSummaryAction
import tomatorivera.syt.launcher.rules.notificationAction

/**
 * How long a group is left, after the last that arrived of what of it goes, before all of that is taken off the panel at
 * once (#96). The aim is to do it before SystemUI draws the group: by its source for Android 13 (GroupCoalescer), it
 * holds a group until 200 ms pass without news of it, 500 ms at most, and draws the rest of it if one of it is taken off
 * meanwhile. On a moto g52, the messages of WhatsApp Business leave with no icon seen. Android also drops with a summary
 * what of its group it hasn't posted yet, so this is also what an app has to post the rest of a group after its summary:
 * the longer, the safer.
 */
internal const val GROUP_WAIT_MS = 150L

/**
 * Takes the notifications of the apps that are not Normal off Android's panel, storing those of the filtered ones.
 * What the domain says is done with each, also with those already there when it connects, when a level changes or when
 * the list of apps does: until an app is in it, its default level can't be told, so its notifications stay.
 * Their title and text are never logged (RF-64).
 */
class NotificationService : NotificationListenerService() {
    private val log get() = DiagnosticLog.current

    // Only the main thread touches these.
    private var connection: CoroutineScope? = null
    private var levels = NotificationLevels()

    /** One that arrived. */
    private class Arrival(val at: Long)

    /** A notification already stored if it has to be, ready to leave the panel. */
    private class Leaving(
        val posted: StatusBarNotification,
        val level: NotificationLevel,
        val isStored: Boolean,
        val arrivedAt: Long,
    )

    private class Group {
        /** Whether it had something besides its summary. */
        var hasHadMembers = false
        var look: Job? = null

        /** What leaves with the group, by notification key. */
        val leaving = mutableMapOf<String, Leaving>()

        /** Whether its summary was left for the others of the group. */
        var isSummaryHeld = false
        var summaryArrivedAt: Long? = null
        var lastArrivedAt: Long? = null

        /** Once its summary is gone, a later one on its own is all the app sent. */
        fun startOver() {
            hasHadMembers = leaving.isNotEmpty()
            isSummaryHeld = false
            summaryArrivedAt = null
        }
    }

    // By group key.
    private val groups = mutableMapOf<String, Group>()

    // The last that arrived of each notification, by its key.
    private val latest = mutableMapOf<String, Arrival>()

    // In the order they arrived, so an update is never stored before what it replaces.
    private val order = Mutex()

    override fun onListenerConnected() {
        log.info(LogComponent.Notifications, "Notification listener connected")
        sytApplication.isNotificationListenerConnected = true
        reset()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        connection = scope
        scope.launch { purgeExpired() }
        scope.launch {
            val apps = sytApplication.appListCache.apps.map { list ->
                list.orEmpty().mapTo(mutableSetOf()) { Target.App(it.packageName) }
            }
            combine(sytApplication.notificationRepository.levels, apps) { stored, withIcon ->
                stored.copy(appsWithIcon = withIcon)
            }.distinctUntilChanged()
                .collect { current ->
                    levels = current
                    // With nothing to hide there is nothing to do with them, so they aren't even asked for.
                    if (current.canHideSome) panel().forEach(::handle)
                }
        }
    }

    override fun onListenerDisconnected() {
        log.info(LogComponent.Notifications, "Notification listener disconnected")
        stop()
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.isGroup) logArrival(sbn)
        handle(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        latest -= sbn.key
        val group = groups[sbn.groupKey] ?: return
        group.leaving -= sbn.key
        if (sbn.isGroupSummary) {
            group.startOver()
        } else if (group.isSummaryHeld) {
            // With the wait too: what takes its place may not be posted yet.
            lookAtGroup(sbn.groupKey)
        }
    }

    private fun stop() {
        sytApplication.isNotificationListenerConnected = false
        reset()
        levels = NotificationLevels()
    }

    /** Ends what is under way and forgets what has arrived. */
    private fun reset() {
        connection?.cancel()
        connection = null
        groups.clear()
        latest.clear()
    }

    /** To measure on the phone how far apart the parts of a group arrive. */
    private fun logArrival(posted: StatusBarNotification) {
        val level = levelOf(posted)
        if (level == NotificationLevel.Normal) return
        val group = groups.getOrPut(posted.groupKey) { Group() }
        val now = SystemClock.uptimeMillis()
        val since = group.lastArrivedAt?.let { "${now - it} ms after the previous one" } ?: "first"
        group.lastArrivedAt = now
        log.debug(LogComponent.Notifications, "${describe(posted, level)}: arrived in its group, $since")
    }

    private fun levelOf(posted: StatusBarNotification): NotificationLevel =
        levels.inEffect(Target.App(posted.packageName), syt = Target.App(packageName))

    private fun handle(posted: StatusBarNotification) {
        val arrival = Arrival(SystemClock.uptimeMillis())
        latest[posted.key] = arrival
        // What was ready to leave under its key is an older version.
        groups[posted.groupKey]?.leaving?.remove(posted.key)
        val level = levelOf(posted)
        if (level == NotificationLevel.Normal) return
        val action = notificationAction(level, posted.isClearable)
        val isInGroup = posted.isGroup || posted.isGroupSummary
        val group = if (isInGroup) groups.getOrPut(posted.groupKey) { Group() } else null
        // What isn't leaving doesn't postpone the look.
        if (group != null && action != NotificationAction.Keep) lookAtGroup(posted.groupKey)
        if (posted.isGroupSummary) {
            group?.summaryArrivedAt = arrival.at
            return
        }
        group?.hasHadMembers = true
        if (action == NotificationAction.Keep) {
            log.debug(LogComponent.Notifications, "${describe(posted, level)}: left, it can't be dismissed")
            return
        }
        connection?.launch {
            order.withLock {
                val ready = readyToLeave(action, posted, level, arrival.at) ?: return@withLock
                // Only the latest one may make its key leave: an older one could take a newer one off unsaved.
                if (latest[posted.key] !== arrival) return@withLock
                if (group == null) takeOffPanel(ready) else group.leaving[posted.key] = ready
            }
        }
    }

    // In place of the pending look, if any. The lock is taken after what arrived before it has been stored.
    private fun lookAtGroup(key: String) {
        val scope = connection ?: return
        val group = groups[key] ?: return
        group.isSummaryHeld = false
        group.look?.cancel()
        group.look = scope.launch {
            delay(GROUP_WAIT_MS)
            order.withLock { takeOff(key) }
        }
    }

    /** Takes off the panel what of the group [key] is ready to leave and, if nothing else of it stays, its summary. */
    private suspend fun takeOff(key: String) {
        val group = groups[key] ?: return
        // A level may have changed to Normal during the wait.
        val gone = group.leaving.filterValues { levelOf(it.posted) != NotificationLevel.Normal }
        group.leaving.clear()
        gone.values.forEach(::takeOffPanel)
        val ofGroup = panel().filter { it.groupKey == key }
        val summary = ofGroup.firstOrNull { it.isGroupSummary } ?: return
        val level = levelOf(summary)
        if (level == NotificationLevel.Normal) return
        // Those just removed may still be listed.
        if (ofGroup.any { !it.isGroupSummary && it.key !in gone }) {
            group.hasHadMembers = true
            group.isSummaryHeld = true
        }
        val action = groupSummaryAction(level, summary.isClearable, group.isSummaryHeld, group.hasHadMembers)
        if (action == NotificationAction.Keep) {
            log.debug(LogComponent.Notifications, "${describe(summary, level)}: left, it can't be removed yet")
            return
        }
        val arrivedAt = group.summaryArrivedAt ?: SystemClock.uptimeMillis()
        takeOffPanel(readyToLeave(action, summary, level, arrivedAt) ?: return)
    }

    /** Stores [posted] if [action] says so. Null if it couldn't be: it is left in the panel, so it isn't lost. */
    private suspend fun readyToLeave(
        action: NotificationAction,
        posted: StatusBarNotification,
        level: NotificationLevel,
        arrivedAt: Long,
    ): Leaving? {
        val mustStore = action == NotificationAction.SaveAndRemove
        if (mustStore && !store(posted, describe(posted, level))) return null
        return Leaving(posted, level, isStored = mustStore, arrivedAt)
    }

    private fun takeOffPanel(one: Leaving) {
        val what = describe(one.posted, one.level)
        try {
            cancelNotification(one.posted.key)
            val done = if (one.isStored) "stored and removed" else "removed"
            log.info(LogComponent.Notifications, "$what: $done after ${SystemClock.uptimeMillis() - one.arrivedAt} ms")
        } catch (e: SecurityException) {
            log.error(LogComponent.Notifications, "$what: not removed, access lost", e)
        }
    }

    /** What is in the panel, nothing if Android no longer lets this listener see it. */
    private fun panel(): List<StatusBarNotification> =
        try {
            activeNotifications?.toList().orEmpty()
        } catch (e: SecurityException) {
            log.error(LogComponent.Notifications, "Notification access lost, the panel can't be read", e)
            emptyList()
        }

    private fun describe(posted: StatusBarNotification, level: NotificationLevel): String {
        val summary = if (posted.isGroupSummary) ", group summary" else ""
        return "Notification of ${posted.packageName}, level ${level.storedName}$summary"
    }

    private suspend fun purgeExpired() {
        try {
            sytApplication.notificationRepository.purgeExpired()
        } catch (e: SQLiteException) {
            log.error(LogComponent.Database, "Could not delete the expired notifications", e)
        }
    }

    private suspend fun store(posted: StatusBarNotification, what: String): Boolean =
        try {
            sytApplication.notificationRepository.savePosted(
                FilteredNotificationEntity(
                    key = posted.key,
                    packageName = posted.packageName,
                    title = posted.notification.titleText(),
                    text = posted.notification.bodyText(),
                    postedAt = posted.postTime,
                    storedAt = sytApplication.clock.instant().toEpochMilli(),
                ),
                link = posted.notification.contentIntent,
                incoming = posted.notification.conversationMessages(getString(R.string.filtered_message_without_text)),
            )
            true
        } catch (e: SQLiteException) {
            log.error(LogComponent.Database, "$what: could not be stored", e)
            false
        } catch (e: BadParcelableException) {
            logUnreadable(what, e)
        } catch (e: ClassCastException) {
            logUnreadable(what, e)
        }

    // Without the exception itself: its message can quote the content (RF-64).
    private fun logUnreadable(what: String, e: Exception): Boolean {
        log.error(LogComponent.Notifications, "$what: could not be read (${e.javaClass.simpleName})")
        return false
    }
}

private val StatusBarNotification.isGroupSummary: Boolean
    get() = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
