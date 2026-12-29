package tomatorivera.syt.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytType

@Composable
fun LauncherNotices(notices: List<Notice>, onOpen: (Notice) -> Unit) {
    if (notices.isEmpty()) return
    Column(Modifier.padding(top = 20.dp)) {
        notices.forEach { notice ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onOpen(notice) }.heightIn(min = 48.dp).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_triangle_alert),
                    contentDescription = null,
                    Modifier.size(22.dp),
                    tint = SytColors.Blue,
                )
                Text(
                    text = stringResource(
                        when (notice) {
                            Notice.ControlServiceOff -> R.string.launcher_notice_service_off
                            Notice.NotificationAccessOff -> R.string.launcher_notice_notification_access_off
                            Notice.BatteryOptimized -> R.string.launcher_notice_battery_optimized
                            Notice.Crash -> R.string.launcher_notice_crash
                        },
                    ),
                    color = SytColors.Blue,
                    style = SytType.BodyStrong,
                )
            }
        }
    }
}
