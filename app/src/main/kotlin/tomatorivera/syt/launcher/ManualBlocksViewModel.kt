package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.ManualBlockRepository
import tomatorivera.syt.launcher.rules.ManualBlock

/** The manual blocks in progress, listed in Settings. There is no way to cancel one. `null` until the first read. */
class ManualBlocksViewModel(
    repository: ManualBlockRepository,
    installedApps: InstalledApps,
    private val clock: Clock,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    val manualBlocks: StateFlow<List<ManualBlock>?> =
        repository.manualBlocks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** Visible name of each installed app, to show them instead of their package. */
    var labels by mutableStateOf(emptyMap<String, String>())
        private set

    /** Whether [end] is today, as opposed to tomorrow. */
    fun isToday(end: LocalDateTime): Boolean = end.toLocalDate() == LocalDate.now(clock)

    init {
        viewModelScope.launch {
            labels = withContext(ioDispatcher) { installedApps.list().associate { it.packageName to it.label } }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** What [ManualBlocksViewModel] is made of, for the screens that use it. */
fun SytApplication.manualBlocksViewModel() = ManualBlocksViewModel(manualBlockRepository, installedApps, clock)
