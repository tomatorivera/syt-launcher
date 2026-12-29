package tomatorivera.syt.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Emits when collected, then on every new minute and when the time or the time zone is changed. */
fun Context.minuteTicks(): Flow<Unit> = broadcasts(
    Intent.ACTION_TIME_TICK,
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED,
    emitOnStart = true,
)

/** Emits each time the user unlocks the phone, while collected. */
fun Context.unlocks(): Flow<Unit> = broadcasts(Intent.ACTION_USER_PRESENT, emitOnStart = false)

private fun Context.broadcasts(vararg actions: String, emitOnStart: Boolean): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(Unit)
        }
    }
    val filter = IntentFilter()
    actions.forEach(filter::addAction)
    registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    if (emitOnStart) trySend(Unit)
    awaitClose { unregisterReceiver(receiver) }
}
