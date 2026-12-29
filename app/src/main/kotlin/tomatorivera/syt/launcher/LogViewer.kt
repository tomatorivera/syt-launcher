package tomatorivera.syt.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.diagnostics.LogEntry
import tomatorivera.syt.launcher.diagnostics.LogLevel

/** The log of the Diagnostics screen: its filters and one item of the list for each entry. */
fun LazyListScope.logViewer(viewModel: DiagnosticsViewModel) {
    item { LogFilters(viewModel) }
    if (viewModel.shownEntries.isEmpty()) {
        item { Text(stringResource(R.string.diagnostics_log_empty)) }
    }
    items(viewModel.shownEntries, key = { it.position }) { LogEntryRow(it) }
}

@Composable
private fun LogFilters(viewModel: DiagnosticsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.diagnostics_log),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
        Chips(
            all = stringResource(R.string.diagnostics_all_levels),
            options = LogLevel.entries,
            selected = viewModel.levelFilter,
            label = { it.label },
            onSelect = viewModel::filterByLevel,
        )
        Chips(
            all = stringResource(R.string.diagnostics_all_components),
            options = LogComponent.entries,
            selected = viewModel.componentFilter,
            label = { it.name },
            onSelect = viewModel::filterByComponent,
        )
    }
}

/** One chip for each of the [options] and one for [all] of them, which is the null selection. */
@Composable
private fun <T : Any> Chips(all: String, options: List<T>, selected: T?, label: (T) -> String, onSelect: (T?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(all) })
        options.forEach { option ->
            FilterChip(selected = selected == option, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

@Composable
private fun LogEntryRow(entry: LogEntry) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val hasDetails = entry.details.isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth().clickable(enabled = hasDetails) { expanded = !expanded }) {
        if (entry.level != null && entry.component != null) {
            Text(
                text = "${entry.time} ${entry.level.label} ${entry.component.name}",
                style = MaterialTheme.typography.labelMedium,
                color = if (entry.level == LogLevel.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(entry.message, style = MaterialTheme.typography.bodySmall)
        if (hasDetails) {
            if (expanded) {
                Text(entry.details, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(stringResource(R.string.diagnostics_show_trace), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
