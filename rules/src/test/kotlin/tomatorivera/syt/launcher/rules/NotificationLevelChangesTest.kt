package tomatorivera.syt.launcher.rules

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tomatorivera.syt.launcher.rules.NotificationLevel.Filtered
import tomatorivera.syt.launcher.rules.NotificationLevel.Ignored
import tomatorivera.syt.launcher.rules.NotificationLevel.Normal

private val instagram = Target.App("com.instagram.android")
private val twitter = Target.App("com.twitter.android")

private val now = Instant.parse("2026-12-15T10:00:00Z")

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
        assertEquals(emptyMap<Target.App, NotificationLevel>(), at(Ignored).after(SetNotificationLevel(instagram, Normal))?.notificationLevels)
    }

    @Test
    fun undoingBringsBackThePreviousLevel() {
        assertEquals(
            SetNotificationLevel(instagram, Filtered),
            revertOf(SetNotificationLevel(instagram, Ignored), at(Filtered), null),
        )
    }

    @Test
    fun anAppWithAPendingLevelIsLockedButNotTheOthers() {
        val pending = listOf(PendingChange(1, SetNotificationLevel(instagram, Normal), now, now.plusSeconds(86_400)))

        assertEquals(ChangeDecision.Locked, decide(at(Ignored), SetNotificationLevel(instagram, Filtered), pending))
        assertEquals(
            ChangeDecision.Apply(ChangeKind.Tightening),
            decide(at(Ignored), SetNotificationLevel(twitter, Ignored), pending),
        )
    }
}
