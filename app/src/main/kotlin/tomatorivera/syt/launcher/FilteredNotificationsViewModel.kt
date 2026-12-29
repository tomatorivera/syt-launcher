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
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.FilteredNotificationEntity
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.NotificationRepository
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.expiryCutoff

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
    // The app it came from, if it can still be opened.
    val app: InstalledApp?,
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
        combine(stored, apps.filterNotNull(), ::toItems).flowOn(Dispatchers.Default).collect { items = it }
    }

    /** What opens the content of the notification [key], if it is still known. */
    fun linkOf(key: String): PendingIntent? = repository.linkOf(key)

    fun discard(key: String) {
        viewModelScope.launch { repository.discard(key) }
    }

    fun discardAll() {
        viewModelScope.launch { repository.discardAll() }
    }

    private fun toItems(stored: List<FilteredNotificationEntity>, installed: List<InstalledApp>): List<FilteredItem> {
        val apps = installed.associateBy { it.packageName }
        val labels = mutableMapOf<String, String>()
        val today = LocalDate.now(clock)
        val time = formatter(if (is24HourFormat()) "Hm" else "hm")
        val dateAndTime = formatter(if (is24HourFormat()) "MMMdHm" else "MMMdhm")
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
                app = app,
            )
        }
    }

    private fun formatter(skeleton: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton))
}

fun SytApplication.filteredNotificationsViewModel() = FilteredNotificationsViewModel(
    repository = notificationRepository,
    apps = appListCache.apps,
    labelOf = ::installedLabel,
    retentionDays = { notificationRetention.days },
    clock = clock,
    minuteTicks = minuteTicks(),
    is24HourFormat = { DateFormat.is24HourFormat(this) },
)

private fun SytApplication.installedLabel(packageName: String): String? =
    try {
        packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        DiagnosticLog.current.debug(LogComponent.Launcher, "$packageName, with filtered notifications, is not installed: ${e.message}")
        null
    }
