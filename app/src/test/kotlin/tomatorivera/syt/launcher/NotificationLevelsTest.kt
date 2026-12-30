package tomatorivera.syt.launcher

import android.os.Looper
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.NotificationLevel.Filtered
import tomatorivera.syt.launcher.rules.NotificationLevel.Ignored
import tomatorivera.syt.launcher.rules.NotificationLevel.Normal
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.UNDO_WINDOW
import tomatorivera.syt.launcher.rules.undoableEntries
import tomatorivera.syt.launcher.ui.SEARCH_FIELD_TAG

private const val WAIT_MS = 10_000L
private val INSTAGRAM = Target.App("com.instagram.android")

private val app get() = ApplicationProvider.getApplicationContext<TestSytApplication>()

private fun level(): NotificationLevel =
    runBlocking { app.notificationRepository.levels.first().of(INSTAGRAM) }

private fun pending() = runBlocking { app.configChanges.pending.first() }

private fun windows() = runBlocking { app.configChanges.undoWindows.first() }

private fun submit(level: NotificationLevel) = runBlocking { app.configChanges.submit(SetNotificationLevel(INSTAGRAM, level)) }

private fun undoOffered() {
    undoableEntries(windows()).singleOrNull()?.let { runBlocking { app.configChanges.undo(it.id) } }
}

private fun cancelPending() {
    pending().forEach { runBlocking { app.configChanges.cancel(it.id) } }
}

/**
 * What the levels should do while no time passes, written apart from how they do it. [before] are the levels there were
 * right before each step that hid more and can still be taken back, the oldest first.
 */
