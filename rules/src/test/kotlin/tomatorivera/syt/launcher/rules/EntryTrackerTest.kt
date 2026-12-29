package tomatorivera.syt.launcher.rules

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EntryTrackerTest {
    private val start = Instant.parse("2026-12-15T10:00:00Z")
    private val instagram = Target.App("com.instagram.android")
    private val x = Target.App("com.twitter.android")
    private val chrome = Target.App("com.android.chrome")
    private val youtube = Target.Domain("youtube.com")
    private val tracker = EntryTracker()

    private fun at(minutes: Long, seconds: Long = 0) = start.plusSeconds(minutes * 60 + seconds)

    private fun enter(app: Target.App, at: Instant = start) {
        tracker.onForeground(app, at)
        tracker.onReasonAccepted(app, at)
    }

    @Test
    fun theFirstEntryNeedsAReason() {
        tracker.onForeground(instagram, start)

        assertTrue(tracker.needsReason(instagram, start))
    }

    @Test
    fun comingBackAfter459ContinuesTheEntry() {
        enter(instagram)
        tracker.onLeft(at(1))

        tracker.onForeground(instagram, at(5, 59))

        assertFalse(tracker.needsReason(instagram, at(5, 59)))
    }

    @Test
    fun comingBackAfter501IsANewEntry() {
        enter(instagram)
        tracker.onLeft(at(1))

        tracker.onForeground(instagram, at(6, 1))

        assertTrue(tracker.needsReason(instagram, at(6, 1)))
    }

    @Test
    fun exactly5MinutesOutContinuesTheEntry() {
        enter(instagram)
        tracker.onLeft(at(1))

        assertFalse(tracker.needsReason(instagram, at(6)))
    }

    @Test
    fun aShortReturnStartsTheCountAgain() {
        enter(instagram)
        tracker.onLeft(at(1))
        tracker.onForeground(instagram, at(4))
        tracker.onLeft(at(5))

        assertFalse(tracker.needsReason(instagram, at(9)))
    }

    @Test
    fun beingInsideForHoursNeverExpires() {
        enter(instagram)
        tracker.onForeground(instagram, at(300))

        assertFalse(tracker.needsReason(instagram, at(600)))
    }

    @Test
    fun anotherAppInTheForegroundCountsAsOut() {
        enter(instagram)
        tracker.onForeground(x, at(1))

        assertTrue(tracker.needsReason(instagram, at(7)))
    }

    @Test
    fun alternatingBetweenTwoMarkedTargetsKeepsBothEntries() {
        enter(instagram)
        enter(x, at(1))
        tracker.onForeground(instagram, at(3))

        assertFalse(tracker.needsReason(instagram, at(3)))
        assertFalse(tracker.needsReason(x, at(5)))
    }

    @Test
    fun chromeAndADomainAreSeparateEntries() {
        enter(chrome)
        tracker.onSite(setOf(youtube), at(1))

        assertTrue(tracker.needsReason(youtube, at(1)))
        tracker.onReasonAccepted(youtube, at(1))

        assertFalse(tracker.needsReason(chrome, at(20)))
        assertFalse(tracker.needsReason(youtube, at(20)))
    }

    @Test
    fun anotherSiteLeavesTheDomainButNotChrome() {
        enter(chrome)
        tracker.onSite(setOf(youtube), at(1))
        tracker.onReasonAccepted(youtube, at(1))

        tracker.onSite(emptySet(), at(2))

        assertTrue(tracker.needsReason(youtube, at(8)))
        assertFalse(tracker.needsReason(chrome, at(8)))
    }

    @Test
    fun theSameBrowserComingForwardAgainKeepsItsSite() {
        enter(chrome)
        tracker.onSite(setOf(youtube), at(1))
        tracker.onReasonAccepted(youtube, at(1))

        tracker.onForeground(chrome, at(2))

        assertFalse(tracker.needsReason(youtube, at(30)))
    }

    @Test
    fun leavingTheBrowserLeavesItsSiteToo() {
        enter(chrome)
        tracker.onSite(setOf(youtube), at(1))
        tracker.onReasonAccepted(youtube, at(1))
        tracker.onForeground(instagram, at(2))
        tracker.onForeground(chrome, at(3))

        assertTrue(tracker.needsReason(youtube, at(8)))
    }

    @Test
    fun aReasonAcceptedForATargetNoLongerOnScreenStartsTheCount() {
        tracker.onReasonAccepted(instagram, start)

        assertTrue(tracker.needsReason(instagram, at(6)))
    }
}
