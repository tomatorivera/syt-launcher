package tomatorivera.syt.launcher.rules

/** Something a block can apply to. Web domains join in the Chrome phase. */
sealed interface Target {
    /** Stable identifier to store and compare the target by. */
    val id: String

    /** An installed app, identified by its package name. */
    data class App(val packageName: String) : Target {
        override val id: String get() = packageName
    }
}
