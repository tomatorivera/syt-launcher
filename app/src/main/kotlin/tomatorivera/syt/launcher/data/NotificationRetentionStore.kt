package tomatorivera.syt.launcher.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tomatorivera.syt.launcher.rules.DEFAULT_RETENTION_DAYS
import tomatorivera.syt.launcher.rules.RETENTION_DAY_OPTIONS

private const val DAYS_KEY = "retention_days"

/** How many days filtered notifications are kept. It isn't a restriction, so a change applies at once. */
class NotificationRetentionStore(context: Context) {
    // Read on first use, so starting the app doesn't wait for it.
    private val preferences by lazy { context.getSharedPreferences("notifications", Context.MODE_PRIVATE) }

    private val current by lazy {
        val stored = preferences.getInt(DAYS_KEY, DEFAULT_RETENTION_DAYS)
        MutableStateFlow(if (stored in RETENTION_DAY_OPTIONS) stored else DEFAULT_RETENTION_DAYS)
    }

    val days: StateFlow<Int> get() = current

    fun setDays(days: Int) {
        require(days in RETENTION_DAY_OPTIONS) { "Not a retention option: $days" }
        preferences.edit { putInt(DAYS_KEY, days) }
        current.value = days
    }
}
