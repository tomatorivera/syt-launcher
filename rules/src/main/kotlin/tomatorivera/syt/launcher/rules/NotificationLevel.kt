package tomatorivera.syt.launcher.rules

/** Where the notifications of an app go, declared from the most to the least visible. */
enum class NotificationLevel {
    /** They stay in Android's panel. */
    Normal,

    /** They only show in the screen of filtered notifications. */
    Filtered,

    /** They are discarded. */
    Ignored,
}

/** What to do with a notification that is in Android's panel. */
enum class NotificationAction {
    /** Leave it as it is. */
    Keep,

    /** Store it for the screen of filtered notifications and take it off the panel. */
    SaveAndRemove,

    /** Take it off the panel without storing it. */
    Remove,
}

/**
 * What to do with a notification of an app of [level]. One that can't be dismissed (ongoing, a call, playback) is
 * left alone. The summary of a group is not stored: the notifications it sums up are.
 */
fun notificationAction(level: NotificationLevel, isClearable: Boolean, isGroupSummary: Boolean): NotificationAction =
    when {
        !isClearable -> NotificationAction.Keep
        else -> when (level) {
            NotificationLevel.Normal -> NotificationAction.Keep
            NotificationLevel.Filtered -> if (isGroupSummary) NotificationAction.Remove else NotificationAction.SaveAndRemove
            NotificationLevel.Ignored -> NotificationAction.Remove
        }
    }
