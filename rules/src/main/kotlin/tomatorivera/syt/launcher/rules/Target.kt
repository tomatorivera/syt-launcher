package tomatorivera.syt.launcher.rules

/** Something a block can apply to. Web domains join in the Chrome phase. */
sealed interface Target {
    /** An installed app, identified by its package name. */
    data class App(val packageName: String) : Target
}
