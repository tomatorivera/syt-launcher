package tomatorivera.syt.launcher

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

/** Whether the user has turned the control service on in Android's accessibility settings. */
fun isControlServiceEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?: return false
    val service = ComponentName(context, ControlService::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == service }
}
