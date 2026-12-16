package tomatorivera.syt.launcher.rules

/** Something a block can apply to: an installed app or a web domain. */
sealed interface Target {
    /** Stable identifier to store and compare the target by; only unique among targets of the same type. */
    val id: String

    /** Whether using [other] counts as using this target: itself, or for a domain also its subdomains. */
    fun covers(other: Target): Boolean = this == other

    /** An installed app, identified by its package name. */
    data class App(val packageName: String) : Target {
        override val id: String get() = packageName
    }

    /**
     * A web domain such as `youtube.com`, which also covers its subdomains (`m.youtube.com`). [name] is already
     * normalized: use [parseDomain] to make one from what the user typed. A host read from the browser is also
     * represented by one, only to be evaluated; it is never stored.
     */
    data class Domain(val name: String) : Target {
        override val id: String get() = name

        override fun covers(other: Target): Boolean =
            other is Domain && (other.name == name || other.name.endsWith(".$name"))
    }
}
