package tomatorivera.syt.launcher.rules

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tomatorivera.syt.launcher.rules.NotificationLevel.Filtered
import tomatorivera.syt.launcher.rules.NotificationLevel.Ignored
import tomatorivera.syt.launcher.rules.NotificationLevel.Normal

private val instagram = Target.App("com.instagram.android")
private val twitter = Target.App("com.twitter.android")

private val now = Instant.parse("2026-12-15T10:00:00Z")

/** After the initial choice, with no level chosen for any app. */
private val filtering = Restrictions(emptyList(), notificationLevels = NotificationLevels(isInitialChoiceMade = true))

private fun at(level: NotificationLevel, app: Target.App = instagram) =
    checkNotNull(Restrictions(emptyList()).after(SetNotificationLevel(app, level)))

class NotificationLevelChangesTest {
    @Test
    fun aMoreVisibleLevelLoosensAndALessVisibleOneTightensForEveryPair() {
        val expected = mapOf(
            (Normal to Normal) to ChangeKind.Neutral,
            (Normal to Filtered) to ChangeKind.Tightening,
            (Normal to Ignored) to ChangeKind.Tightening,
            (Filtered to Normal) to ChangeKind.Loosening,
            (Filtered to Filtered) to ChangeKind.Neutral,
            (Filtered to Ignored) to ChangeKind.Tightening,
            (Ignored to Normal) to ChangeKind.Loosening,
            (Ignored to Filtered) to ChangeKind.Loosening,
            (Ignored to Ignored) to ChangeKind.Neutral,
        )

        expected.forEach { (levels, kind) ->
            val (before, after) = levels
            assertEquals(kind, classify(at(before), at(after)), "$levels")
            val decision = if (kind == ChangeKind.Loosening) ChangeDecision.Delay else ChangeDecision.Apply(kind)
            assertEquals(decision, decide(at(before), SetNotificationLevel(instagram, after), emptyList()), "$levels")
        }
    }

    @Test
    fun oneAppShowingMoreLoosensWhateverAnotherHides() {
        val before = at(Ignored)
        val after = at(Ignored, twitter)

        assertEquals(ChangeKind.Loosening, classify(before, after))
    }

    @Test
    fun normalIsNotKept() {
        assertEquals(emptyMap<Target.App, NotificationLevel>(), at(Ignored).after(SetNotificationLevel(instagram, Normal))?.notificationLevels?.chosen)
    }

    @Test
    fun undoingBringsBackThePreviousLevel() {
        assertEquals(
            SetNotificationLevel(instagram, Filtered),
            revertOf(SetNotificationLevel(instagram, Ignored), at(Filtered), null),
        )
    }

    @Test
    fun aPendingLevelIsCancelledByTheLevelInForceAndOnlyForItsApp() {
        val pending = listOf(PendingChange(1, SetNotificationLevel(instagram, Normal), now, now.plusSeconds(86_400)))

        assertEquals(ChangeDecision.CancelPending, decide(at(Ignored), SetNotificationLevel(instagram, Ignored), pending))
        assertEquals(ChangeDecision.Delay, decide(at(Ignored), SetNotificationLevel(instagram, Filtered), pending))
        assertEquals(
            ChangeDecision.Apply(ChangeKind.Tightening),
            decide(at(Ignored), SetNotificationLevel(twitter, Ignored), pending),
        )
    }

    @Test
    fun anAppWithoutALevelIsNormalUntilTheInitialChoiceAndFilteredAfterIt() {
        assertEquals(Normal, NotificationLevels().of(instagram))
        assertEquals(Filtered, filtering.notificationLevelOf(instagram))
    }

    @Test
    fun theDefaultOnlyReachesTheAppsWithAnIconAndNeverSyt() {
        val syt = Target.App("tomatorivera.syt.launcher")
        val withIcon = setOf(instagram, syt)
        val levels = NotificationLevels(chosen = mapOf(twitter to Ignored), isInitialChoiceMade = true, appsWithIcon = withIcon)

        assertEquals(Filtered, levels.inEffect(instagram, syt))
        assertEquals(Normal, levels.inEffect(Target.App("com.android.systemui"), syt))
        assertEquals(Normal, levels.inEffect(syt, syt))
        // A chosen level needs no list of apps.
        assertEquals(Ignored, levels.copy(appsWithIcon = emptySet()).inEffect(twitter, syt))
        assertEquals(Normal, NotificationLevels(appsWithIcon = withIcon).inEffect(instagram, syt))
    }

    @Test
    fun afterTheInitialChoiceALevelThatIsSetIsKeptEvenIfItIsTheDefault() {
        val filtered = checkNotNull(filtering.after(SetNotificationLevel(instagram, Filtered)))

        assertEquals(mapOf(instagram to Filtered), filtered.notificationLevels.chosen)
    }

    @Test
    fun hidingSomethingWithoutAnIconTightensAndShowingItMoreWaits() {
        // It has no icon, so without a level it is Normal.
        assertEquals(
            ChangeDecision.Apply(ChangeKind.Tightening),
            decide(filtering, SetNotificationLevel(instagram, Filtered), emptyList()),
        )
        // Normal as it is now, but not if it gets an icon.
        assertEquals(ChangeDecision.Delay, decide(filtering, SetNotificationLevel(instagram, Normal), emptyList()))
    }

    @Test
    fun undoingPutsBackTheDefaultAsALevelOnlyForAnAppThatHadItByItsIcon() {
        val listed = filtering.copy(notificationLevels = filtering.notificationLevels.copy(appsWithIcon = setOf(instagram)))
        val ignore = SetNotificationLevel(instagram, Ignored)

        assertEquals(SetNotificationLevel(instagram, Filtered), revertOf(ignore, listed, null))
        assertEquals(ClearNotificationLevel(instagram), revertOf(ignore, filtering, null))
    }

    @Test
    fun showingAnAppWithoutALevelLoosensAfterTheInitialChoice() {
        val normal = SetNotificationLevel(instagram, Normal)

        assertEquals(ChangeKind.Loosening, classify(filtering, checkNotNull(filtering.after(normal))))
        assertEquals(ChangeDecision.Delay, decide(filtering, normal, emptyList()))
    }

    @Test
    fun undoingAFirstLevelGoesBackToWhateverTheDefaultIsThen() {
        val before = Restrictions(emptyList())
        val revert = revertOf(SetNotificationLevel(instagram, Ignored), before, null)

        assertEquals(ClearNotificationLevel(instagram), revert)
        val chosenSince = filtering.copy(
            notificationLevels = filtering.notificationLevels.with(instagram, Ignored),
        )
        assertEquals(Filtered, chosenSince.after(revert)?.notificationLevelOf(instagram))
    }

    @Test
    fun theInitialChoiceKeepsTheLevelsAlreadyChosenAndIsMadeOnce() {
        val before = NotificationLevels(chosen = mapOf(instagram to Ignored))
        val whatsapp = Target.App("com.whatsapp")

        val after = checkNotNull(before.withInitialChoice(setOf(instagram, whatsapp)))

        assertEquals(Ignored, after.of(instagram))
        assertEquals(Normal, after.of(whatsapp))
        assertEquals(Filtered, after.of(twitter))
        assertNull(after.withInitialChoice(setOf(twitter)))
    }
}
