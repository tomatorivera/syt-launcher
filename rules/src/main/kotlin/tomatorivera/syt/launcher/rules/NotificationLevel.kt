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

/**
 * Where the notifications of each app go: the level [chosen] for it or, with none, the [default] one. That is Normal
 * until the initial choice is confirmed and Filtered from then on. The default only reaches the apps the user can
 * choose a level for, those with a launcher icon ([appsWithIcon]): the system's parts without one stay Normal. What a
 * missing level means is decided only here.
 */
data class NotificationLevels(
    /** The levels kept. Once the initial choice is made, one that is set is kept even if it is the default. */
    val chosen: Map<Target.App, NotificationLevel> = emptyMap(),
    val isInitialChoiceMade: Boolean = false,
    val appsWithIcon: Set<Target.App> = emptySet(),
) {
    val default: NotificationLevel
        get() = if (isInitialChoiceMade) NotificationLevel.Filtered else NotificationLevel.Normal

    /**
     * The level of [app] as an app that is listed. One without an icon now may have it later, so a change is compared
     * with this too: showing it more must wait whether or not it has an icon.
     */
    fun of(app: Target.App): NotificationLevel = chosen[app] ?: default

    /** The level of [app] as it is installed now. */
    fun ofInstalled(app: Target.App): NotificationLevel =
        chosen[app] ?: if (app in appsWithIcon) default else NotificationLevel.Normal

    /** The level a notification of [app] is treated with: [syt] is never hidden. */
    fun inEffect(app: Target.App, syt: Target.App): NotificationLevel =
        if (app == syt) NotificationLevel.Normal else ofInstalled(app)

    /** Whether the notifications of some app may not stay in the panel. */
    val canHideSome: Boolean
        get() = isInitialChoiceMade || chosen.values.any { it != NotificationLevel.Normal }

    fun with(app: Target.App, level: NotificationLevel): NotificationLevels =
        // Before the initial choice, Normal is the same as having none.
        copy(chosen = if (!isInitialChoiceMade && level == default) chosen - app else chosen + (app to level))

    /** [app] back to having no level of its own. */
    fun without(app: Target.App): NotificationLevels = copy(chosen = chosen - app)

    /**
     * The levels once the initial choice is confirmed with [notifying] as the apps that go on notifying. Those that
     * already had a level keep it. Null if it was already made: it is made only once.
     */
    fun withInitialChoice(notifying: Set<Target.App>): NotificationLevels? {
        if (isInitialChoiceMade) return null
        val marked = (notifying - chosen.keys).associateWith { NotificationLevel.Normal }
        return copy(chosen = chosen + marked, isInitialChoiceMade = true)
    }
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
