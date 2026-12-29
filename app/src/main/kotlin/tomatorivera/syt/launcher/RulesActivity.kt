package tomatorivera.syt.launcher

import android.content.Intent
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
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.RuleType
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytSwitch
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

/** The rules, each with its switch. They are created and edited in [RuleEditorActivity]. */
class RulesActivity : ComponentActivity() {
    private val viewModel: RulesViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                RulesViewModel(app.ruleRepository, app.configChanges) { app.announceChanges(it, app.clock.zone) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent {
            SytTheme { RulesScreen(viewModel, onBack = ::finish, onEditRule = ::editRule) }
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
private fun RulesScreen(viewModel: RulesViewModel, onBack: () -> Unit, onEditRule: (Long) -> Unit) {
    val rules by viewModel.rules.collectAsState()
    val locked by viewModel.lockedRules.collectAsState()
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
        Hint(stringResource(R.string.settings_rules_browsers_note), Modifier.padding(bottom = 12.dp))
        // While loading it shows the empty message too, so the screen below doesn't jump when the rules arrive.
        val loaded = rules.orEmpty()
        if (loaded.isEmpty()) Hint(stringResource(R.string.settings_rules_empty))
        loaded.forEach { rule ->
            RuleRow(
                rule,
                isLocked = rule.id in locked,
                onClick = { onEditRule(rule.id) },
                onActiveChange = { viewModel.setActive(rule, it) },
            )
        }
    }
}

@Composable
private fun RuleRow(rule: Rule, isLocked: Boolean, onClick: () -> Unit, onActiveChange: (Boolean) -> Unit) {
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
                rule.slots.forEach { Hint(it.summary(resources, time)) }
            }
            if (isLocked) Text(stringResource(R.string.settings_rule_pending), color = SytColors.Blue, style = SytType.Small)
        },
    ) {
        SytSwitch(
            checked = rule.isActive,
            onCheckedChange = onActiveChange,
            modifier = Modifier.semantics { contentDescription = rule.name },
            enabled = !isLocked,
        )
    }
}
