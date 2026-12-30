package tomatorivera.syt.launcher

import tomatorivera.syt.launcher.rules.RuleType

/** The icon that names each type of rule. */
val RuleType.icon: Int
    get() = when (this) {
        RuleType.BlockDuring -> R.drawable.ic_ban
        RuleType.AllowOnly -> R.drawable.ic_clock
        RuleType.DoNotDisturb -> R.drawable.ic_moon
    }
