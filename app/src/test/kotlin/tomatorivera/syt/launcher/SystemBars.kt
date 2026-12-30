package tomatorivera.syt.launcher

import android.app.Activity
import androidx.core.view.WindowCompat
import org.junit.Assert.assertFalse

/** "Light appearance" means dark icons, which would not be seen over a black screen. */
fun assertLightIconsInTheBars(activity: Activity) {
    val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    assertFalse("dark icons in the status bar", bars.isAppearanceLightStatusBars)
    assertFalse("dark icons in the navigation bar", bars.isAppearanceLightNavigationBars)
}
