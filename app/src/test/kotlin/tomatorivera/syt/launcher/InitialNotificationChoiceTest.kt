package tomatorivera.syt.launcher

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.NotificationLevel.Filtered
import tomatorivera.syt.launcher.rules.NotificationLevel.Ignored
import tomatorivera.syt.launcher.rules.NotificationLevel.Normal
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.UNDO_WINDOW

private val INSTAGRAM = Target.App("com.instagram.android")
private val TWITTER = Target.App("com.twitter.android")
private val CHROME = Target.App("com.android.chrome")

private val app get() = ApplicationProvider.getApplicationContext<TestSytApplication>()

private fun levels() = runBlocking { app.notificationRepository.levels.first() }

private fun confirm(vararg notifying: Target.App) =
    runBlocking { app.configChanges.confirmInitialNotificationChoice(notifying.toSet()) }

private fun submit(target: Target.App, level: tomatorivera.syt.launcher.rules.NotificationLevel) =
    runBlocking { app.configChanges.submit(SetNotificationLevel(target, level)) }

private fun pending() = runBlocking { app.configChanges.pending.first() }

private fun undoWindows() = runBlocking { app.configChanges.undoWindows.first() }

private fun applyWhatWaits() {
    app.clock.set(app.clock.instant() + app.changeDelay)
    runBlocking { app.configChanges.applyDue() }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class InitialNotificationChoiceTest {
    @Test
    fun itAppliesAtOnceWithNothingWaitingAndKeepsTheLevelsChosenBefore() {
        submit(CHROME, Ignored)

        assertTrue(confirm(INSTAGRAM, CHROME))

        assertEquals(Normal, levels().of(INSTAGRAM))
        assertEquals(Ignored, levels().of(CHROME))
        assertEquals(Filtered, levels().of(TWITTER))
        assertEquals(emptyList<Any>(), pending())
    }

    @Test
    fun itIsMadeOnlyOnce() {
        assertTrue(confirm(INSTAGRAM))

        assertFalse(confirm(INSTAGRAM, TWITTER))

        assertEquals(Filtered, levels().of(TWITTER))
    }

    @Test
    fun showingAnAppAfterItWaits() {
        confirm(INSTAGRAM)

        assertTrue(submit(TWITTER, Normal) is ChangeResult.Delayed)
        assertEquals(Filtered, levels().of(TWITTER))

        applyWhatWaits()
        assertEquals(Normal, levels().of(TWITTER))
    }

    @Test
    fun whatWasWaitingBeforeItStillApplies() {
        submit(TWITTER, Ignored)
        app.clock.set(app.clock.instant() + UNDO_WINDOW)
        submit(TWITTER, Normal)

        confirm(INSTAGRAM)
        assertEquals(Ignored, levels().of(TWITTER))

        applyWhatWaits()
        assertEquals(Normal, levels().of(TWITTER))
    }

    @Test
    fun undoingAfterItWhatWasDoneBeforeItGoesBackToTheNewDefault() {
        submit(TWITTER, Ignored)
        val window = undoWindows().single()

        confirm(INSTAGRAM)
        runBlocking { app.configChanges.undo(window.id) }

        assertEquals(Filtered, levels().of(TWITTER))
    }
}
