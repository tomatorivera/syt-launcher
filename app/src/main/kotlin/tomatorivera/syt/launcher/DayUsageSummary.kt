package tomatorivera.syt.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.rules.DayUsage

/** Today's unlocks and screen time. */
@Composable
fun DayUsageSummary(usage: DayUsage) {
    val style = MaterialTheme.typography.bodyLarge
    Column(Modifier.padding(horizontal = 24.dp)) {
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
