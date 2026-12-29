package tomatorivera.syt.launcher

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import tomatorivera.syt.launcher.rules.DayUsage
import tomatorivera.syt.launcher.rules.UsageEvent
import tomatorivera.syt.launcher.rules.dayUsage
import tomatorivera.syt.launcher.rules.startOfDay

/** Whether the user has given syt access to the usage of the phone, in Android's settings. */
fun hasUsageAccess(context: Context): Boolean {
    val mode = context.getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    if (mode == AppOpsManager.MODE_DEFAULT) {
        return context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

/** Reads today's usage from Android. It queries the system, so it isn't for the main thread. */
class DayUsageReader(private val context: Context, private val clock: Clock) {
    /** Today's usage, or null without usage access. */
    fun read(): DayUsage? {
        if (!hasUsageAccess(context)) return null
        val now = ZonedDateTime.now(clock)
        // From a day before midnight, to see what was already open at midnight.
        val begin = startOfDay(now).minus(Duration.ofDays(1))
        val manager = context.getSystemService(UsageStatsManager::class.java)
        val recorded = manager.queryEvents(begin.toEpochMilli(), now.toInstant().toEpochMilli())
        val events = mutableListOf<UsageEvent>()
        val event = UsageEvents.Event()
        while (recorded.getNextEvent(event)) {
            toUsageEvent(event)?.let(events::add)
        }
        return dayUsage(events, now, context.packageName)
    }

    private fun toUsageEvent(event: UsageEvents.Event): UsageEvent? {
        val at = Instant.ofEpochMilli(event.timeStamp)
        return when (event.eventType) {
            UsageEvents.Event.ACTIVITY_RESUMED -> UsageEvent.Resumed(at, event.packageName, event.className.orEmpty())
            UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED ->
                UsageEvent.Paused(at, event.packageName, event.className.orEmpty())
            UsageEvents.Event.SCREEN_INTERACTIVE -> UsageEvent.ScreenOn(at)
            // A shutdown ends whatever was on screen, like the screen going off.
            UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEvent.ScreenOff(at)
            UsageEvents.Event.DEVICE_STARTUP -> UsageEvent.ScreenOn(at)
            UsageEvents.Event.KEYGUARD_HIDDEN -> UsageEvent.Unlocked(at)
            else -> null
        }
    }
}
