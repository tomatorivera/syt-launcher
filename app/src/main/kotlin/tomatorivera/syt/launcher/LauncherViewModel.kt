package tomatorivera.syt.launcher

import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.FavoriteRepository
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.Wallpaper
import tomatorivera.syt.launcher.data.favoriteApps
import tomatorivera.syt.launcher.data.launcherApps
import tomatorivera.syt.launcher.rules.DayUsage
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.blockedTargets

/** What the home page can show of the [DayUsage]: it needs usage access. */
sealed interface DayUsageState {
    data object NoAccess : DayUsageState

    data class Available(val usage: DayUsage) : DayUsageState
}

/**
 * What the launcher shows. [observe] keeps it current, and runs only while the launcher is visible: what it showed
 * last stays until the fresh values arrive. [minuteTicks] emits at once and then whenever the time on screen may have
 * changed.
 */
class LauncherViewModel(
    private val apps: Flow<List<InstalledApp>?>,
    private val favoriteRepository: FavoriteRepository,
    private val restrictions: Flow<Restrictions>,
    private val doNotDisturb: Flow<Boolean>,
    // Emits when what is blocked has to be evaluated again.
    private val reevaluations: Flow<Unit>,
    private val essentialApps: () -> Set<Target>,
    private val ownPackage: String,
    private val clock: Clock,
    private val minuteTicks: Flow<Unit>,
    private val unlocks: Flow<Unit>,
    private val is24HourFormat: () -> Boolean,
    private val readUsage: () -> DayUsage?,
    private val readNotices: () -> List<Notice>,
    private val wallpapers: StateFlow<Wallpaper>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** Today's usage; null until it is first read. */
    var dayUsage by mutableStateOf<DayUsageState?>(null)
        private set

    var notices by mutableStateOf(emptyList<Notice>())
        private set

    private var refreshing: Job? = null
    private var refreshedOn: LocalDate? = null

    /** Reads again what only changes while the user is elsewhere, or with a new day. What was shown stays until the new value arrives. */
    fun refresh() {
        refreshing?.cancel()
        refreshedOn = LocalDate.now(clock)
        refreshing = viewModelScope.launch {
            notices = withContext(ioDispatcher) { readNotices() }
            val usage = withContext(ioDispatcher) { readUsage() }
            dayUsage = if (usage == null) DayUsageState.NoAccess else DayUsageState.Available(usage)
        }
    }

    // Already with the current value, so the first frame doesn't show another one.
    var wallpaper by mutableStateOf(wallpapers.value)
        private set

    var time by mutableStateOf("")
        private set

    var favorites by mutableStateOf(emptyList<InstalledApp>())
        private set

    var allApps by mutableStateOf(emptyList<InstalledApp>())
        private set

    /** The packages with an active block, to show them dimmed. */
    var blocked by mutableStateOf(emptySet<String>())
        private set

    fun addFavorite(packageName: String) {
        viewModelScope.launch { favoriteRepository.add(packageName) }
    }

    fun removeFavorite(packageName: String) {
        viewModelScope.launch { favoriteRepository.remove(packageName) }
    }

    suspend fun observe(): Unit = coroutineScope {
        launch {
            minuteTicks.collect {
                time = currentTime()
                // The totals of the day start again at midnight.
                if (refreshedOn.let { it != null && it != LocalDate.now(clock) }) refresh()
            }
        }
        launch { wallpapers.collect { wallpaper = it } }
        // The launcher may be shown before Android has recorded the unlock.
        launch { unlocks.collect { refresh() } }
        launch {
            combine(apps.filterNotNull(), favoriteRepository.favorites) { installed, chosen ->
                favoriteApps(installed, chosen) to launcherApps(installed, ownPackage, chosen)
            }.flowOn(Dispatchers.Default).collect { (chosen, rest) ->
                favorites = chosen
                allApps = rest
            }
        }
        launch {
            combine(apps.filterNotNull(), restrictions, doNotDisturb, reevaluations) { installed, current, dnd, _ ->
                val targets = installed.map { Target.App(it.packageName) }
                blockedTargets(current, targets, LocalDateTime.now(clock), essentialApps(), dnd)
                    .filterIsInstance<Target.App>()
                    .map { it.packageName }
                    .toSet()
            }.flowOn(Dispatchers.Default).collect { blocked = it }
        }
    }

    private fun currentTime(): String {
        val skeleton = if (is24HourFormat()) "Hm" else "hm"
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)
        return DateTimeFormatter.ofPattern(pattern).format(LocalDateTime.now(clock))
    }
}
