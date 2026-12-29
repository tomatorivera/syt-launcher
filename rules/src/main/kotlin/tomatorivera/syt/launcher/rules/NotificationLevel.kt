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
 * What to do with a notification of an app of [level] that is not the summary of a group. One that can't be dismissed
 * (ongoing, a call, playback) is left alone.
 */
fun notificationAction(level: NotificationLevel, isClearable: Boolean): NotificationAction =
    when {
        !isClearable -> NotificationAction.Keep
        else -> when (level) {
            NotificationLevel.Normal -> NotificationAction.Keep
            NotificationLevel.Filtered -> NotificationAction.SaveAndRemove
            NotificationLevel.Ignored -> NotificationAction.Remove
        }
    }

/**
 * What to do with the summary of a group. Android takes the whole group off the panel with it, so it stays while
 * [isSomeOfItsGroupInPanel]. A summary whose group never had anything else is the only thing the app sent, so it goes
 * as any other notification; otherwise it isn't stored, as what it sums up already is.
 */
fun groupSummaryAction(
    level: NotificationLevel,
    isClearable: Boolean,
    isSomeOfItsGroupInPanel: Boolean,
    hasItsGroupHadOthers: Boolean,
): NotificationAction {
    val action = notificationAction(level, isClearable)
    return when {
        isSomeOfItsGroupInPanel -> NotificationAction.Keep
        hasItsGroupHadOthers && action == NotificationAction.SaveAndRemove -> NotificationAction.Remove
        else -> action
    }
}
