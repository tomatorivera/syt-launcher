package tomatorivera.syt.launcher.diagnostics

/** Part of the app that produced a log entry. Later phases add their own when needed. */
enum class LogComponent {
    App,
    Settings,
    Diagnostics,
    Launcher,
    Rules,
    Accessibility,
    BlockScreen,
    ReasonScreen,
    Notifications,
    Alarms,
    Database,
}
