package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytCheckbox
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytLazyScreen
import tomatorivera.syt.launcher.ui.TargetIcon
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge

/** Lets the user mark the apps and sites of a rule. Receives the current selection and returns the new one as a result. */
class AppPickerActivity : ComponentActivity() {
    private val viewModel: AppPickerViewModel by viewModels {
        viewModelFactory {
            initializer {
                AppPickerViewModel(
                    initiallySelected = targetsIn(intent).orEmpty(),
                    installedApps = sytApplication.installedApps,
                    essentialApps = sytApplication.essentialApps,
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent {
            SytTheme {
                AppPickerScreen(viewModel, onDone = ::finishWithSelection, onBack = ::finish)
            }
        }
    }

    private fun finishWithSelection() {
        setResult(RESULT_OK, putTargets(Intent(), viewModel.selected))
        finish()
    }

    companion object {
        const val EXTRA_PACKAGES = "packages"
        const val EXTRA_DOMAINS = "domains"

        /** The intent that opens the picker with [selected] already chosen. */
        fun intent(context: Context, selected: Set<Target>): Intent =
            putTargets(Intent(context, AppPickerActivity::class.java), selected)

        /** The targets carried by [intent] (the apps' packages and the domains' names), or null if it carries none. */
        fun targetsIn(intent: Intent?): Set<Target>? {
            val packages = intent?.getStringArrayExtra(EXTRA_PACKAGES)
            val domains = intent?.getStringArrayExtra(EXTRA_DOMAINS)
            if (packages == null && domains == null) return null
            return packages.orEmpty().map { Target.App(it) }.toSet() + domains.orEmpty().map { Target.Domain(it) }
        }

        private fun putTargets(intent: Intent, targets: Set<Target>): Intent =
            intent
                .putExtra(EXTRA_PACKAGES, targets.filterIsInstance<Target.App>().map { it.packageName }.toTypedArray())
                .putExtra(EXTRA_DOMAINS, targets.filterIsInstance<Target.Domain>().map { it.name }.toTypedArray())
    }
}

@Composable
private fun AppPickerScreen(viewModel: AppPickerViewModel, onDone: () -> Unit, onBack: () -> Unit) {
    val resources = LocalResources.current
    SytLazyScreen(
        bottom = {
            SytButton(stringResource(R.string.picker_done), onDone, icon = R.drawable.ic_check, kind = SytButtonKind.Accent)
        },
    ) {
        item {
            BackBar(onBack)
            ScreenTitle(stringResource(R.string.picker_title), Modifier.padding(top = 12.dp, bottom = 20.dp))
            SiteField(viewModel)
        }
        val apps = viewModel.apps
        if (apps == null) {
            item { CircularProgressIndicator() }
        } else {
            items(viewModel.sites, key = { "site:${it.name}" }) { site ->
                TargetRow(site, resources.targetText(site, emptyMap()), checked = true) { viewModel.toggle(site) }
            }
            items(apps, key = { it.packageName }) { app ->
                val target = Target.App(app.packageName)
                TargetRow(target, app.label, checked = target in viewModel.selected) { viewModel.toggle(target) }
            }
        }
    }
}

@Composable
private fun SiteField(viewModel: AppPickerViewModel) {
    val resources = LocalResources.current
    TextField(
        value = viewModel.siteText,
        onValueChange = viewModel::onSiteTextChange,
        placeholder = { Text(stringResource(R.string.picker_site_label)) },
        leadingIcon = { SytIcon(R.drawable.ic_globe, size = 20.dp) },
        trailingIcon = {
            SytIconButton(R.drawable.ic_plus, stringResource(R.string.picker_add_site), viewModel::addSite, tint = SytColors.Blue)
        },
        isError = viewModel.siteError != null,
        supportingText = viewModel.siteError?.let { error -> { Text(resources.domainErrorText(error)) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { viewModel.addSite() }),
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = SytColors.Surface,
            unfocusedContainerColor = SytColors.Surface,
            errorContainerColor = SytColors.Surface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
}

@Composable
private fun TargetRow(target: Target, name: String, checked: Boolean, onToggle: () -> Unit) {
    ItemRow(
        title = name,
        modifier = Modifier.toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() }),
        leading = { TargetIcon(target) },
    ) { SytCheckbox(checked) }
}
