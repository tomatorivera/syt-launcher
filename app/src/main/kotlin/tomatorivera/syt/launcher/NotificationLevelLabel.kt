package tomatorivera.syt.launcher

import tomatorivera.syt.launcher.rules.NotificationLevel

/** The name of the level, as a string resource. */
val NotificationLevel.label: Int
    get() = when (this) {
        NotificationLevel.Normal -> R.string.notification_level_normal
        NotificationLevel.Filtered -> R.string.notification_level_filtered
        NotificationLevel.Ignored -> R.string.notification_level_ignored
    }
