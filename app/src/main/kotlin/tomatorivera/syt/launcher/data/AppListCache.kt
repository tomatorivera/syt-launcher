package tomatorivera.syt.launcher.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/**
 * The installed apps in memory, so showing them never waits for the system. They are read in the background each time
 * [reload] is called, which is up to whoever knows that they changed.
 */
class AppListCache(private val installedApps: InstalledApps, private val log: DiagnosticLog) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // A slow read that started earlier must not overwrite a later one.
    private val reading = Mutex()

    private val _apps = MutableStateFlow<List<InstalledApp>?>(null)

    /** Null until the first read finishes. */
    val apps: StateFlow<List<InstalledApp>?> = _apps.asStateFlow()

    /** Reads the apps again, in the background. */
    fun reload() {
        scope.launch {
            reading.withLock {
                val apps = installedApps.list()
                _apps.value = apps
                log.debug(LogComponent.Launcher, "Read ${apps.size} installed apps")
            }
        }
    }
}
