package tomatorivera.syt.launcher

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.DoNotDisturbRule
import tomatorivera.syt.launcher.rules.Rule as DomainRule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.rules.UNDO_WINDOW
import tomatorivera.syt.launcher.ui.SEARCH_FIELD_TAG

private val repository get() = ApplicationProvider.getApplicationContext<SytApplication>().ruleRepository

private fun storedRules() = runBlocking { repository.rules.first() }

/** The wait passes and the alarm of the pending change does its work. */
private fun applyAfterTheWait() {
    val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    app.clock.set(app.clock.instant() + app.changeDelay)
    runBlocking { app.alarmScheduler.reschedule(RescheduleReason.AlarmFired) }
}

private fun nightRule() = BlockDuringRule(
    id = DomainRule.NEW_ID,
    name = "Night",
    isActive = true,
    targets = setOf(Target.App("com.instagram.android")),
    slots = listOf(ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(23, 30)), DayOfWeek.entries.toSet())),
)

private const val WAIT_MS = 10_000L

private val aSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class RuleEditorTest {
    @get:Rule
    val compose = createAndroidComposeRule<RuleEditorActivity>()

    @Test
    fun creatingARuleSavesItWithTheChosenAppsAndSlots() {
        compose.onNodeWithText("Nombre").performTextInput("Night")
        compose.onNodeWithText("Elegir apps y sitios").performScrollTo().performClick()
        val activity = compose.activity
        val pickerIntent = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(AppPickerActivity::class.java.name, pickerIntent.component?.className)
        shadowOf(activity).receiveResult(
            pickerIntent,
            Activity.RESULT_OK,
            Intent().putExtra(AppPickerActivity.EXTRA_PACKAGES, arrayOf("com.instagram.android")),
        )
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Instagram")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Instagram").assertIsDisplayed()

        compose.onNodeWithText("Guardar").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { storedRules().isNotEmpty() }

        val rule = storedRules().single() as BlockDuringRule
        assertEquals("Night", rule.name)
        assertEquals(true, rule.isActive)
        assertEquals(setOf<Target>(Target.App("com.instagram.android")), rule.targets)
        assertEquals(listOf(TimeSlot(LocalTime.of(22, 0), LocalTime.of(23, 59))), rule.slots.map { it.slot })
        assertEquals(DayOfWeek.entries.toSet(), rule.slots.single().days)
    }

    @Test
    fun aRuleKeepsTheSitesPickedNextToTheApps() {
        compose.onNodeWithText("Nombre").performTextInput("Mixed")
        compose.onNodeWithText("Elegir apps y sitios").performScrollTo().performClick()
        val pickerIntent = shadowOf(compose.activity).nextStartedActivityForResult.intent
        shadowOf(compose.activity).receiveResult(
            pickerIntent,
            Activity.RESULT_OK,
            Intent()
                .putExtra(AppPickerActivity.EXTRA_PACKAGES, arrayOf("com.instagram.android"))
                .putExtra(AppPickerActivity.EXTRA_DOMAINS, arrayOf("youtube.com")),
        )
        compose.waitForIdle()
        compose.onNodeWithText("Sitio: youtube.com").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Guardar").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { storedRules().isNotEmpty() }

        assertEquals(
            setOf<Target>(Target.App("com.instagram.android"), Target.Domain("youtube.com")),
            storedRules().single().targets,
        )
    }

    @Test
    fun theDoNotDisturbTypeHidesTheSlotsAndSavesARuleWithoutThem() {
        compose.onNodeWithText("Nombre").performTextInput("Focus")
        compose.onNodeWithText("Elegir apps y sitios").performScrollTo().performClick()
        val activity = compose.activity
        val pickerIntent = shadowOf(activity).nextStartedActivityForResult.intent
        shadowOf(activity).receiveResult(
            pickerIntent,
            Activity.RESULT_OK,
            Intent().putExtra(AppPickerActivity.EXTRA_PACKAGES, arrayOf("com.instagram.android")),
        )
        compose.waitForIdle()
        compose.onNodeWithText("Otro horario").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("No molestar").performScrollTo().performClick()
        compose.onNodeWithText("Otro horario").assertDoesNotExist()
        compose.onNodeWithText("Horario").assertDoesNotExist()
        compose.onNodeWithText("Mientras No molestar está activo").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Guardar").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { storedRules().isNotEmpty() }

        assertEquals(DoNotDisturbRule(1, "Focus", true, setOf(Target.App("com.instagram.android"))), storedRules().single())
    }

    @Test
    fun theTypeAndTheDaysOfASlotAreSavedAndSummarised() {
        compose.onNodeWithText("Nombre").performTextInput("Nights")
        compose.onNodeWithText("Elegir apps y sitios").performScrollTo().performClick()
        val activity = compose.activity
        val pickerIntent = shadowOf(activity).nextStartedActivityForResult.intent
        shadowOf(activity).receiveResult(
            pickerIntent,
            Activity.RESULT_OK,
            Intent().putExtra(AppPickerActivity.EXTRA_PACKAGES, arrayOf("com.instagram.android")),
        )
        compose.waitForIdle()
        compose.onNodeWithText("22:00–23:59, todos los días").performScrollTo().assertIsDisplayed()

        compose.onNodeWithContentDescription("Permitir solo en").performScrollTo().performClick()
        for (day in listOf("sábado", "domingo")) compose.onNodeWithContentDescription(day).performScrollTo().performClick()
        compose.onNodeWithText("22:00–23:59, lun a vie").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Guardar").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { storedRules().isNotEmpty() }

        val rule = storedRules().single() as AllowOnlyRule
        assertEquals(
            setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
            rule.slots.single().days,
        )
    }

    @Test
    fun aSlotWithoutDaysIsRejectedWithAMessage() {
        compose.onNodeWithText("Nombre").performTextInput("Nights")
        for (day in DayOfWeek.entries) {
            val names = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
            compose.onNodeWithContentDescription(names[day.ordinal]).performScrollTo().performClick()
        }
        compose.onNodeWithText("Guardar").performScrollTo().performClick()

        compose.onNodeWithText("En la franja 1, elegí al menos un día.").performScrollTo().assertIsDisplayed()
        assertEquals(emptyList<DomainRule>(), storedRules())
    }

    @Test
    fun savingAnIncompleteRuleShowsWhatIsMissingAndStoresNothing() {
        compose.onNodeWithContentDescription("Quitar").performScrollTo().performClick()
        compose.onNodeWithText("Guardar").performScrollTo().performClick()

        compose.onNodeWithText("Falta el nombre.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Falta elegir al menos una app o un sitio.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Falta agregar al menos una franja.").performScrollTo().assertIsDisplayed()
        assertEquals(emptyList<DomainRule>(), storedRules())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class EditRuleTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun editingARuleChangesWhatIsStored() {
        val id = runBlocking { repository.save(nightRule()) }
        val context = ApplicationProvider.getApplicationContext<SytApplication>()
        ActivityScenario.launch<RuleEditorActivity>(
            Intent(context, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id),
        )
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Night")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Instagram")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Instagram").assertIsDisplayed()

        compose.onNode(hasText("Night")).performTextReplacement("Evening")
        compose.onNodeWithText("Guardar").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { (storedRules().singleOrNull() as? BlockDuringRule)?.name == "Evening" }

        val rule = storedRules().single() as BlockDuringRule
        assertEquals(id, rule.id)
        assertEquals(setOf<Target>(Target.App("com.instagram.android")), rule.targets)
        assertEquals(1, rule.slots.size)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class AppPickerTest {
    @get:Rule
    val compose = createAndroidComposeRule<AppPickerActivity>()

    @Test
    fun listsInstalledAppsAlphabeticallyWithoutSyt() {
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Instagram")).fetchSemanticsNodes().isNotEmpty() }
        val shown = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().mapNotNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
        }
        val controls = setOf("Listo", "Buscar app o escribir un sitio")
        assertEquals(listOf("chrome", "Instagram", "X"), shown.filter { it !in controls })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class AppPickerSitesTest {
    @get:Rule
    val compose = createAndroidComposeRule<AppPickerActivity>()

    private fun search(text: String) {
        // The chosen sites are listed with the apps, once those are read.
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Instagram")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextReplacement(text)
    }

    private fun addSite(text: String) {
        search(text)
        compose.onNodeWithText("Agregar sitio youtube.com").performClick()
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun result(): Set<Target>? {
        compose.onNodeWithText("Listo").performClick()
        return AppPickerActivity.targetsIn(shadowOf(compose.activity).resultIntent)
    }

    @Test
    fun aTypedSiteIsNormalizedListedAndReturned() {
        addSite("https://www.YouTube.com/feed")

        compose.onNodeWithText("Sitio: youtube.com").assertIsDisplayed()
        // The search is over once the site is added.
        compose.onNodeWithText("Instagram").assertIsDisplayed()
        assertEquals(setOf<Target>(Target.Domain("youtube.com")), result())
    }

    @Test
    fun aTextThatIsNotADomainOffersNoSite() {
        search("youtube")

        assertFalse(shows("Agregar sitio youtube"))
        compose.onNodeWithText("No hay resultados.").assertIsDisplayed()
        assertEquals(emptySet<Target>(), result())
    }

    @Test
    fun theSearchNarrowsTheAppsAndKeepsWhatIsMarked() {
        search("")
        compose.onNodeWithText("Instagram").performClick()

        search("CHRÓ")
        compose.onNodeWithText("chrome").assertIsDisplayed()
        assertFalse(shows("Instagram"))

        compose.onNodeWithContentDescription("Borrar la búsqueda").performClick()
        compose.onNodeWithText("Instagram").assertIsDisplayed()
        assertEquals(setOf<Target>(Target.App("com.instagram.android")), result())
    }

    @Test
    fun aChosenSiteCanBeRemovedFromTheList() {
        addSite("youtube.com")
        compose.onNodeWithText("Sitio: youtube.com").performClick()

        compose.onNodeWithText("Sitio: youtube.com").assertDoesNotExist()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class AppPickerEssentialsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun doesNotListTheDefaultPhoneApp() {
        val app = ApplicationProvider.getApplicationContext<SytApplication>()
        shadowOf(app.getSystemService(TelecomManager::class.java)).setDefaultDialer("com.twitter.android")
        ActivityScenario.launch(AppPickerActivity::class.java).use {
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Instagram")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("X").assertDoesNotExist()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class RulesScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<RulesActivity>()

    @Test
    fun showsAStoredRuleWithItsTypeAndSwitchTurnsItOnAtOnceAndOffAfterTheWait() {
        runBlocking { repository.save(nightRule().copy(isActive = false)) }
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Night")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Bloquear en", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onAllNodes(aSwitch)[0].assertIsOff().performClick()

        compose.waitUntil(WAIT_MS) { storedRules().single().isActive }
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(aSwitch and isOn()).fetchSemanticsNodes().size == 1 }

        // Past the margin of having turned it on.
        val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
        app.clock.set(app.clock.instant() + UNDO_WINDOW)
        val waits = hasText("Se desactiva en 24 h")
        compose.onAllNodes(aSwitch)[0].performClick()

        compose.waitUntil(WAIT_MS) { compose.onAllNodes(waits).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(aSwitch)[0].assertIsOn().assertIsEnabled()
        assertEquals(true, storedRules().single().isActive)
        // Flipping it again keeps it on, which cancels the wait.
        compose.onAllNodes(aSwitch)[0].performClick()
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(waits).fetchSemanticsNodes().isEmpty() }

        compose.onAllNodes(aSwitch)[0].performClick()
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(waits).fetchSemanticsNodes().isNotEmpty() }
        applyAfterTheWait()
        compose.waitUntil(WAIT_MS) { !storedRules().single().isActive }
        // The rule's switch is off once the list shows the change.
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(aSwitch and isOff()).fetchSemanticsNodes().size == 1 }
    }

    @Test
    fun explainsThatSitesOnlyWorkInChrome() {
        compose.onNodeWithText("Los sitios solo se controlan en Chrome. Bloqueá los otros navegadores como apps.")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun showsTheAllowOnlyTypeAndTheSummaryOfEachSlot() {
        runBlocking {
            repository.save(
                AllowOnlyRule(
                    DomainRule.NEW_ID, "Lunch", true, setOf(Target.App("com.instagram.android")),
                    listOf(ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(9, 0)), DayOfWeek.entries.take(5).toSet())),
                ),
            )
        }
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Lunch")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Permitir solo en", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Solo de 23:00 a 09:00, lun a vie").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anAllowOnlyRuleIsToldApartByItsSummaryIn12HourFormat() {
        val app = ApplicationProvider.getApplicationContext<SytApplication>()
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "12")
        compose.activityRule.scenario.recreate()
        runBlocking {
            repository.save(
                AllowOnlyRule(
                    DomainRule.NEW_ID, "Social", true, setOf(Target.App("com.instagram.android")),
                    listOf(ScheduledSlot(TimeSlot(LocalTime.of(19, 0), LocalTime.of(20, 0)), DayOfWeek.entries.toSet())),
                ),
            )
        }

        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Solo de 7:00 a 8:00 PM")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun newRuleOpensTheEditor() {
        compose.onNodeWithContentDescription("Nueva regla").performScrollTo().performClick()
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(RuleEditorActivity::class.java.name, started.component?.className)
        assertEquals(DomainRule.NEW_ID, started.getLongExtra(RuleEditorActivity.EXTRA_RULE_ID, -1))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class DeleteRuleTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<SytApplication>()

    @Test
    fun deletingARuleAsksForConfirmationFirst() {
        val id = runBlocking { repository.save(nightRule()) }
        val editor = Intent(context, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id)
        ActivityScenario.launch<RuleEditorActivity>(editor).use {
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Night")).fetchSemanticsNodes().isNotEmpty() }

            compose.onNodeWithContentDescription("Borrar").performClick()
            compose.onNodeWithText("¿Borrar la regla?").assertIsDisplayed()
            assertEquals(1, storedRules().size)

            compose.onNodeWithText("Cancelar").performClick()
            assertEquals(1, storedRules().size)

            compose.onNodeWithContentDescription("Borrar").performClick()
            compose.onNodeWithText("Borrar").performClick()
            compose.waitUntil(WAIT_MS) { runBlocking { context.configChanges.pending.first() }.isNotEmpty() }
        }
        ActivityScenario.launch(RulesActivity::class.java).use {
            compose.waitUntil(WAIT_MS) {
                compose.onAllNodes(hasText("Se borra en 24 h")).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(1, storedRules().size)
            applyAfterTheWait()
            compose.waitUntil(WAIT_MS) { storedRules().isEmpty() }
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Todavía no hay reglas.")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Todavía no hay reglas.").assertIsDisplayed()
        }
    }
}
