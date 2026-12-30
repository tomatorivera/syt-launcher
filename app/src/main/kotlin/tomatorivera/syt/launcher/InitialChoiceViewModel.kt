package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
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
    private val savedState: SavedStateHandle,
) : ViewModel() {
    /** What the list of apps is searched by. */
    var query by mutableStateOf("")
        private set

    fun onQueryChange(value: String) {
        query = value
    }

    /**
     * The package names of the apps marked; it starts with the suggested ones. Saved, so what is marked stays if the
     * process is closed, and `null` until there is something to mark.
     */
    val selected: StateFlow<ArrayList<String>?> = savedState.getStateFlow(SELECTED, null)

    private val suggested = MutableStateFlow<Set<Target.App>?>(null)

    init {
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { suggestions() }
            if (selected.value == null) mark(found.map { it.packageName })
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
        val marked = selected.value.orEmpty()
        mark(if (app.packageName in marked) marked - app.packageName else marked + app.packageName)
    }

    private fun mark(packageNames: List<String>) {
        savedState[SELECTED] = ArrayList(packageNames)
    }

    fun confirm() {
        val notifying = selected.value.orEmpty().mapTo(mutableSetOf()) { Target.App(it) }
        viewModelScope.launch { changes.confirmInitialNotificationChoice(notifying) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val SELECTED = "selected"
    }
}
