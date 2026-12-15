package tomatorivera.syt.launcher.diagnostics

import android.util.Log

/** Severity of a log entry, from most to least severe. */
enum class LogLevel(val label: String, val priority: Int) {
    ERROR("ERROR", Log.ERROR),
    WARN("WARN", Log.WARN),
    INFO("INFO", Log.INFO),
    DEBUG("DEBUG", Log.DEBUG),
}
