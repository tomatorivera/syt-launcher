package tomatorivera.syt.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Today's unlocks and screen time, or the way to give the access they need. */
@Composable
fun DayStatistics(statistics: Statistics, onOpenUsageAccess: () -> Unit) {
    val style = MaterialTheme.typography.bodyLarge
    when (statistics) {
        Statistics.NoAccess -> Text(
            text = stringResource(R.string.launcher_usage_access),
            color = Color.White,
            style = style,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenUsageAccess)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        )
        is Statistics.Available -> Column(Modifier.padding(horizontal = 24.dp)) {
            val usage = statistics.usage
            Text(
                text = stringResource(
                    R.string.launcher_screen_time,
                    usage.screenTime.toHours().toInt(),
                    usage.screenTime.toMinutesPart(),
                ),
                color = Color.White,
                style = style,
            )
            Text(
                text = pluralStringResource(R.plurals.launcher_unlocks, usage.unlocks, usage.unlocks),
                color = Color.White,
                style = style,
            )
        }
    }
}
