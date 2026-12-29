package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.ManualBlockRepository
import tomatorivera.syt.launcher.rules.CreateManualBlock
import tomatorivera.syt.launcher.rules.ExtendManualBlock
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.ManualBlockError
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.endOfManualBlock
import tomatorivera.syt.launcher.rules.validateExtension
import tomatorivera.syt.launcher.rules.validateManualBlock

/** When a manual block would end and how long from now that is, to show before the user confirms. */
data class ManualBlockPreview(val end: LocalDateTime, val duration: Duration, val isToday: Boolean)

/**
 * The manual block being created, or the one whose id comes in [blockId] being extended. It holds the draft and asks
 * the domain to validate it and to turn the chosen time into an end; it decides nothing about what is valid.
 */
class ManualBlockViewModel(
    private val blockId: Long,
    private val repository: ManualBlockRepository,
    private val installedApps: InstalledApps,
    private val essentialApps: EssentialApps,
    private val clock: Clock,
    private val changes: ConfigChanges,
    private val announce: (List<ChangeResult>) -> Unit,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    val isExtension: Boolean get() = blockId != ManualBlock.NEW_ID

    var targets by mutableStateOf(emptySet<Target>())
        private set

    /** The chosen time of day; the end is the next time it is that time. */
    var time by mutableStateOf(defaultTime())
        private set

    var errors by mutableStateOf<List<ManualBlockError>>(emptyList())
        private set

    var saved by mutableStateOf(false)
        private set

    /** The block being extended; null until loaded, and for a new one. */
    private var extended: ManualBlock? = null

    var labels by mutableStateOf(emptyMap<String, String>())
        private set

    init {
        viewModelScope.launch {
            labels = withContext(ioDispatcher) { installedApps.list().associate { it.packageName to it.label } }
        }
        if (isExtension) {
            viewModelScope.launch {
                val block = repository.manualBlocks.first().firstOrNull { it.id == blockId } ?: return@launch
                extended = block
                targets = block.targets
                time = block.end.toLocalTime().plusHours(1).truncatedTo(ChronoUnit.MINUTES)
            }
        }
    }

    fun onTargetsPicked(picked: Set<Target>) {
        targets = picked
    }

    fun onTimeChange(value: LocalTime) {
        time = value
    }

    private fun now(): LocalDateTime = LocalDateTime.now(clock)

    /** What the current choice means, from the current time. */
    fun preview(): ManualBlockPreview = previewAt(now())

    private fun previewAt(now: LocalDateTime): ManualBlockPreview {
        val end = endOfManualBlock(time, now)
        return ManualBlockPreview(end, Duration.between(now, end), end.toLocalDate() == now.toLocalDate())
    }

    fun save() {
        val now = now()
        val end = previewAt(now).end
        val block = extended
        errors = if (isExtension) {
            if (block == null) return
            validateExtension(block, end, now)
        } else {
            validateManualBlock(targets, end, now, essentialApps.targets)
        }
        if (errors.isNotEmpty()) return
        viewModelScope.launch {
            val request = if (block == null) CreateManualBlock(targets, now, end) else ExtendManualBlock(block.id, end)
            announce(listOf(changes.submit(request)))
            saved = true
        }
    }

    private fun defaultTime(): LocalTime = now().plusHours(1).toLocalTime().truncatedTo(ChronoUnit.MINUTES)
}
