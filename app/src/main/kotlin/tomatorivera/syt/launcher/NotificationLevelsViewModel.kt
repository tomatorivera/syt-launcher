package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.NotificationRepository
import tomatorivera.syt.launcher.data.NotificationRetentionStore
import tomatorivera.syt.launcher.rules.ChangedEntity
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.NotificationLevels
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.lockedEntities

/** An app with where its notifications go; [isLocked] while a change of it is waiting. */
data class AppNotificationLevel(val app: Target.App, val label: String, val level: NotificationLevel, val isLocked: Boolean)

/** The notification level of each app, for Settings and for the screen where they are chosen. */
class NotificationLevelsViewModel(
    repository: NotificationRepository,
    apps: Flow<List<InstalledApp>?>,
    private val changes: ConfigChanges,
    ownPackage: String,
    private val retention: NotificationRetentionStore,
    private val announce: (List<ChangeResult>) -> Unit,
) : ViewModel() {
    /** How many days filtered notifications are kept. */
    val retentionDays: StateFlow<Int> get() = retention.days

    fun setRetentionDays(days: Int) = retention.setDays(days)

    /** The levels as stored, `null` until the first read. */
    val levels: StateFlow<NotificationLevels?> =
        repository.levels.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /**
     * Every installed app but syt, and those that have a level and are gone, by name. Essential apps are among them:
     * they can't be blocked, but their notifications can be hidden. Those that notify come first. `null` until the first
     * read.
     */
    val apps: StateFlow<List<AppNotificationLevel>?> =
        combine(apps.filterNotNull(), repository.levels, changes.pending) { installed, levels, pending ->
            val labels = installed.associate { Target.App(it.packageName) to it.label }
            val locked = lockedEntities(pending)
            (labels.keys + levels.chosen.keys)
                .filter { it.packageName != ownPackage }
                .map {
                    AppNotificationLevel(
                        app = it,
                        label = labels[it] ?: it.packageName,
                        level = levels.of(it),
                        isLocked = ChangedEntity.OfNotificationLevel(it) in locked,
                    )
                }
                .sortedWith(compareBy<AppNotificationLevel> { it.level }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun setLevel(app: Target.App, level: NotificationLevel) {
        viewModelScope.launch { announce(listOf(changes.submit(SetNotificationLevel(app, level)))) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** What [NotificationLevelsViewModel] is made of, for the two screens that use it. */
fun SytApplication.notificationLevelsViewModel() = NotificationLevelsViewModel(
    notificationRepository,
    appListCache.apps,
    configChanges,
    packageName,
    notificationRetention,
    announce = { announceChanges(it, clock.zone) },
)
