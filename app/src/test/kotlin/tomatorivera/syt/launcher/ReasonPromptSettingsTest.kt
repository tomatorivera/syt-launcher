package tomatorivera.syt.launcher

import android.app.Activity
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.UNDO_WINDOW

private const val WAIT_MS = 10_000L

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ReasonPromptSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ReasonPromptsActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<SytApplication>()

    private fun markedTargets() = runBlocking { app.reasonRepository.prompts.first() }.map { it.target }

    private fun minLength() = runBlocking { app.reasonRepository.minLength.first() }

    private fun nodes(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes()

    @Test
    fun marksAnAppAndASiteAndRemovesOne() {
        // Enabled once the targets are read.
        val pick = hasContentDescription("Elegir apps y sitios que piden razón") and isEnabled()
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(pick).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(pick).performScrollTo().performClick()
        val pickerIntent = shadowOf(compose.activity).nextStartedActivityForResult.intent
        assertEquals(AppPickerActivity::class.java.name, pickerIntent.component?.className)

        shadowOf(compose.activity).receiveResult(
            pickerIntent,
            Activity.RESULT_OK,
            Intent()
                .putExtra(AppPickerActivity.EXTRA_PACKAGES, arrayOf("com.instagram.android"))
                .putExtra(AppPickerActivity.EXTRA_DOMAINS, arrayOf("youtube.com")),
        )

        // Each target is its own change, so they appear one at a time.
        compose.waitUntil(WAIT_MS) { nodes("Instagram").isNotEmpty() && nodes("Sitio: youtube.com").isNotEmpty() }
        compose.onNodeWithText("Sitio: youtube.com").performScrollTo().assertIsDisplayed()
        assertEquals(listOf(Target.App("com.instagram.android"), Target.Domain("youtube.com")), markedTargets())

        runBlocking { app.reasonRepository.unmark(Target.Domain("youtube.com")) }
        compose.waitUntil(WAIT_MS) { nodes("Sitio: youtube.com").isEmpty() }
        // Past the margin of having marked it, or it would go at once.
        val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
        app.clock.set(app.clock.instant() + UNDO_WINDOW)
        compose.onNodeWithContentDescription("Quitar Instagram").performScrollTo().performClick()

        // Removing it waits: it keeps asking until then.
        compose.waitUntil(WAIT_MS) { nodes("Tiene un cambio pendiente").isNotEmpty() }
        assertEquals(listOf<Target>(Target.App("com.instagram.android")), markedTargets())
        // The row goes back to what is in force, which cancels the wait; asking again waits again.
        compose.onNodeWithContentDescription("Mantener el pedido de razón de Instagram").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { nodes("Tiene un cambio pendiente").isEmpty() }
        compose.onNodeWithContentDescription("Quitar Instagram").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { nodes("Tiene un cambio pendiente").isNotEmpty() }

        applyAfterTheWait()

        compose.waitUntil(WAIT_MS) { nodes("Ninguna app ni sitio pide una razón.").isNotEmpty() }
        assertEquals(emptyList<Target>(), markedTargets())
    }

    private fun applyAfterTheWait() {
        val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
        app.clock.set(app.clock.instant() + app.changeDelay)
        runBlocking { app.alarmScheduler.reschedule(RescheduleReason.AlarmFired) }
    }

    @Test
    fun raisingTheMinimumAppliesAtOnce() {
        compose.waitUntil(WAIT_MS) { nodes("50").isNotEmpty() }

        compose.onNodeWithText("50").performScrollTo().performTextClearance()
        compose.onNodeWithText("Mínimo de caracteres").performTextInput("80")
        compose.onNodeWithText("Guardar mínimo").performScrollTo().performClick()

        compose.waitUntil(WAIT_MS) { minLength() == 80 }
        assertEquals(0, runBlocking { app.configChanges.pending.first() }.size)
    }

    @Test
    fun changesTheMinimumLengthAndRejectsOneOutOfRange() {
        compose.waitUntil(WAIT_MS) { nodes("50").isNotEmpty() }

        compose.onNodeWithText("50").performScrollTo().performTextClearance()
        compose.onNodeWithText("Mínimo de caracteres").performTextInput("5")
        compose.onNodeWithText("Guardar mínimo").performScrollTo().performClick()
        compose.onNodeWithText("Tiene que ser un número entre 10 y 500.").performScrollTo().assertIsDisplayed()
        assertEquals(50, minLength())

        compose.onNodeWithText("5").performScrollTo().performTextClearance()
        compose.onNodeWithText("Mínimo de caracteres").performTextInput("20")
        compose.onNodeWithText("Guardar mínimo").performScrollTo().performClick()

        // Lowering it waits.
        compose.waitUntil(WAIT_MS) { nodes("Tiene un cambio pendiente").isNotEmpty() }
        assertEquals(50, minLength())
        // Saving the value in force cancels it.
        compose.onNodeWithText("Guardar mínimo").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(WAIT_MS) { nodes("Tiene un cambio pendiente").isEmpty() }

        compose.onNodeWithText("50").performScrollTo().performTextClearance()
        compose.onNodeWithText("Mínimo de caracteres").performTextInput("20")
        compose.onNodeWithText("Guardar mínimo").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { nodes("Tiene un cambio pendiente").isNotEmpty() }
        applyAfterTheWait()
        compose.waitUntil(WAIT_MS) { minLength() == 20 }
    }

    private fun saveMinimum(current: String, typed: String) {
        compose.waitUntil(WAIT_MS) { nodes(current).isNotEmpty() }
        compose.onNodeWithText(current).performScrollTo().performTextClearance()
        compose.onNodeWithText("Mínimo de caracteres").performTextInput(typed)
        compose.onNodeWithText("Guardar mínimo").performScrollTo().performClick()
    }

    @Test
    fun theMinimumFieldShowsTheOneInForceWhileALowerOneWaits() {
        saveMinimum(current = "50", typed = "20")

        compose.waitUntil(WAIT_MS) { nodes("Tiene un cambio pendiente").isNotEmpty() }
        compose.waitUntil(WAIT_MS) { nodes("50").isNotEmpty() && nodes("20").isEmpty() }
    }

    @Test
    fun theMinimumFieldFollowsAnUndo() {
        saveMinimum(current = "50", typed = "80")
        compose.waitUntil(WAIT_MS) { minLength() == 80 }

        runBlocking { app.configChanges.undo(app.configChanges.undoWindows.first().single().id) }

        compose.waitUntil(WAIT_MS) { nodes("50").isNotEmpty() && nodes("80").isEmpty() }
    }

    private fun saveButton() = compose.onNodeWithText("Guardar mínimo").performScrollTo()

    @Test
    fun theMinimumCanOnlyBeSavedWhileItDiffersFromTheOneInForce() {
        compose.waitUntil(WAIT_MS) { nodes("50").isNotEmpty() }
        saveButton().assertIsNotEnabled()

        compose.onNodeWithContentDescription("Subir el mínimo").performScrollTo().performClick()
        saveButton().assertIsEnabled()
        compose.onNodeWithContentDescription("Bajar el mínimo").performScrollTo().performClick()
        saveButton().assertIsNotEnabled()
    }

    @Test
    fun theButtonsMoveTheMinimumByFive() {
        compose.waitUntil(WAIT_MS) { nodes("50").isNotEmpty() }

        compose.onNodeWithContentDescription("Subir el mínimo").performScrollTo().performClick()
        compose.onNodeWithText("55").assertExists()
        compose.onNodeWithContentDescription("Bajar el mínimo").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Bajar el mínimo").performScrollTo().performClick()

        compose.onNodeWithText("45").assertExists()
        assertEquals(50, minLength())
    }
}
