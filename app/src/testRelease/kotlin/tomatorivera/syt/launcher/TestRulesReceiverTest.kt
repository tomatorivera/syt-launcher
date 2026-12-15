package tomatorivera.syt.launcher

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TestRulesReceiverTest {
    @Test
    fun theDailyBuildHasNoTestRulesReceiver() {
        val app = ApplicationProvider.getApplicationContext<SytApplication>()
        for (action in listOf("tomatorivera.syt.launcher.ADD_RULE", "tomatorivera.syt.launcher.CLEAR_RULES")) {
            val receivers = app.packageManager.queryBroadcastReceivers(Intent(action).setPackage(app.packageName), 0)
            assertEquals(0, receivers.size)
        }
    }
}
