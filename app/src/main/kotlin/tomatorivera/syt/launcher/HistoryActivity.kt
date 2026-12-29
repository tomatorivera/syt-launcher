package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.rules.DayBlockedAttempts
import tomatorivera.syt.launcher.rules.Reason
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

/** The reasons written and the blocked attempts, week by week (RF-48, RF-49). */
class HistoryActivity : ComponentActivity() {
    private val viewModel: HistoryViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                HistoryViewModel(
                    reasons = app.reasonRepository,
                    attempts = app.blockedAttempts,
                    apps = app.appListCache.apps,
                    clock = app.clock,
                    minuteTicks = app.minuteTicks(),
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.observe() } }
        setContent {
            SytTheme { HistoryScreen(viewModel) }
        }
    }
}

private val DATE_FORMAT = DateTimeFormatter.ofPattern("d/M/yyyy")
private val REASON_DATE_FORMAT = DateTimeFormatter.ofPattern("d/M")

/** The test tag of the attempts of the day at [index] of the week, Monday being 0. */
fun historyDayTag(index: Int) = "history_day_$index"

@Composable
private fun HistoryScreen(viewModel: HistoryViewModel) {
    val state by viewModel.state.collectAsState()
    Surface(modifier = Modifier.fillMaxSize()) {
        state?.let { History(it, viewModel) }
    }
}

@Composable
private fun History(state: HistoryState, viewModel: HistoryViewModel) {
    val history = state.history
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    val days = stringArrayResource(R.array.day_abbreviations)
    LazyColumn(
        modifier = Modifier.safeDrawingPadding().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.history_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = viewModel::showPreviousWeek) {
                    Text(stringResource(R.string.history_previous_week))
                }
                OutlinedButton(onClick = viewModel::showNextWeek, enabled = state.hasNextWeek) {
                    Text(stringResource(R.string.history_next_week))
                }
            }
        }
        item {
            val week = history.week
            val first = week.monday.format(DATE_FORMAT)
            val last = week.days.last().format(DATE_FORMAT)
            Text(stringResource(R.string.history_week, first, last), style = MaterialTheme.typography.titleMedium)
        }
        if (history.targets.isNotEmpty()) {
            item {
                val targets = history.targets
                    .map { it to resources.targetText(it, state.labels) }
                    .sortedBy { it.second.lowercase() }
                TargetFilter(targets, history.filter, viewModel::filterBy)
            }
        }
        item { Text(stringResource(R.string.history_blocked_attempts), style = MaterialTheme.typography.titleMedium) }
        item { AttemptsByDay(history.attempts, days) }
        item { Text(stringResource(R.string.history_reasons), style = MaterialTheme.typography.titleMedium) }
        if (history.reasons.isEmpty()) {
            item { Text(stringResource(R.string.history_reasons_empty)) }
        }
        items(history.reasons) { reason ->
            val day = days[reason.at.dayOfWeek.ordinal]
            ReasonEntry(reason, "$day ${reason.at.format(REASON_DATE_FORMAT)} ${reason.at.format(time)}", resources.targetText(reason.target, state.labels))
        }
    }
}

@Composable
private fun TargetFilter(targets: List<Pair<Target, String>>, selected: Target?, onSelect: (Target?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text(stringResource(R.string.history_all_targets)) },
        )
        targets.forEach { (target, name) ->
            FilterChip(selected = selected == target, onClick = { onSelect(target) }, label = { Text(name) })
        }
    }
}

@Composable
private fun AttemptsByDay(attempts: List<DayBlockedAttempts>, dayNames: Array<String>) {
    Row(modifier = Modifier.fillMaxWidth()) {
        attempts.forEachIndexed { index, day ->
            Column(
                modifier = Modifier.weight(1f).testTag(historyDayTag(index)).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(dayNames[day.day.dayOfWeek.ordinal], style = MaterialTheme.typography.labelMedium)
                Text(day.count.toString(), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun ReasonEntry(reason: Reason, time: String, targetName: String) {
    Column {
        Text(
            text = stringResource(R.string.history_reason_header, time, targetName),
            style = MaterialTheme.typography.labelMedium,
        )
        Text(reason.text)
    }
}
