package tomatorivera.syt.launcher.data

import tomatorivera.syt.launcher.rules.Target

/** How a [Target] is stored: its type and its value. Targets of different types never collide, whatever their value. */
internal const val KIND_APP = "app"
internal const val KIND_DOMAIN = "domain"

internal val Target.kind: String
    get() = when (this) {
        is Target.App -> KIND_APP
        is Target.Domain -> KIND_DOMAIN
    }

internal fun targetOf(kind: String, value: String): Target =
    when (kind) {
        KIND_APP -> Target.App(value)
        KIND_DOMAIN -> Target.Domain(value)
        else -> error("A stored target has an unknown type: $kind")
    }
