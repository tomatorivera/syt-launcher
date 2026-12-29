package tomatorivera.syt.launcher.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tomatorivera.syt.launcher.rules.NotificationAction.Keep
import tomatorivera.syt.launcher.rules.NotificationAction.Remove
import tomatorivera.syt.launcher.rules.NotificationAction.SaveAndRemove
import tomatorivera.syt.launcher.rules.NotificationLevel.Filtered
import tomatorivera.syt.launcher.rules.NotificationLevel.Ignored
import tomatorivera.syt.launcher.rules.NotificationLevel.Normal

class NotificationActionTest {
    private fun actions(isClearable: Boolean) =
        listOf(Normal, Filtered, Ignored).map { notificationAction(it, isClearable) }

    private fun summaryActions(isClearable: Boolean = true, inPanel: Boolean = false, hadOthers: Boolean) =
        listOf(Normal, Filtered, Ignored).map { groupSummaryAction(it, isClearable, inPanel, hadOthers) }

    @Test
    fun aNotificationIsKeptSavedOrRemovedByItsLevel() {
        assertEquals(listOf(Keep, SaveAndRemove, Remove), actions(isClearable = true))
    }

    @Test
    fun theSummaryOfAGroupThatHadOthersIsNeverStored() {
        assertEquals(listOf(Keep, Remove, Remove), summaryActions(hadOthers = true))
    }

    @Test
    fun aSummaryThatIsAllTheAppSentGoesAsAnyOtherNotification() {
        assertEquals(listOf(Keep, SaveAndRemove, Remove), summaryActions(hadOthers = false))
    }

    @Test
    fun aSummaryStaysWhileSomeOfItsGroupIsInThePanel() {
        assertEquals(listOf(Keep, Keep, Keep), summaryActions(inPanel = true, hadOthers = true))
    }

    @Test
    fun whatCanNotBeDismissedIsLeftAlone() {
        assertEquals(listOf(Keep, Keep, Keep), actions(isClearable = false))
        assertEquals(listOf(Keep, Keep, Keep), summaryActions(isClearable = false, hadOthers = false))
    }
}
