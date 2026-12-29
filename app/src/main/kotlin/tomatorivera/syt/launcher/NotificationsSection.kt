package tomatorivera.syt.launcher

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.RETENTION_DAY_OPTIONS

/** The apps whose notifications don't stay in Android's panel, and the way to choose the level of each. */
@Composable
fun NotificationsSection(viewModel: NotificationLevelsViewModel) {
    val apps by viewModel.apps.collectAsState()
    val context = LocalContext.current
    Text(
        text = stringResource(R.string.settings_notifications),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    val hidden = apps.orEmpty().filter { it.level != NotificationLevel.Normal }
    if (hidden.isEmpty()) Text(stringResource(R.string.settings_notifications_all_normal))
    hidden.forEach { app ->
        Text(stringResource(R.string.settings_notifications_app, app.label, stringResource(app.level.label)))
        if (app.isLocked) Text(stringResource(R.string.settings_rule_pending), color = MaterialTheme.colorScheme.error)
    }
    Text(stringResource(R.string.settings_notifications_silence_hint), style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = { context.startActivity(Intent(context, NotificationLevelsActivity::class.java)) }) {
        Text(stringResource(R.string.settings_notifications_choose))
    }
    val retentionDays by viewModel.retentionDays.collectAsState()
    Text(stringResource(R.string.settings_notifications_retention))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RETENTION_DAY_OPTIONS.forEach { days ->
            FilterChip(
                selected = days == retentionDays,
                onClick = { viewModel.setRetentionDays(days) },
                label = { Text(pluralStringResource(R.plurals.settings_notifications_retention_days, days, days)) },
            )
        }
    }
}
