package tomatorivera.syt.launcher

import android.content.Context
import android.os.PowerManager

/** Whether Android leaves syt out of the battery optimization, which would stop the control service. */
fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
