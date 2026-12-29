package tomatorivera.syt.launcher.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
 * The installed apps in memory, so showing them never waits for the system. They are read in the background when
 * created and again when a package is installed, updated, disabled or removed, or the language changes. It lives as
 * long as the process, so its receivers are never unregistered.
 */
class AppListCache(context: Context, private val installedApps: InstalledApps, private val log: DiagnosticLog) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // A slow read that started earlier must not overwrite a later one.
    private val reading = Mutex()

    private val _apps = MutableStateFlow<List<InstalledApp>?>(null)

    /** Null until the first read finishes. */
    val apps: StateFlow<List<InstalledApp>?> = _apps.asStateFlow()

    init {
        val changed = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = reload()
        }
        val packages = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        context.registerReceiver(changed, packages, Context.RECEIVER_NOT_EXPORTED)
        context.registerReceiver(changed, IntentFilter(Intent.ACTION_LOCALE_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        reload()
    }

    private fun reload() {
        scope.launch {
            reading.withLock {
                val apps = installedApps.list()
                _apps.value = apps
                log.debug(LogComponent.Launcher, "Read ${apps.size} installed apps")
            }
        }
    }
}
