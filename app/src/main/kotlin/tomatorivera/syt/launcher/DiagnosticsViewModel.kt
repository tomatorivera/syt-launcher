package tomatorivera.syt.launcher

import android.database.sqlite.SQLiteException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.diagnostics.LogEntry
import tomatorivera.syt.launcher.diagnostics.LogLevel
import tomatorivera.syt.launcher.diagnostics.latestEntries
import tomatorivera.syt.launcher.diagnostics.parseLog
import tomatorivera.syt.launcher.rules.ActiveBlock
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.activeBlocks
import tomatorivera.syt.launcher.rules.rulesBehind

/** What is blocked at one moment, with the rules behind it and the names of the apps. */
data class CurrentBlocks(val rules: List<Rule>, val blocks: List<ActiveBlock>, val labels: Map<String, String>)

/** State of the Diagnostics screen, read again each time it comes back to the foreground. All reading is off main. */
class DiagnosticsViewModel(
    private val readPermissions: () -> List<PermissionStatus>,
    private val restrictionsFlow: Flow<Restrictions>,
    private val readEssentials: () -> Set<Target>,
    private val doNotDisturbActive: () -> Boolean,
    private val installedApps: InstalledApps,
    private val clock: Clock,
    private val readLog: () -> List<String>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    var permissions by mutableStateOf(emptyList<PermissionStatus>())
        private set

    /** Null until the first read. */
    var current by mutableStateOf<CurrentBlocks?>(null)
        private set

    private var entries = emptyList<LogEntry>()

    /** The filters of the log; null lets every level or component through. */
    var levelFilter by mutableStateOf<LogLevel?>(null)
        private set

    var componentFilter by mutableStateOf<LogComponent?>(null)
        private set

    /** The log as the viewer shows it: filtered, newest first. */
    var shownEntries by mutableStateOf(emptyList<LogEntry>())
        private set

    private var reading: Job? = null
    private var filtering: Job? = null

    fun filterByLevel(level: LogLevel?) {
        levelFilter = level
        filterLog()
    }

    fun filterByComponent(component: LogComponent?) {
        componentFilter = component
        filterLog()
    }

    private fun filterLog() {
        filtering?.cancel()
        filtering = viewModelScope.launch {
            val level = levelFilter
            val component = componentFilter
            shownEntries = withContext(ioDispatcher) { latestEntries(entries, level, component) }
        }
    }

    fun refresh() {
        reading?.cancel()
        reading = viewModelScope.launch {
            permissions = withContext(ioDispatcher) { readPermissions() }
            entries = withContext(ioDispatcher) { parseLog(readLog()) }
            filterLog()
            try {
                current = withContext(ioDispatcher) { readCurrentBlocks() }
            } catch (e: SQLiteException) {
                DiagnosticLog.current.error(LogComponent.Database, "Could not read the current blocks", e)
            }
        }
    }

    private suspend fun readCurrentBlocks(): CurrentBlocks {
        val restrictions = restrictionsFlow.first()
        val blocks = activeBlocks(restrictions, LocalDateTime.now(clock), readEssentials(), doNotDisturbActive())
        val labels = installedApps.list().associate { it.packageName to it.label }
        return CurrentBlocks(rulesBehind(restrictions, blocks), blocks, labels)
    }
}
