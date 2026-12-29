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
    private fun actions(isClearable: Boolean, isGroupSummary: Boolean) =
        listOf(Normal, Filtered, Ignored).map { notificationAction(it, isClearable, isGroupSummary) }

    @Test
    fun aNotificationIsKeptSavedOrRemovedByItsLevel() {
        assertEquals(listOf(Keep, SaveAndRemove, Remove), actions(isClearable = true, isGroupSummary = false))
    }

    @Test
    fun theSummaryOfAGroupIsNeverStored() {
        assertEquals(listOf(Keep, Remove, Remove), actions(isClearable = true, isGroupSummary = true))
    }

    @Test
    fun whatCanNotBeDismissedIsLeftAlone() {
        assertEquals(listOf(Keep, Keep, Keep), actions(isClearable = false, isGroupSummary = false))
        assertEquals(listOf(Keep, Keep, Keep), actions(isClearable = false, isGroupSummary = true))
    }
}
