package tomatorivera.syt.launcher.rules

import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class DomainTest {
    private fun parsed(text: String): String? = (parseDomain(text) as? DomainParse.Valid)?.domain?.name

    private fun error(text: String): DomainError? = (parseDomain(text) as? DomainParse.Invalid)?.error

    @ParameterizedTest
    @ValueSource(
        strings = [
            "youtube.com",
            "www.youtube.com",
            "WWW.YouTube.COM",
            "https://youtube.com",
            "http://www.youtube.com/feed",
            "https://youtube.com:8080/watch?v=1#t",
            "youtube.com/",
            "youtube.com.",
            "  youtube.com  ",
            "https://user@youtube.com/x",
        ],
    )
    fun anyWayOfWritingADomainIsNormalized(text: String) {
        assertEquals("youtube.com", parsed(text))
    }

    @Test
    fun subdomainsAreKeptExceptWww() {
        assertEquals("m.youtube.com", parsed("https://m.youtube.com/"))
        assertEquals("music.youtube.com", parsed("music.youtube.com"))
    }

    @Test
    fun blankTextIsReported() {
        assertEquals(DomainError.Blank, error(""))
        assertEquals(DomainError.Blank, error("   "))
        assertEquals(DomainError.Blank, error("https://"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["youtube", "www.com", "you..tube.com", "-a.com", "a-.com", ".com"])
    fun textWithoutAFullDomainIsReported(text: String) {
        assertEquals(DomainError.NotAFullDomain, error(text))
    }

    @ParameterizedTest
    @ValueSource(strings = ["hola mundo", "you_tube.com", "yoütube.com", "[::1]", "a b.com"])
    fun invalidCharactersAreReported(text: String) {
        assertEquals(DomainError.InvalidCharacters, error(text))
    }

    @ParameterizedTest
    @CsvSource("youtube.com,youtube.com,true", "youtube.com,m.youtube.com,true", "youtube.com,a.b.youtube.com,true",
        "youtube.com,notyoutube.com,false", "youtube.com,youtube.com.evil.net,false", "m.youtube.com,youtube.com,false")
    fun aDomainCoversItselfAndItsSubdomainsOnly(target: String, visited: String, covers: Boolean) {
        assertEquals(covers, Target.Domain(target).covers(Target.Domain(visited)))
    }

    @Test
    fun aDomainAndAnAppAreDifferentTargets() {
        assertFalse(Target.Domain("youtube.com").covers(Target.App("youtube.com")))
        assertFalse(Target.App("com.google.android.youtube").covers(Target.Domain("youtube.com")))
        assertTrue(Target.App("a").covers(Target.App("a")))
        assertNotEquals(Target.App("youtube.com"), Target.Domain("youtube.com"))
    }

    @ParameterizedTest
    @CsvSource(
        "youtube.com,youtube.com",
        "m.youtube.com,m.youtube.com",
        "https://m.youtube.com/feed,m.youtube.com",
        "youtube.com/feed,youtube.com",
        "YouTube.com/Feed?x=1,youtube.com",
        "www.youtube.com:443,www.youtube.com",
    )
    fun theHostIsReadFromWhatChromeShows(text: String, host: String) {
        assertEquals(host, hostOfAddressBarText(text))
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "   ", "youtube", "cats youtube.com", "Search or type web address", "chrome://newtab", "hola mundo"])
    fun textThatIsNotAnAddressHasNoHost(text: String) {
        assertNull(hostOfAddressBarText(text))
    }

    private val noon = LocalDateTime.of(2026, 12, 15, 12, 0)

    private fun blockRule(vararg targets: Target) = BlockDuringRule(
        1, "r", true, targets.toSet(),
        listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(9, 0), LocalTime.of(17, 0)))),
    )

    @Test
    fun aDomainIsEvaluatedLikeAnApp() {
        val restrictions = Restrictions(listOf(blockRule(Target.Domain("youtube.com"))))
        val blocked = evaluate(restrictions, Target.Domain("m.youtube.com"), noon)
        assertEquals(LocalDateTime.of(2026, 12, 15, 17, 0), (blocked as? Access.Blocked)?.releasesAt)
        assertEquals(Access.Allowed, evaluate(restrictions, Target.Domain("notyoutube.com"), noon))
        assertEquals(Access.Allowed, evaluate(restrictions, Target.App("com.google.android.youtube"), noon))
        assertEquals(Access.Allowed, evaluate(restrictions, Target.Domain("m.youtube.com"), noon.withHour(20)))
    }

    @Test
    fun aManualBlockOfADomainCoversItsSubdomains() {
        val block = ManualBlock(1, setOf(Target.Domain("youtube.com")), noon.minusMinutes(5), noon.plusHours(1))
        val restrictions = Restrictions(emptyList(), listOf(block))
        assertTrue(evaluate(restrictions, Target.Domain("music.youtube.com"), noon) is Access.Blocked)
    }

    @Test
    fun allowOnlyAndBlockRulesOfDifferentDomainsBothApply() {
        val broad = blockRule(Target.Domain("youtube.com"))
        val narrow = BlockDuringRule(2, "n", true, setOf(Target.Domain("m.youtube.com")), broad.slots)
        val access = evaluate(Restrictions(listOf(broad, narrow)), Target.Domain("m.youtube.com"), noon)
        assertEquals(
            listOf(1L, 2L),
            (access as? Access.Blocked)?.causes?.filterIsInstance<BlockCause.OfRule>()?.map { it.ruleId },
        )
    }

    @Test
    fun theDomainCoveringAHostIsTheMostSpecificTarget() {
        val restrictions = Restrictions(
            listOf(blockRule(Target.Domain("youtube.com")), blockRule(Target.Domain("m.youtube.com"), Target.App("x"))),
        )
        assertEquals(Target.Domain("m.youtube.com"), restrictions.domainCovering("m.youtube.com"))
        assertEquals(Target.Domain("youtube.com"), restrictions.domainCovering("music.youtube.com"))
        assertNull(restrictions.domainCovering("example.com"))
        assertEquals(setOf(Target.Domain("youtube.com"), Target.Domain("m.youtube.com")), restrictions.domains)
    }

    @Test
    fun aRuleCanMixAppsAndDomains() {
        val rule = blockRule(Target.App("com.google.android.youtube"), Target.Domain("youtube.com"))
        assertEquals(emptyList<RuleError>(), validate(rule))
        assertEquals(listOf(rule), Restrictions(listOf(rule)).rulesTargeting(Target.Domain("m.youtube.com")))
    }
}
