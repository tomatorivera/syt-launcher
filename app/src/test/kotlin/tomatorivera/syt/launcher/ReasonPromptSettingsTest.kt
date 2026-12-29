package tomatorivera.syt.launcher

import android.app.Activity
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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

private const val WAIT_MS = 10_000L

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ReasonPromptSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<SytApplication>()

    private fun markedTargets() = runBlocking { app.reasonRepository.prompts.first() }.map { it.target }

    private fun minLength() = runBlocking { app.reasonRepository.minLength.first() }

    private fun nodes(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes()

    @Test
    fun marksAnAppAndASiteAndRemovesOne() {
        compose.onNodeWithText("Elegir apps y sitios que piden razón").performScrollTo().assertIsEnabled().performClick()
        val pickerIntent = shadowOf(compose.activity).nextStartedActivityForResult.intent
        assertEquals(AppPickerActivity::class.java.name, pickerIntent.component?.className)

        shadowOf(compose.activity).receiveResult(
            pickerIntent,
            Activity.RESULT_OK,
            Intent()
                .putExtra(AppPickerActivity.EXTRA_PACKAGES, arrayOf("com.instagram.android"))
                .putExtra(AppPickerActivity.EXTRA_DOMAINS, arrayOf("youtube.com")),
        )

        compose.waitUntil(WAIT_MS) { nodes("Instagram").isNotEmpty() }
        compose.onNodeWithText("Sitio: youtube.com").performScrollTo().assertIsDisplayed()
        assertEquals(listOf(Target.App("com.instagram.android"), Target.Domain("youtube.com")), markedTargets())

        runBlocking { app.reasonRepository.unmark(Target.Domain("youtube.com")) }
        compose.waitUntil(WAIT_MS) { nodes("Sitio: youtube.com").isEmpty() }
        compose.onNodeWithText("Quitar").performScrollTo().performClick()

        compose.waitUntil(WAIT_MS) { nodes("Ninguna app ni sitio pide una razón.").isNotEmpty() }
        assertEquals(emptyList<Target>(), markedTargets())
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

        compose.waitUntil(WAIT_MS) { minLength() == 20 }
    }
}
