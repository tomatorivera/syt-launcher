package tomatorivera.syt.launcher

import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.FavoriteRepository
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.favoriteApps
import tomatorivera.syt.launcher.data.launcherApps

/**
 * What the launcher shows. [observe] keeps it current, and runs only while the launcher is visible: what it showed
 * last stays until the fresh values arrive. [minuteTicks] emits at once and then whenever the time on screen may have
 * changed.
 */
class LauncherViewModel(
    private val apps: Flow<List<InstalledApp>?>,
    private val favoriteRepository: FavoriteRepository,
    private val ownPackage: String,
    private val clock: Clock,
    private val minuteTicks: Flow<Unit>,
    private val is24HourFormat: () -> Boolean,
) : ViewModel() {
    var time by mutableStateOf("")
        private set

    var favorites by mutableStateOf(emptyList<InstalledApp>())
        private set

    var allApps by mutableStateOf(emptyList<InstalledApp>())
        private set

    fun addFavorite(packageName: String) {
        viewModelScope.launch { favoriteRepository.add(packageName) }
    }

    fun removeFavorite(packageName: String) {
        viewModelScope.launch { favoriteRepository.remove(packageName) }
    }

    suspend fun observe(): Unit = coroutineScope {
        launch { minuteTicks.collect { time = currentTime() } }
        launch {
            combine(apps.filterNotNull(), favoriteRepository.favorites) { installed, chosen ->
                favoriteApps(installed, chosen) to launcherApps(installed, ownPackage, chosen)
            }.flowOn(Dispatchers.Default).collect { (chosen, rest) ->
                favorites = chosen
                allApps = rest
            }
        }
    }

    private fun currentTime(): String {
        val skeleton = if (is24HourFormat()) "Hm" else "hm"
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)
        return DateTimeFormatter.ofPattern(pattern).format(LocalDateTime.now(clock))
    }
}
