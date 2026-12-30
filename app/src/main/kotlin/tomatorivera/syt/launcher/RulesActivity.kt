package tomatorivera.syt.launcher

import android.content.Intent
import android.content.res.Resources
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.RuleType
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.PendingNote
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytSwitch
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

/** The rules, each with its switch. They are created and edited in [RuleEditorActivity]. */
class RulesActivity : ComponentActivity() {
    private val viewModel: RulesViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.rulesViewModel() } }
    }

    private val changesViewModel: ChangesViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.changesViewModel() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent {
            SytTheme { RulesScreen(viewModel, changesViewModel, onBack = ::finish, onEditRule = ::editRule) }
        }
    }

    // In case the alarm for a pending change didn't arrive, or arrives late.
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { sytApplication.configChanges.applyDue() }
    }

    private fun editRule(id: Long) {
        startActivity(Intent(this, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id))
    }
}

@Composable
private fun RulesScreen(
    viewModel: RulesViewModel,
    changesViewModel: ChangesViewModel,
    onBack: () -> Unit,
    onEditRule: (Long) -> Unit,
) {
    val rules by viewModel.rules.collectAsState()
    val pending by viewModel.pendingChanges.collectAsState()
    val now = countdownNow(viewModel::now, ticking = pending.isNotEmpty())
    SytScreen {
        BackBar(onBack) {
            SytIconButton(
                R.drawable.ic_plus,
                stringResource(R.string.settings_new_rule),
                { onEditRule(Rule.NEW_ID) },
                tint = SytColors.Blue,
                iconSize = 22.dp,
            )
        }
        ScreenTitle(stringResource(R.string.settings_rules), Modifier.padding(top = 12.dp, bottom = 8.dp))
        TopicChanges(changesViewModel, ChangeTopic.Rules)
        Hint(stringResource(R.string.settings_rules_browsers_note), Modifier.padding(bottom = 12.dp))
        // While loading it shows the empty message too, so the screen below doesn't jump when the rules arrive.
        val loaded = rules.orEmpty()
        if (loaded.isEmpty()) Hint(stringResource(R.string.settings_rules_empty))
        loaded.forEach { rule ->
            RuleRow(
                rule,
                pending = pending[rule.id]?.let { LocalResources.current.ruleChangeText(it, now) },
                onClick = { onEditRule(rule.id) },
                onActiveChange = { viewModel.setActive(rule, it) },
            )
        }
    }
}

@Composable
private fun RuleRow(rule: Rule, pending: String?, onClick: () -> Unit, onActiveChange: (Boolean) -> Unit) {
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    ItemRow(
        title = rule.name,
        onClick = onClick,
        minHeight = 72.dp,
        titleColor = if (rule.isActive) SytColors.Text else SytColors.Secondary,
        leading = { SytIcon(rule.type.icon, description = stringResource(rule.type.label)) },
        details = {
            if (rule.type == RuleType.DoNotDisturb) {
                Hint(stringResource(R.string.rules_with_do_not_disturb))
            } else {
                rule.slots.forEach {
                    Hint(if (rule is AllowOnlyRule) it.allowOnlySummary(resources, time) else it.summary(resources, time))
                }
            }
            pending?.let { PendingNote(it) }
        },
    ) {
        SytSwitch(
            checked = rule.isActive,
            onCheckedChange = onActiveChange,
            modifier = Modifier.semantics { contentDescription = rule.name },
        )
    }
}

/** What the pending change of a rule does and how long is left, rounded up to the minute: "Se borra en 3 h 12 min". */
private fun Resources.ruleChangeText(change: PendingChange, now: Instant): String {
    val minutes = (Duration.between(now, change.dueAt).seconds.coerceAtLeast(0) + 59) / 60
    val text = when (val request = change.request) {
        is DeleteRule -> R.string.rule_change_deletes
        is SetRuleActive -> if (request.isActive) R.string.rule_change_applies else R.string.rule_change_deactivates
        else -> R.string.rule_change_applies
    }
    return getString(text, Duration.ofMinutes(minutes).text(this))
}
