package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReasonPromptTest {
    private val now = LocalDateTime.of(2026, 12, 15, 10, 0)
    private val instagram = Target.App("com.instagram.android")
    private val youtube = Target.Domain("youtube.com")

    private fun marked(vararg targets: Target, rules: List<Rule> = emptyList()) =
        Restrictions(rules, reasonPrompts = targets.map(::ReasonPrompt))

    @Test
    fun aMarkedTargetThatIsAllowedNeedsAReason() {
        assertEquals(Access.HasReasonPrompt(instagram), evaluate(marked(instagram), instagram, now))
    }

    @Test
    fun aTargetWithoutAMarkDoesNotNeedOne() {
        assertEquals(Access.Allowed, evaluate(marked(instagram), Target.App("com.twitter.android"), now))
    }

    @Test
    fun aBlockWinsOverTheReason() {
        val slot = ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(11, 0)), DayOfWeek.entries.toSet())
        val rule = BlockDuringRule(1, "Work", true, setOf(instagram), listOf(slot))

        assertTrue(evaluate(marked(instagram, rules = listOf(rule)), instagram, now) is Access.Blocked)
    }

    @Test
    fun anEssentialTargetNeverNeedsOne() {
        assertEquals(Access.Allowed, evaluate(marked(instagram), instagram, now, essentials = setOf(instagram)))
    }

    @Test
    fun aMarkedDomainCoversItsSubdomainsAndNamesTheMarkedOne() {
        assertEquals(Access.HasReasonPrompt(youtube), evaluate(marked(youtube), Target.Domain("m.youtube.com"), now))
    }

    @Test
    fun theMostSpecificMarkedDomainIsAskedAbout() {
        val music = Target.Domain("music.youtube.com")

        assertEquals(Access.HasReasonPrompt(music), evaluate(marked(youtube, music), music, now))
    }

    @Test
    fun anAppAndItsSiteAreMarkedSeparately() {
        assertEquals(Access.Allowed, evaluate(marked(Target.Domain("instagram.com")), instagram, now))
    }

    @Test
    fun markedDomainsAreAmongTheDomainsThatMatter() {
        assertEquals(youtube, marked(youtube).domainCovering("m.youtube.com"))
    }
}
