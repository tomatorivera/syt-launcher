package tomatorivera.syt.launcher

import android.app.Notification
import android.database.sqlite.SQLiteException
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tomatorivera.syt.launcher.data.FilteredNotificationEntity
import tomatorivera.syt.launcher.data.storedName
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.NotificationAction
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.notificationAction

/**
 * Takes the notifications of the apps that are not Normal off Android's panel, storing those of the filtered ones.
 * What the domain says is done with each, also with those already there when it connects or when a level changes.
 * Their title and text are never logged (RF-64).
 */
class NotificationService : NotificationListenerService() {
    private val log get() = DiagnosticLog.current

    // Only the main thread touches these.
    private var connection: CoroutineScope? = null
    private var levels = emptyMap<Target.App, NotificationLevel>()

    // In the order they arrived, so an update is never stored before what it replaces.
    private val order = Mutex()

    override fun onListenerConnected() {
        log.info(LogComponent.Notifications, "Notification listener connected")
        sytApplication.isNotificationListenerConnected = true
        connection?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        connection = scope
        scope.launch {
            sytApplication.notificationRepository.levels.distinctUntilChanged().collect { current ->
                levels = current
                // Without levels there is nothing to do with them, so they aren't even asked for.
                if (current.isNotEmpty()) activeNotifications.orEmpty().forEach(::handle)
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

    private fun stop() {
        sytApplication.isNotificationListenerConnected = false
        connection?.cancel()
        connection = null
        levels = emptyMap()
    }

    private fun handle(posted: StatusBarNotification) {
        val level = levels[Target.App(posted.packageName)] ?: return
        val isGroupSummary = posted.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val what = "Notification of ${posted.packageName}, level ${level.storedName}"
        val action = notificationAction(level, posted.isClearable, isGroupSummary)
        if (action == NotificationAction.Keep) {
            log.debug(LogComponent.Notifications, "$what: left, it can't be dismissed")
            return
        }
        connection?.launch {
            order.withLock {
                val result = if (action == NotificationAction.SaveAndRemove) {
                    // Left in the panel if it can't be stored, so it isn't lost.
                    if (!store(posted, what)) return@withLock
                    "stored and removed"
                } else {
                    "removed"
                }
                cancelNotification(posted.key)
                log.info(LogComponent.Notifications, "$what: $result")
            }
        }
    }

    private suspend fun store(posted: StatusBarNotification, what: String): Boolean =
        try {
            sytApplication.notificationRepository.saveFiltered(
                FilteredNotificationEntity(
                    key = posted.key,
                    packageName = posted.packageName,
                    title = posted.notification.titleText(),
                    text = posted.notification.bodyText(),
                    postedAt = posted.postTime,
                ),
            )
            true
        } catch (e: SQLiteException) {
            log.error(LogComponent.Database, "$what: could not be stored", e)
            false
        }
}
