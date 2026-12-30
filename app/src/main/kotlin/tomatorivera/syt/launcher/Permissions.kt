package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** A permission or service can be granted and still not be working. */
enum class PermissionState(@StringRes val label: Int) {
    Missing(R.string.permission_missing),
    NotRunning(R.string.permission_not_running),
    Active(R.string.permission_active),
}

/** How a permission or service stands right now. */
data class PermissionStatus(val permission: SystemPermission, val state: PermissionState)

/**
 * The permissions and services the app needs from the user: the only list of them, for the diagnostics, the wizard,
 * the notices and the report. A new one is one more entry.
 */
enum class SystemPermission(
    @StringRes val title: Int,
    @StringRes val purpose: Int,
    /** Android keeps it behind "restricted settings" for an app that doesn't come from the Play Store. */
    val isRestrictedSetting: Boolean = false,
) {
    Accessibility(R.string.permission_accessibility, R.string.permission_accessibility_purpose, isRestrictedSetting = true) {
        override fun state(context: Context) = when {
            !isControlServiceEnabled(context) -> PermissionState.Missing
            context.sytApplication.controlService == null -> PermissionState.NotRunning
            else -> PermissionState.Active
        }

        override fun settingsIntent(context: Context) = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    },
    Battery(R.string.permission_battery, R.string.permission_battery_purpose) {
        override fun state(context: Context) =
            if (isIgnoringBatteryOptimizations(context)) PermissionState.Active else PermissionState.Missing

        // Android's dialog shows nothing once the app is excluded: then only the list lets the user change it.
        override fun settingsIntent(context: Context) =
            if (isIgnoringBatteryOptimizations(context)) {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            } else {
                batteryExclusionRequest(context)
            }
    },
    HomeScreen(R.string.permission_home_screen, R.string.permission_home_screen_purpose) {
        override fun state(context: Context) =
            if (isHomeScreen(context)) PermissionState.Active else PermissionState.Missing

        override fun settingsIntent(context: Context) = Intent(Settings.ACTION_HOME_SETTINGS)
    },
    Notifications(R.string.permission_notifications, R.string.permission_notifications_purpose, isRestrictedSetting = true) {
        override fun state(context: Context) = when {
            !isNotificationAccessGranted(context) -> PermissionState.Missing
            !context.sytApplication.isNotificationListenerConnected -> PermissionState.NotRunning
            else -> PermissionState.Active
        }

        override fun settingsIntent(context: Context) = notificationAccessSettings(context)
    };

    abstract fun state(context: Context): PermissionState

    /** Android's screen where the user changes it. */
    abstract fun settingsIntent(context: Context): Intent
}

fun permissionStatuses(context: Context): List<PermissionStatus> =
    SystemPermission.entries.map { PermissionStatus(it, it.state(context)) }

/** The app's own info screen in Android, where restricted settings are allowed from the three dots menu. */
fun appInfoIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

/**
 * Opens a screen of Android, telling the user if the phone doesn't have it. Outside an activity the [intent] needs
 * [Intent.FLAG_ACTIVITY_NEW_TASK].
 */
fun Context.openSystemSettings(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        DiagnosticLog.current.error(LogComponent.Settings, "Could not open ${intent.action} ${intent.data}", e)
        Toast.makeText(this, R.string.settings_open_failed, Toast.LENGTH_LONG).show()
    }
}

/** The icon that goes with each permission. */
val SystemPermission.icon: Int
    get() = when (this) {
        SystemPermission.Accessibility -> R.drawable.ic_shield
        SystemPermission.Battery -> R.drawable.ic_battery_full
        SystemPermission.HomeScreen -> R.drawable.ic_house
        SystemPermission.Notifications -> R.drawable.ic_bell
    }
