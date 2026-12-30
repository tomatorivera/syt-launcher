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
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.ChangedEntity
import tomatorivera.syt.launcher.rules.DoNotDisturbRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.RuleError
import tomatorivera.syt.launcher.rules.RuleType
import tomatorivera.syt.launcher.rules.SaveRule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.SlotRule
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.rules.isLocked
import tomatorivera.syt.launcher.rules.validate

/**
 * The rule being created or edited. It holds the draft and asks the domain to [validate] it;
 * it decides nothing about what a valid rule is.
 */
class RuleEditorViewModel(
    private val ruleId: Long,
    private val repository: RuleRepository,
    private val installedApps: InstalledApps,
    private val essentialApps: EssentialApps,
    private val changes: ConfigChanges,
    private val announce: (List<ChangeResult>) -> Unit,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    var name by mutableStateOf("")
        private set

    var isActive by mutableStateOf(true)
        private set

    var targets by mutableStateOf(emptySet<Target>())
        private set

    var type by mutableStateOf(RuleType.BlockDuring)
        private set

    var slots by mutableStateOf(listOf(DEFAULT_SLOT))
        private set

    val isNew = ruleId == Rule.NEW_ID

    /** The name the rule has now, whatever is being written. */
    var storedName by mutableStateOf("")
        private set

    /** What is missing, shown once the user tried to save. */
    var errors by mutableStateOf<List<RuleError>>(emptyList())
        private set

    var saved by mutableStateOf(false)
        private set

    /** Whether the rule has a pending change, which saving or deleting takes the place of. */
    var hasPendingChange by mutableStateOf(false)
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
                changes.pending.collect { pending -> hasPendingChange = isLocked(ChangedEntity.OfRule(ruleId), pending) }
            }
            viewModelScope.launch {
                val rule = repository.get(ruleId) ?: return@launch
                name = rule.name
                storedName = rule.name
                type = rule.type
                isActive = rule.isActive
                targets = rule.targets
                if (rule.slots.isNotEmpty()) slots = rule.slots
            }
        }
    }

    fun onNameChange(value: String) {
        name = value
    }

    fun onTypeChange(value: RuleType) {
        type = value
    }

    fun onTargetsPicked(picked: Set<Target>) {
        targets = picked
    }

    fun addSlot() {
        slots = slots + DEFAULT_SLOT
    }

    fun removeSlot(index: Int) {
        slots = slots.filterIndexed { i, _ -> i != index }
    }

    fun setSlot(index: Int, slot: TimeSlot) {
        updateSlot(index) { it.copy(slot = slot) }
    }

    fun toggleDay(index: Int, day: DayOfWeek) {
        updateSlot(index) { it.copy(days = if (day in it.days) it.days - day else it.days + day) }
    }

    private fun updateSlot(index: Int, change: (ScheduledSlot) -> ScheduledSlot) {
        slots = slots.mapIndexed { i, old -> if (i == index) change(old) else old }
    }

    fun save() {
        val rule = when (type) {
            RuleType.AllowOnly -> AllowOnlyRule(ruleId, name.trim(), isActive, targets, slots)
            RuleType.BlockDuring -> BlockDuringRule(ruleId, name.trim(), isActive, targets, slots)
            RuleType.DoNotDisturb -> DoNotDisturbRule(ruleId, name.trim(), isActive, targets)
        }
        errors = validate(rule, essentialApps.targets)
        if (errors.isNotEmpty()) return
        viewModelScope.launch {
            announce(listOf(changes.submit(SaveRule(rule))))
            saved = true
        }
    }

    fun delete() {
        viewModelScope.launch {
            announce(listOf(changes.submit(DeleteRule(ruleId))))
            saved = true
        }
    }

    private companion object {
        val DEFAULT_SLOT = ScheduledSlot.everyDay(TimeSlot(LocalTime.of(22, 0), LocalTime.of(23, 59)))
    }
}
