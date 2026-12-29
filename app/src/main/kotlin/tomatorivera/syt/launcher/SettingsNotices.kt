package tomatorivera.syt.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.SytType.RowTitle

/** The notices that apply, each with what solves it. */
@Composable
fun Notices(
    notices: List<Notice>,
    onOpenCrashReport: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenPermission: (SystemPermission) -> Unit,
) {
    notices.forEach { notice ->
        when (notice) {
            Notice.ControlServiceOff -> NoticeBlock(
                stringResource(R.string.settings_service_off),
                stringResource(R.string.settings_service_restricted_hint),
            ) {
                SytButton(
                    stringResource(R.string.settings_service_restricted),
                    onOpenAppInfo,
                    kind = SytButtonKind.Outlined,
                )
                SytButton(stringResource(R.string.settings_service_enable), { onOpenPermission(SystemPermission.Accessibility) })
            }
            Notice.NotificationAccessOff -> NoticeBlock(
                stringResource(R.string.settings_notification_access_off),
                stringResource(R.string.settings_notification_access_hint),
            ) {
                SytButton(
                    stringResource(R.string.settings_notification_access_give),
                    { onOpenPermission(SystemPermission.Notifications) },
                )
            }
            Notice.BatteryOptimized -> NoticeBlock(
                stringResource(R.string.settings_battery_optimized),
                stringResource(R.string.settings_battery_hint),
            ) {
                SytButton(stringResource(R.string.settings_battery_request), { onOpenPermission(SystemPermission.Battery) })
            }
            Notice.Crash -> NoticeBlock(
                stringResource(R.string.settings_crash_notice),
                hint = null,
                modifier = Modifier.clickable(role = Role.Button, onClick = onOpenCrashReport),
            ) {}
        }
    }
}

@Composable
private fun NoticeBlock(title: String, hint: String?, modifier: Modifier = Modifier, actions: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SytIcon(R.drawable.ic_triangle_alert, tint = MaterialTheme.colorScheme.error)
            Text(title, Modifier.weight(1f), style = SytType.RowTitle)
        }
        hint?.let { Hint(it) }
        actions()
    }
}
