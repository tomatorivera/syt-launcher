package tomatorivera.syt.launcher.data

import android.content.Context
import androidx.core.content.edit

private const val PREFERENCES = "permission_wizard"
private const val KEY_OFFERED = "offered"

/** Whether the permission wizard was already offered, so it doesn't come up by itself again. */
class PermissionWizardStore(private val context: Context) {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }

    val wasOffered: Boolean
        get() = preferences.getBoolean(KEY_OFFERED, false)

    fun markOffered() = preferences.edit { putBoolean(KEY_OFFERED, true) }
}
