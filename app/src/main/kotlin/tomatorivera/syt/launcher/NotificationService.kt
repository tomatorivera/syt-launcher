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

private const val SUMMARY_WAIT_MS = 1_000L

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

    // The groups that had something besides their summary, and the pending looks at summaries, both by group key.
    private val groupsWithMembers = mutableSetOf<String>()
    private val summaryChecks = mutableMapOf<String, Job>()

    // When each summary arrived, by group key, to log how long it stayed in the panel.
    private val summaryArrivals = mutableMapOf<String, Long>()

    // In the order they arrived, so an update is never stored before what it replaces.
    private val order = Mutex()

    override fun onListenerConnected() {
        log.info(LogComponent.Notifications, "Notification listener connected")
        sytApplication.isNotificationListenerConnected = true
        connection?.cancel()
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
        handle(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (levelOf(sbn) == NotificationLevel.Normal) return
        val group = sbn.groupKey
        if (sbn.isGroupSummary) {
            // The group starts over: a later summary on its own is all the app sent.
            groupsWithMembers -= group
            summaryArrivals -= group
        } else if (sbn.isGroup && panel().any { it.groupKey == group && it.isGroupSummary }) {
            checkSummaryLater(group)
        }
    }

    private fun stop() {
        sytApplication.isNotificationListenerConnected = false
        connection?.cancel()
        connection = null
        levels = NotificationLevels()
        groupsWithMembers.clear()
        summaryChecks.clear()
        summaryArrivals.clear()
    }

    private fun levelOf(posted: StatusBarNotification): NotificationLevel =
        levels.inEffect(Target.App(posted.packageName), syt = Target.App(packageName))

    private fun handle(posted: StatusBarNotification) {
        val level = levelOf(posted)
        if (level == NotificationLevel.Normal) return
        val arrivedAt = SystemClock.uptimeMillis()
        if (posted.isGroupSummary) {
            summaryArrivals[posted.groupKey] = arrivedAt
            checkSummaryLater(posted.groupKey)
            return
        }
        if (posted.isGroup) groupsWithMembers += posted.groupKey
        val action = notificationAction(level, posted.isClearable)
        if (action == NotificationAction.Keep) {
            log.debug(LogComponent.Notifications, "${describe(posted, level)}: left, it can't be dismissed")
            return
        }
        connection?.launch {
            order.withLock { carryOut(action, posted, level, arrivedAt) }
        }
    }

    // Android drops with a summary also what of its group it hasn't delivered yet, so it is looked at after a wait.
    private fun checkSummaryLater(group: String) {
        val scope = connection ?: return
        summaryChecks.remove(group)?.cancel()
        summaryChecks[group] = scope.launch {
            delay(SUMMARY_WAIT_MS)
            order.withLock { checkSummary(group) }
        }
    }

    private suspend fun checkSummary(group: String) {
        val ofGroup = panel().filter { it.groupKey == group }
        val summary = ofGroup.firstOrNull { it.isGroupSummary } ?: return
        val level = levelOf(summary)
        if (level == NotificationLevel.Normal) return
        val hasOthers = ofGroup.any { !it.isGroupSummary }
        if (hasOthers) groupsWithMembers += group
        val action = groupSummaryAction(level, summary.isClearable, hasOthers, group in groupsWithMembers)
        if (action == NotificationAction.Keep) {
            log.debug(LogComponent.Notifications, "${describe(summary, level)}: left, it can't be removed yet")
        } else {
            carryOut(action, summary, level, summaryArrivals[group] ?: SystemClock.uptimeMillis())
        }
    }

    private suspend fun carryOut(
        action: NotificationAction,
        posted: StatusBarNotification,
        level: NotificationLevel,
        arrivedAt: Long,
    ) {
        val what = describe(posted, level)
        val isStored = action == NotificationAction.SaveAndRemove
        // Left in the panel if it can't be stored, so it isn't lost.
        if (isStored && !store(posted, what)) return
        try {
            cancelNotification(posted.key)
            val done = if (isStored) "stored and removed" else "removed"
            log.info(LogComponent.Notifications, "$what: $done after ${SystemClock.uptimeMillis() - arrivedAt} ms")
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
