package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SearchField
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytCheckbox
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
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
                    ownPackage = packageName,
                    appsOnly = intent.getBooleanExtra(EXTRA_APPS_ONLY, false),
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
        private const val EXTRA_APPS_ONLY = "apps_only"

        /** The intent that opens the picker with [selected] already chosen. */
        fun intent(context: Context, selected: Set<Target>): Intent =
            putTargets(Intent(context, AppPickerActivity::class.java), selected)

        /** The intent that opens the picker to choose favorites among any app, with [selected] already marked. */
        fun favoritesIntent(context: Context, selected: Set<Target.App>): Intent =
            intent(context, selected).putExtra(EXTRA_APPS_ONLY, true)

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
    val appsOnly = viewModel.appsOnly
    SytLazyScreen(
        bottom = {
            SytButton(stringResource(R.string.picker_done), onDone, icon = R.drawable.ic_check, kind = SytButtonKind.Accent)
        },
    ) {
        item {
            BackBar(onBack)
            val title = if (appsOnly) R.string.settings_favorites else R.string.picker_title
            ScreenTitle(stringResource(title), Modifier.padding(top = 12.dp, bottom = 20.dp))
            SearchField(
                viewModel.query,
                viewModel::onQueryChange,
                placeholder = stringResource(if (appsOnly) R.string.search_apps else R.string.picker_search),
                modifier = Modifier.padding(bottom = 8.dp),
                keyboardType = if (appsOnly) KeyboardType.Text else KeyboardType.Uri,
                onSubmit = if (viewModel.offeredSite == null) null else viewModel::addOfferedSite,
            )
        }
        val apps = viewModel.shownApps
        if (apps == null) {
            item { CircularProgressIndicator() }
        } else {
            viewModel.offeredSite?.let { site ->
                item(key = "offered") { OfferedSiteRow(site, viewModel::addOfferedSite) }
            }
            items(viewModel.shownSites, key = { "site:${it.name}" }) { site ->
                TargetRow(site, resources.targetText(site, emptyMap()), checked = true) { viewModel.toggle(site) }
            }
            items(apps, key = { it.packageName }) { app ->
                val target = Target.App(app.packageName)
                TargetRow(target, app.label, checked = target in viewModel.selected) { viewModel.toggle(target) }
            }
            if (apps.isEmpty() && viewModel.shownSites.isEmpty() && viewModel.offeredSite == null) {
                item { Hint(stringResource(R.string.search_no_results)) }
            }
        }
    }
}

@Composable
private fun OfferedSiteRow(site: Target.Domain, onAdd: () -> Unit) {
    ItemRow(
        title = stringResource(R.string.picker_add_site, site.name),
        onClick = onAdd,
        titleColor = SytColors.Blue,
        leading = { TargetIcon(site) },
    ) { SytIcon(R.drawable.ic_plus, tint = SytColors.Blue) }
}

@Composable
private fun TargetRow(target: Target, name: String, checked: Boolean, onToggle: () -> Unit) {
    ItemRow(
        title = name,
        modifier = Modifier.toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() }),
        leading = { TargetIcon(target) },
    ) { SytCheckbox(checked) }
}
