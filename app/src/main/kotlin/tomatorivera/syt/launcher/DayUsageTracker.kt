package tomatorivera.syt.launcher

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.DayUsageStore
import tomatorivera.syt.launcher.rules.DayUsage
import tomatorivera.syt.launcher.rules.UsageCount

/**
 * Counts the day's usage while the process lives, from the screen and unlock broadcasts. It never wakes up by itself:
 * [observe] and [observeNowAndThen] are called on what already happens, to keep the stored totals close to the present.
 * [worker] must run one task at a time, in order, off the main thread: everything that reads or writes happens there.
 */
class DayUsageTracker(
    private val context: Context,
    private val clock: Clock,
    private val worker: CoroutineDispatcher,
) {
    private val scope = CoroutineScope(SupervisorJob() + worker)
    private val store = DayUsageStore(context)

    // Only the worker touches this.
    private var count: UsageCount? = null

    private val _usage = MutableStateFlow<DayUsage?>(null)

    /** The totals as of the last signal; null until the stored ones are read. */
    val usage: StateFlow<DayUsage?> = _usage.asStateFlow()

    // Only the main thread touches this.
    private var lastObservedNowAndThen: Instant? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> update { now -> unlocked(now) }
                Intent.ACTION_SCREEN_OFF -> update { now -> screenOff(now) }
                Intent.ACTION_TIME_CHANGED -> update { now -> clockChanged(now) }
                // Screen on: in use only if nothing has to be unlocked.
                else -> observe()
            }
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        // The phone may already be in use.
        observe()
    }

    fun stop() {
        context.unregisterReceiver(receiver)
    }

    /** Looks at the phone now, and counts the time if it is in use. */
    fun observe() = update { now -> observed(now, isInUse()) }

    /** Like [observe], for signals that come in bursts: at most once a minute. Call it from the main thread. */
    fun observeNowAndThen() {
        val now = clock.instant()
        val last = lastObservedNowAndThen
        if (last != null && Duration.between(last, now).abs() < MINIMUM_INTERVAL) return
        lastObservedNowAndThen = now
        observe()
    }

    private fun update(change: UsageCount.(ZonedDateTime) -> UsageCount) {
        val now = ZonedDateTime.now(clock)
        scope.launch {
            val before = count ?: UsageCount(store.read() ?: DayUsage(LocalDate.now(clock)))
            val after = before.change(now)
            count = after
            if (after.totals != _usage.value) {
                store.write(after.totals)
                _usage.value = after.totals
            }
        }
    }

    private fun isInUse(): Boolean =
        context.getSystemService(PowerManager::class.java).isInteractive &&
            !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private companion object {
        val MINIMUM_INTERVAL: Duration = Duration.ofMinutes(1)
    }
}
