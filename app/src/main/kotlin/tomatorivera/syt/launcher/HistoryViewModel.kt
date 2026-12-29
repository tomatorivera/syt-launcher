package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import tomatorivera.syt.launcher.data.BlockedAttemptRepository
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.Week
import tomatorivera.syt.launcher.rules.WeekHistory
import tomatorivera.syt.launcher.rules.weekHistory

/** A week of history as the screen shows it: [labels] has the names of the installed apps by package. */
data class HistoryState(
    val history: WeekHistory,
    val hasNextWeek: Boolean,
    val labels: Map<String, String>,
    val today: LocalDate,
)

/** The history screen, which only reads: the week shown, starting with the current one, and the target filtered by. */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(
    reasons: ReasonRepository,
    attempts: BlockedAttemptRepository,
    apps: Flow<List<InstalledApp>?>,
    private val clock: Clock,
    // Emits at once and then whenever the time, and so maybe the day, has changed.
    private val minuteTicks: Flow<Unit>,
) : ViewModel() {
    private val today = MutableStateFlow(LocalDate.now(clock))
    private val week = MutableStateFlow(Week.containing(today.value))
    private val filter = MutableStateFlow<Target?>(null)

    private val stored = week.flatMapLatest { week ->
        combine(
            reasons.reasonsBetween(week.monday, week.end),
            attempts.timesBetween(week.monday, week.end),
        ) { weekReasons, weekAttempts -> Triple(week, weekReasons, weekAttempts) }
    }

    /** Null until the first read finishes. */
    val state: StateFlow<HistoryState?> =
        combine(stored, filter, apps.filterNotNull(), today) { (week, weekReasons, weekAttempts), filter, installed, day ->
            HistoryState(
                history = weekHistory(week, weekReasons, weekAttempts, filter),
                hasNextWeek = week.next(day) != null,
                labels = installed.associate { it.packageName to it.label },
                today = day,
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** Keeps the day current, to know whether there is a next week. Runs only while the screen is shown. */
    suspend fun observe() {
        minuteTicks.collect { today.value = LocalDate.now(clock) }
    }

    fun showPreviousWeek() {
        week.value = week.value.previous()
    }

    fun showNextWeek() {
        week.value = week.value.next(today.value) ?: return
    }

    /** Shows only [target], or everything if null. */
    fun filterBy(target: Target?) {
        filter.value = target
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** The blocked attempts of the week in progress, which changes while it is collected. */
@OptIn(ExperimentalCoroutinesApi::class)
fun SytApplication.attemptsThisWeek(): Flow<Int> = minuteTicks()
    .map { Week.containing(LocalDate.now(clock)) }
    .distinctUntilChanged()
    .flatMapLatest { blockedAttempts.countBetween(it.monday, it.end) }

/** What [HistoryViewModel] is made of, for the screens that use it. */
fun SytApplication.historyViewModel() = HistoryViewModel(
    reasons = reasonRepository,
    attempts = blockedAttempts,
    apps = appListCache.apps,
    clock = clock,
    minuteTicks = minuteTicks(),
)
