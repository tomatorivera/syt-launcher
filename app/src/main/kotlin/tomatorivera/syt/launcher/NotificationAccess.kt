package tomatorivera.syt.launcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Target

private fun listener(context: Context) = ComponentName(context, NotificationService::class.java)

/** Whether the user gave syt access to the notifications. */
fun isNotificationAccessGranted(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener(context))

/** Whether the access is needed, as some app is not Normal in [levels], and not given. */
fun isNotificationAccessMissing(context: Context, levels: Map<Target.App, NotificationLevel>): Boolean =
    levels.isNotEmpty() && !isNotificationAccessGranted(context)

/** The screen of Android where the access is given to syt. */
fun notificationAccessSettings(context: Context): Intent =
    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener(context).flattenToString())

/** Warns that the access is missing, so notifications are not filtered. */
@Composable
fun NotificationAccessNotice(onOpenAccess: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.settings_notification_access_off),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(text = stringResource(R.string.settings_notification_access_hint), style = MaterialTheme.typography.bodySmall)
        Button(onClick = onOpenAccess) { Text(stringResource(R.string.settings_notification_access_give)) }
    }
}
