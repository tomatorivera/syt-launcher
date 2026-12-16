package tomatorivera.syt.launcher

import androidx.annotation.StringRes
import tomatorivera.syt.launcher.rules.RuleType

/** The text the UI shows for each kind of rule. */
val RuleType.label: Int
    @StringRes get() = when (this) {
        RuleType.AllowOnly -> R.string.rule_type_allow_only
        RuleType.BlockDuring -> R.string.rule_type_block_during
        RuleType.DoNotDisturb -> R.string.rule_type_do_not_disturb
    }
