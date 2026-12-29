package tomatorivera.syt.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.rules.DayUsage
import tomatorivera.syt.launcher.ui.IconValue

/** Today's unlocks and usage time, each named by its icon. */
@Composable
fun DayUsageSummary(usage: DayUsage) {
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        IconValue(
            R.drawable.ic_lock_open,
            value = usage.unlocks.toString(),
            description = pluralStringResource(R.plurals.launcher_unlocks, usage.unlocks, usage.unlocks),
        )
        IconValue(
            R.drawable.ic_hourglass,
            value = usage.usageTime.text(LocalResources.current),
            description = stringResource(
                R.string.launcher_usage_time,
                usage.usageTime.toHours().toInt(),
                usage.usageTime.toMinutesPart(),
            ),
        )
    }
}
