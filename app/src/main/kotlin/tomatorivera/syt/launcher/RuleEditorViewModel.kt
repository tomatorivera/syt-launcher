package tomatorivera.syt.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.RuleRepository
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.RuleError
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.rules.validate

/**
 * The rule being created or edited. It holds the draft and asks the domain to [validate] it;
 * it decides nothing about what a valid rule is.
 */
class RuleEditorViewModel(
    private val ruleId: Long,
    private val repository: RuleRepository,
    private val installedApps: InstalledApps,
    private val log: DiagnosticLog,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    var name by mutableStateOf("")
        private set

    var isActive by mutableStateOf(true)
        private set

    var packages by mutableStateOf(emptySet<String>())
        private set

    var slots by mutableStateOf(listOf(DEFAULT_SLOT))
        private set

    /** What is missing, shown once the user tried to save. */
    var errors by mutableStateOf<List<RuleError>>(emptyList())
        private set

    var saved by mutableStateOf(false)
        private set

    /** Visible name of each installed app, to show them instead of their package. */
    var labels by mutableStateOf(emptyMap<String, String>())
        private set

    init {
        viewModelScope.launch {
            labels = withContext(ioDispatcher) { installedApps.list().associate { it.packageName to it.label } }
        }
        if (ruleId != Rule.NEW_ID) {
            viewModelScope.launch {
                val rule = repository.get(ruleId) as? BlockDuringRule ?: return@launch
                name = rule.name
                isActive = rule.isActive
                packages = rule.targets.filterIsInstance<Target.App>().map { it.packageName }.toSet()
                slots = rule.slots.map { it.slot }
            }
        }
    }

    fun onNameChange(value: String) {
        name = value
    }

    fun onPackagesPicked(picked: Set<String>) {
        packages = picked
    }

    fun addSlot() {
        slots = slots + DEFAULT_SLOT
    }

    fun removeSlot(index: Int) {
        slots = slots.filterIndexed { i, _ -> i != index }
    }

    fun setSlot(index: Int, slot: TimeSlot) {
        slots = slots.mapIndexed { i, old -> if (i == index) slot else old }
    }

    fun save() {
        val rule = BlockDuringRule(
            id = ruleId,
            name = name.trim(),
            isActive = isActive,
            targets = packages.map { Target.App(it) }.toSet(),
            slots = slots.map { ScheduledSlot(it, DayOfWeek.entries.toSet()) },
        )
        errors = validate(rule)
        if (errors.isNotEmpty()) return
        viewModelScope.launch {
            val id = repository.save(rule)
            log.info(LogComponent.Rules, "Rule $id saved (${rule.targets.size} targets, ${rule.slots.size} slots)")
            saved = true
        }
    }

    private companion object {
        val DEFAULT_SLOT = TimeSlot(LocalTime.of(22, 0), LocalTime.of(23, 59))
    }
}
