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
