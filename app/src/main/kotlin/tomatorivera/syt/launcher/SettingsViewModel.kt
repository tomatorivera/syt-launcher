package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** State of the Settings screen. It decides nothing: it shows the log's state and forwards the user's actions. */
class SettingsViewModel(private val log: DiagnosticLog) : ViewModel() {
    var verbose by mutableStateOf(log.isVerbose)
        private set

    val hasUnseenCrash: Boolean = log.hasUnseenCrash

    fun onVerboseChange(enabled: Boolean) {
        log.isVerbose = enabled
        verbose = enabled
        log.info(LogComponent.Settings, "Verbose mode ${if (enabled) "enabled" else "disabled"}")
    }
}
