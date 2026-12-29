package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.NotificationRepository
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Target

/** An app of the initial choice; [kept] is the level it already has, which the choice leaves as it is. */
data class ChoiceApp(val app: Target.App, val label: String, val kept: NotificationLevel?)

data class InitialChoice(val isMade: Boolean, val apps: List<ChoiceApp>)

/** The one choice of which apps go on notifying. */
class InitialChoiceViewModel(
    repository: NotificationRepository,
    apps: Flow<List<InstalledApp>?>,
    private val changes: ConfigChanges,
    ownPackage: String,
    suggestions: () -> Set<Target.App>,
) : ViewModel() {
    /** The apps marked; it starts with the suggested ones. */
    var selected by mutableStateOf(emptySet<Target.App>())
        private set

    private val suggested = MutableStateFlow<Set<Target.App>?>(null)

    init {
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { suggestions() }
            selected = found
            suggested.value = found
        }
    }

    /** Every app with an icon but syt, the suggested ones first. `null` until everything is read. */
    val choice: StateFlow<InitialChoice?> =
        combine(apps.filterNotNull(), repository.levels, suggested.filterNotNull()) { installed, levels, first ->
            val rows = installed
                .filter { it.packageName != ownPackage }
                .map { ChoiceApp(Target.App(it.packageName), it.label, levels.chosen[Target.App(it.packageName)]) }
                .sortedWith(
                    compareBy<ChoiceApp> { it.app !in first }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.label },
                )
            InitialChoice(levels.isInitialChoiceMade, rows)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun toggle(app: Target.App) {
        selected = if (app in selected) selected - app else selected + app
    }

    fun confirm() {
        val notifying = selected
        viewModelScope.launch { changes.confirmInitialNotificationChoice(notifying) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
