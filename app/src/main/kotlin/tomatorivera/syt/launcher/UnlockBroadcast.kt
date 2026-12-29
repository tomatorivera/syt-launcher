package tomatorivera.syt.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

/**
 * Registers [receiver] for the unlock ([Intent.ACTION_USER_PRESENT]). SystemUI sends it, whose uid is not the system's,
 * so a receiver that isn't exported never gets it. Being exported is safe as it is a protected broadcast, which no app
 * can send; this registration must never listen to anything else, and [receiver] must check the action.
 */
fun Context.registerForUnlock(receiver: BroadcastReceiver) {
    registerReceiver(receiver, IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_EXPORTED)
}
