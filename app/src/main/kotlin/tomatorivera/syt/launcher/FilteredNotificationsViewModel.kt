package tomatorivera.syt.launcher

import android.app.PendingIntent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.FilteredNotificationEntity
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.NotificationRepository
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.Access
import tomatorivera.syt.launcher.rules.ConversationMessage
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.evaluate
import tomatorivera.syt.launcher.rules.expiryCutoff
import tomatorivera.syt.launcher.ui.localizedFormatter
import tomatorivera.syt.launcher.ui.timeFormatter

/**
 * A filtered notification as the list shows it. [title] and [text] are private: they only go to the screen, so this is
 * not a data class, which would print them.
 */
class FilteredItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val time: String,
    // Whether [text] is the messages of a chat.
    val isConversation: Boolean,
    // Tells this version apart from a later one with the same key.
    val storedAt: Long,
    // The app it came from, if it can still be opened.
    val app: InstalledApp?,
    // The messages of a chat, to show who wrote each.
    val messages: List<ConversationMessage> = emptyList(),
)

/** The list of filtered notifications. [observe] keeps it current, and runs only while its page is on screen. */
class FilteredNotificationsViewModel(
    private val repository: NotificationRepository,
    private val apps: Flow<List<InstalledApp>?>,
    // The name of an app without an icon in the launcher; null if it isn't installed. Called off the main thread.
    private val labelOf: (String) -> String?,
    private val retentionDays: () -> Flow<Int>,
    private val clock: Clock,
    private val minuteTicks: Flow<Unit>,
    private val is24HourFormat: () -> Boolean,
    // Whether nothing stands between the user and the app now: no block and no reason prompt.
    private val isFree: suspend (Target.App) -> Boolean,
) : ViewModel() {
    /** The newest first; null until first read. */
    var items by mutableStateOf<List<FilteredItem>?>(null)
        private set

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun observe() {
        try {
            repository.purgeExpired()
        } catch (e: SQLiteException) {
            DiagnosticLog.current.error(LogComponent.Database, "Could not delete the expired notifications", e)
        }
        val stored = combine(retentionDays(), minuteTicks) { days, _ -> expiryCutoff(clock.instant(), days) }
            .flatMapLatest(repository::filtered)
        // Names are looked up once, until the apps change.
        val installed = apps.filterNotNull().map { it to mutableMapOf<String, String>() }
        combine(stored, installed) { notifications, (apps, labels) -> toItems(notifications, apps, labels) }.flowOn(Dispatchers.Default).collect { items = it }
    }

    /** What opens the content of the notification [key], if it is still known. */
    fun linkOf(key: String): PendingIntent? = repository.linkOf(key)

    /** Discards [item] as it is shown: not if it has been stored again since. */
    fun discard(item: FilteredItem): Job =
        viewModelScope.launch { repository.discardAll(listOf(item.key to item.storedAt)) }

    fun discardAll(shown: List<Pair<String, Long>>) {
        viewModelScope.launch { repository.discardAll(shown) }
    }

    /** After opening [item]: it leaves the list only if the user got to see it. */
    fun opened(item: FilteredItem): Job = viewModelScope.launch {
        if (isFree(Target.App(item.packageName))) repository.discardAll(listOf(item.key to item.storedAt))
    }

    private fun toItems(
        stored: List<FilteredNotificationEntity>,
        installed: List<InstalledApp>,
        labels: MutableMap<String, String>,
    ): List<FilteredItem> {
        val apps = installed.associateBy { it.packageName }
        val today = LocalDate.now(clock)
        val time = timeFormatter(is24HourFormat())
        val dateAndTime = localizedFormatter(if (is24HourFormat()) "MMMdHm" else "MMMdhm")
        return stored.map { notification ->
            val posted = Instant.ofEpochMilli(notification.postedAt).atZone(clock.zone)
            val app = apps[notification.packageName]
            FilteredItem(
                key = notification.key,
                packageName = notification.packageName,
                appLabel = app?.label ?: labels.getOrPut(notification.packageName) {
                    labelOf(notification.packageName) ?: notification.packageName
                },
                title = notification.title,
                text = notification.text,
                time = (if (posted.toLocalDate() == today) time else dateAndTime).format(posted),
                isConversation = notification.messages.isNotEmpty(),
                storedAt = notification.storedAt,
                app = app,
                messages = repository.conversationOf(notification),
            )
        }
    }

}

fun SytApplication.filteredNotificationsViewModel() = FilteredNotificationsViewModel(
    repository = notificationRepository,
    apps = appListCache.apps,
    labelOf = ::installedLabel,
    retentionDays = { notificationRetention.days },
    clock = clock,
    minuteTicks = minuteTicks(),
    is24HourFormat = { DateFormat.is24HourFormat(this) },
    isFree = ::isFree,
)

private suspend fun SytApplication.isFree(app: Target.App): Boolean {
    val essentials = withContext(Dispatchers.IO) { essentialApps.refresh() }
    val now = LocalDateTime.now(clock)
    return evaluate(restrictions.first(), app, now, essentials, doNotDisturb.read()) == Access.Allowed
}

private fun SytApplication.installedLabel(packageName: String): String? =
    try {
        packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        DiagnosticLog.current.debug(LogComponent.Launcher, "$packageName, with filtered notifications, is not installed", e)
        null
    }
