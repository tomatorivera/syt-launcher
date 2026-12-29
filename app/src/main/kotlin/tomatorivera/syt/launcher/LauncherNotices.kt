package tomatorivera.syt.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** The error color of a dark scheme: the notices sit on the dark veil whatever the system's theme. */
private val NOTICE_COLOR = Color(0xFFFFB4AB)

@Composable
fun LauncherNotices(notices: List<Notice>, onOpen: (Notice) -> Unit) {
    notices.forEach { notice ->
        Text(
            text = stringResource(
                when (notice) {
                    Notice.ControlServiceOff -> R.string.settings_service_off
                    Notice.NotificationAccessOff -> R.string.settings_notification_access_off
                    Notice.BatteryOptimized -> R.string.settings_battery_optimized
                    Notice.Crash -> R.string.settings_crash_notice
                },
            ),
            color = NOTICE_COLOR,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth().clickable { onOpen(notice) }.padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}