private data class Expected(
    val level: NotificationLevel = Normal,
    val before: List<NotificationLevel> = emptyList(),
    val pending: NotificationLevel? = null,
) {
    // Only the margins of what shows more than now are of any use.
    private fun at(next: NotificationLevel) = Expected(next, before.filter { next > it })

    fun after(action: NotificationLevel?, undo: Boolean): Expected = when {
        action != null && action > level -> Expected(action, before + level)
        action != null && action < level -> if (before.any { action >= it }) at(action) else copy(pending = action)
        action != null -> copy(pending = null)
        undo && pending == null && before.isNotEmpty() -> at(before.first())
        undo -> this
        else -> copy(pending = null)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class, qualifiers = "w400dp-h1600dp")
// Tall: the list is lazy, and a row moves down it as its level changes.
class NotificationLevelsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun ignoringAppliesAtOnceAndCanBeUndone() {
        assertEquals(ChangeResult.Undoable(app.clock.instant() + UNDO_WINDOW), submit(Ignored))
        assertEquals(Ignored, level())

        undoOffered()

        assertEquals(Normal, level())
    }

    @Test
    fun goingBackToNormalWaitsAndThenApplies() {
        submit(Ignored)
        app.clock.set(app.clock.instant() + UNDO_WINDOW)

        assertEquals(ChangeResult.Delayed(app.clock.instant() + app.changeDelay), submit(Normal))
        assertEquals(Ignored, level())

        app.clock.set(app.clock.instant() + app.changeDelay)
        runBlocking { app.configChanges.applyDue() }
        assertEquals(Normal, level())
    }

    @Test
    fun aPendingLevelAppliedClosesTheUndoOfTheOldOne() {
        submit(Ignored)
        app.clock.set(app.clock.instant() + UNDO_WINDOW - app.changeDelay)
        submit(Filtered)
        app.clock.set(app.clock.instant() + app.changeDelay)

        runBlocking { app.configChanges.applyDue() }

        assertEquals(Filtered, level())
        assertEquals(emptyList<Any>(), windows())
    }

    /** Every sequence of four changes, undos and cancellations: none makes the level more visible before its time. */
    @Test
    fun noCombinationOfChangesUndosAndCancellationsLoosensEarly() {
        val steps: List<Triple<String, NotificationLevel?, Boolean>> =
            NotificationLevel.entries.map { Triple(it.name, it, false) } +
                Triple("undo", null, true) + Triple("cancel", null, false)
        val sequences = (1..4).fold(listOf(emptyList<Triple<String, NotificationLevel?, Boolean>>())) { built, _ ->
            built.flatMap { sequence -> steps.map { sequence + it } }
        }.filter { sequence -> sequence.first().second.let { it == Filtered || it == Ignored } }

        sequences.forEach { sequence ->
            var expected = Expected()
            sequence.forEachIndexed { index, (_, action, undo) ->
                when {
                    action != null -> submit(action)
                    undo -> undoOffered()
                    else -> cancelPending()
                }
                expected = expected.after(action, undo)
                assertEquals("${sequence.take(index + 1).map { it.first }}", expected.level, level())
            }
            cancelPending()
            app.clock.set(app.clock.instant() + UNDO_WINDOW)
            runBlocking {
                app.configChanges.applyDue()
                app.notificationRepository.setLevel(INSTAGRAM, Normal)
            }
        }
    }

    @Test
    fun theLevelsAreChosenOnTheirScreenWithoutSytInTheList() {
        ActivityScenario.launch(NotificationLevelsActivity::class.java).use {
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Instagram")).fetchSemanticsNodes().isNotEmpty() }
            val ownLabel = TestSytApplication.FAKE_APPS.single { it.packageName == app.packageName }.label
            assertEquals(0, compose.onAllNodes(hasText(ownLabel)).fetchSemanticsNodes().size)
            val filtered = hasContentDescription("Filtrada para Instagram")

            compose.onNode(filtered).performScrollTo().performClick()

            awaitUntil("the level was not stored") {
                shadowOf(Looper.getMainLooper()).idle()
                level() == Filtered
            }
            // The screen follows the database a moment later.
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(filtered and isSelected()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(filtered).assertIsSelected()
            // Past its margin, or showing it again would not wait.
            app.clock.set(app.clock.instant() + UNDO_WINDOW)

            compose.onNode(hasContentDescription("Normal para Instagram")).performClick()

            awaitUntil("the change was not left pending") {
                shadowOf(Looper.getMainLooper()).idle()
                pending().isNotEmpty()
            }
            compose.waitUntil(WAIT_MS) {
                compose.onAllNodes(hasText(app.getString(R.string.settings_rule_pending))).fetchSemanticsNodes().isNotEmpty()
            }
            // The level in force cancels the wait.
            compose.onNode(filtered).assertIsEnabled().performClick()
            awaitUntil("the wait was not cancelled") {
                shadowOf(Looper.getMainLooper()).idle()
                pending().isEmpty()
            }
        }
    }

    @Test
    fun theLevelsAreSearchedByName() {
        ActivityScenario.launch(NotificationLevelsActivity::class.java).use {
            val instagram = hasContentDescription("Filtrada para Instagram")
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(instagram).fetchSemanticsNodes().isNotEmpty() }

            compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextReplacement("CHRÓ")
            // It keeps its name for TalkBack with something written.
            compose.onNodeWithTag(SEARCH_FIELD_TAG).assert(hasText("Buscar app"))

            compose.onNodeWithText("chrome").assertExists()
            compose.onNode(instagram).assertDoesNotExist()
            compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextReplacement("zzz")
            compose.onNodeWithText("No hay resultados.").assertExists()
        }
    }

    @Test
    fun settingsListsTheAppsThatAreNotNormalAndTheirPendingChange() {
        submit(Ignored)
        app.clock.set(app.clock.instant() + Duration.ofHours(1))
        submit(Normal)

        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.waitUntil(WAIT_MS) {
                compose.onAllNodes(hasText("Pasar las notificaciones de Instagram a Normal")).fetchSemanticsNodes().isNotEmpty()
            }
        }
        ActivityScenario.launch(NotificationLevelsActivity::class.java).use {
            val ignored = hasContentDescription("Ignorada para Instagram")
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(ignored and isSelected()).fetchSemanticsNodes().isNotEmpty() }
            // What waits is listed on top, to be cancelled there.
            compose.waitUntil(WAIT_MS) {
                compose.onAllNodes(hasContentDescription("Cancelar cambio")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasText(app.getString(R.string.settings_rule_pending))).performScrollTo()
        }
        assertEquals(
            true,
            DiagnosticLog.current.readAll().contains("setting the notification level of com.instagram.android to ignored"),
        )
    }
}
