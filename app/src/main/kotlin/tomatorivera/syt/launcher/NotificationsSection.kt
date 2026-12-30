package tomatorivera.syt.launcher

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon

/**
 * What is said before the level of each app: what each icon means, whether no app has a level of its own (see
 * [NotificationLevelsState.changed]), the initial choice until it is made, and how to silence what is hidden.
 */
@Composable
fun NotificationsSection(viewModel: NotificationLevelsViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Legend()
        state?.let { current ->
            if (current.changed.isEmpty()) {
                val allAtDefault = if (current.isInitialChoiceMade) {
                    R.string.settings_notifications_all_filtered
                } else {
                    R.string.settings_notifications_all_normal
                }
                Hint(stringResource(allAtDefault), color = SytColors.Secondary)
            }
            if (!current.isInitialChoiceMade) {
                SytButton(
                    stringResource(R.string.settings_notifications_initial_choice),
                    { context.startActivity(Intent(context, InitialChoiceActivity::class.java)) },
                )
            }
        }
        Hint(stringResource(R.string.settings_notifications_silence_hint))
    }
}

@Composable
private fun Legend() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        NotificationLevel.entries.forEach { level ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SytIcon(level.icon, tint = SytColors.Tertiary, size = 18.dp)
                Hint(stringResource(level.legend))
            }
        }
    }
}

/** The icon that names each level. */
val NotificationLevel.icon: Int
    get() = when (this) {
        NotificationLevel.Normal -> R.drawable.ic_bell
        NotificationLevel.Filtered -> R.drawable.ic_inbox
        NotificationLevel.Ignored -> R.drawable.ic_bell_off
    }

private val NotificationLevel.legend: Int
    get() = when (this) {
        NotificationLevel.Normal -> R.string.notification_legend_normal
        NotificationLevel.Filtered -> R.string.notification_legend_filtered
        NotificationLevel.Ignored -> R.string.notification_legend_ignored
    }
