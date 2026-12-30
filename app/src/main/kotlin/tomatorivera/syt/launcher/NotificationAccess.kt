package tomatorivera.syt.launcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

private fun listener(context: Context) = ComponentName(context, NotificationService::class.java)

/** Whether the user gave syt access to the notifications. */
fun isNotificationAccessGranted(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener(context))

/** The screen of Android where the access is given to syt. */
fun notificationAccessSettings(context: Context): Intent =
    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener(context).flattenToString())
