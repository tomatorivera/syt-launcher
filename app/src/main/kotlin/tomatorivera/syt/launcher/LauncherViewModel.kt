package tomatorivera.syt.launcher

import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.launcherApps

/**
 * What the launcher shows. [observe] keeps it current, and runs only while the launcher is visible: what it showed
 * last stays until the fresh values arrive. [minuteTicks] emits at once and then whenever the time on screen may have
 * changed.
 */
class LauncherViewModel(
    private val apps: Flow<List<InstalledApp>?>,
    private val ownPackage: String,
    private val clock: Clock,
    private val minuteTicks: Flow<Unit>,
    private val is24HourFormat: () -> Boolean,
) : ViewModel() {
    var time by mutableStateOf("")
        private set

    var allApps by mutableStateOf(emptyList<InstalledApp>())
        private set

    suspend fun observe(): Unit = coroutineScope {
        launch { minuteTicks.collect { time = currentTime() } }
        launch {
            apps.filterNotNull().map { launcherApps(it, ownPackage) }.flowOn(Dispatchers.Default).collect { allApps = it }
        }
    }

    private fun currentTime(): String {
        val skeleton = if (is24HourFormat()) "Hm" else "hm"
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)
        return DateTimeFormatter.ofPattern(pattern).format(LocalDateTime.now(clock))
    }
}
