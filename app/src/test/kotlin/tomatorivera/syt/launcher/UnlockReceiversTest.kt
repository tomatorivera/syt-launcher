package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class UnlockReceiversTest {
    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()

    // Robolectric delivers a broadcast whatever the flags say, so it is the registrations that are looked at.
    @Test
    fun whoWaitsForTheUnlockIsExportedAndListensToNothingElseThere() {
        Robolectric.setupService(ControlService::class.java).onServiceConnected()
        awaitUntil("the alarm of the connected service") {
            DiagnosticLog.current.readAll().contains("because the control service connected")
        }

        val unlock = shadowOf(app).registeredReceivers.filter { it.intentFilter.hasAction(Intent.ACTION_USER_PRESENT) }

        // The usage count, the essential apps and the screen.
        assertEquals(3, unlock.size)
        unlock.forEach { registration ->
            val name = registration.broadcastReceiver.javaClass.name
            assertEquals(name, Context.RECEIVER_EXPORTED, registration.flags and Context.RECEIVER_EXPORTED)
            val actions = registration.intentFilter.actionsIterator().asSequence().toList()
            assertEquals(name, listOf(Intent.ACTION_USER_PRESENT), actions)
        }
    }
}
