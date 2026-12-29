package tomatorivera.syt.launcher

import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.Reason
import tomatorivera.syt.launcher.rules.Target

private const val WAIT_MS = 10_000L
private const val REASON = "quiero ver si me respondieron"

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ReasonScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<SytApplication>()
    private val instagram = Target.App("com.instagram.android")

    @Before
    fun shortMinimum() {
        runBlocking { app.reasonRepository.setMinLength(10) }
    }

    private fun open(target: Target = instagram) =
        ActivityScenario.launch<ReasonScreenActivity>(ReasonScreenActivity.intent(app, target))

    private fun saved() = runBlocking { app.reasonRepository.reasonsOn(LocalDate.of(2026, 12, 15)) }

    private fun nodes(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes()

    private fun isFinishing(scenario: ActivityScenario<ReasonScreenActivity>): Boolean {
        var finishing = false
        scenario.onActivity { finishing = it.isFinishing }
        return finishing
    }

    private fun write(text: String) {
        compose.waitUntil(WAIT_MS) { nodes("0/10").isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextInput(text)
    }

    @Test
    @Config(qualifiers = "notnight")
    fun theStatusBarIconsStayLightOverTheBlackScreenWithAndroidInLightMode() {
        open().use { it.onActivity(::assertLightIconsInTheBars) }
    }

    /** A content description on a field replaces what is written in it for a screen reader. */
    @Test
    fun theFieldIsNamedByItsLabelAndStillSaysWhatIsWritten() {
        open().use {
            write(REASON)

            compose.onNode(hasSetTextAction())
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
                .assertTextContains(REASON)
                .assertTextContains("Tu razón")
        }
    }

    @Test
    fun namesTheTargetCountsTheCharactersAndOnlyLetsInWithTheMinimum() {
        open().use {
            compose.onNodeWithText("¿Para qué entrás a com.instagram.android?").assertIsDisplayed()
            compose.waitUntil(WAIT_MS) { nodes("0/10").isNotEmpty() }
            compose.onNode(hasSetTextAction()).assertIsFocused()

            write("  hola   ")

            compose.onNodeWithText("4/10").assertIsDisplayed()
            compose.onNodeWithText("Entrar").performScrollTo().assertIsNotEnabled()

            compose.onNode(hasSetTextAction()).performTextInput(" de nuevo")

            compose.onNodeWithText("Entrar").performScrollTo().assertIsEnabled()
            compose.onNodeWithText("Abrir pestaña nueva").assertDoesNotExist()
        }
    }

    @Test
    fun enteringSavesTheReasonWithItsTargetAndTimeAndCloses() {
        open().use { scenario ->
            write("  $REASON  ")

            compose.onNodeWithText("Entrar").performScrollTo().performClick()

            compose.waitUntil(WAIT_MS) { isFinishing(scenario) }
            assertEquals(listOf(Reason(instagram, REASON, LocalDateTime.of(2026, 12, 15, 10, 0))), saved())
            val log = DiagnosticLog.current.readAll()
            assertTrue(log.contains("Reason accepted for com.instagram.android (${REASON.length} characters)"))
            assertFalse(log.contains(REASON))
        }
    }

    @Test
    fun theReportNeverHasTheTextOfAReason() {
        open().use { scenario ->
            write(REASON)
            compose.onNodeWithText("Entrar").performScrollTo().performClick()
            compose.waitUntil(WAIT_MS) { isFinishing(scenario) }
        }

        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            compose.onNodeWithTag(DIAGNOSTICS_LIST_TAG).performScrollToNode(hasText("Generar reporte"))
            compose.onNodeWithText("Generar reporte").performScrollTo().performClick()
            compose.waitUntil(WAIT_MS) { nodes("Copiar").isNotEmpty() }
            compose.onNodeWithTag(DIAGNOSTICS_LIST_TAG).performScrollToNode(hasText("Copiar"))
            compose.onNodeWithText("Copiar").performClick()
        }

        val report = requireNotNull(app.getSystemService(ClipboardManager::class.java).primaryClip).getItemAt(0).text.toString()
        assertTrue(report.contains("Objetivos con pedido de razón: 0"))
        assertTrue(report.contains("Reason accepted for com.instagram.android"))
        assertFalse(report.contains(REASON))
    }

    @Test
    fun goingHomeSavesNothing() {
        open().use {
            write(REASON)

            compose.onNodeWithContentDescription("Volver al inicio").performScrollTo().performClick()

            assertEquals(Intent.CATEGORY_HOME, shadowOf(app).nextStartedActivity.categories.single())
            assertEquals(emptyList<Reason>(), saved())
        }
    }

    @Test
    fun backGoesHomeAndSavesNothing() {
        open().use { scenario ->
            write(REASON)

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

            assertEquals(Intent.CATEGORY_HOME, shadowOf(app).nextStartedActivity.categories.single())
            assertEquals(emptyList<Reason>(), saved())
        }
    }

    private fun assertRejected(text: String, message: String) {
        open().use {
            write(text)

            compose.onNodeWithText(message).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Entrar").performScrollTo().assertIsNotEnabled()
        }
    }

    @Test
    fun saysThatItIsTooShort() = assertRejected("ver si", "El mínimo de caracteres es 10.")

    @Test
    fun saysThatItHasNoSpaces() = assertRejected("abcdefghijk", "Escribí una frase, con espacios.")

    @Test
    fun saysThatACharacterIsRepeated() =
        assertRejected("ver los meeeeensajes", "No repitas un mismo carácter muchas veces seguidas.")

    @Test
    fun saysThatACharacterTakesTooMuch() = assertRejected("ab ac ad ae af", "Un mismo carácter ocupa demasiado del texto.")

    @Test
    fun saysThatItWasUsedToday() {
        runBlocking { app.reasonRepository.save(Reason(Target.App("com.twitter.android"), REASON, LocalDateTime.of(2026, 12, 15, 9, 0))) }

        assertRejected(REASON.uppercase(), "Ya usaste esa razón hoy.")
        assertFalse(DiagnosticLog.current.readAll().contains(REASON))
    }

    @Test
    fun yesterdaysReasonIsAccepted() {
        runBlocking { app.reasonRepository.save(Reason(instagram, REASON, LocalDateTime.of(2026, 12, 14, 9, 0))) }

        open().use {
            write(REASON)

            compose.onNodeWithText("Entrar").performScrollTo().assertIsEnabled()
        }
    }

    @Test
    fun aSiteAlsoOffersANewTab() {
        open(Target.Domain("youtube.com")).use {
            compose.onNodeWithText("¿Para qué entrás a youtube.com?").assertIsDisplayed()

            compose.onNodeWithText("Abrir pestaña nueva").performScrollTo().performClick()

            assertEquals(ChromeAddressBar.CHROME_PACKAGE, shadowOf(app).nextStartedActivity.`package`)
        }
    }

    @Test
    fun itClosesWhenItStopsBeingVisible() {
        open().use { scenario ->
            scenario.moveToState(Lifecycle.State.CREATED)

            assertTrue(isFinishing(scenario))
        }
    }

    @Test
    @Config(qualifiers = "w640dp-h320dp-land")
    fun everythingCanBeReachedOnAShortScreenWithALargeFont() {
        RuntimeEnvironment.setFontScale(2f)

        open(Target.Domain("youtube.com")).use {
            write("ver si me respondieron")

            listOf("Abrir pestaña nueva", "Entrar").forEach {
                compose.onNodeWithText(it).performScrollTo().assertIsDisplayed()
            }
            compose.onNodeWithContentDescription("Volver al inicio").performScrollTo().assertIsDisplayed()
        }
    }
}
