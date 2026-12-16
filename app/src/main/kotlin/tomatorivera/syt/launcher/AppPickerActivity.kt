package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tomatorivera.syt.launcher.rules.Target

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
        enableEdgeToEdge()
        setContent {
            SytTheme {
                AppPickerScreen(viewModel, onDone = ::finishWithSelection)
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
private fun AppPickerScreen(viewModel: AppPickerViewModel, onDone: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.picker_title), style = MaterialTheme.typography.headlineMedium)
            val resources = LocalResources.current
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = viewModel.siteText,
                    onValueChange = viewModel::onSiteTextChange,
                    label = { Text(stringResource(R.string.picker_site_label)) },
                    isError = viewModel.siteError != null,
                    supportingText = { viewModel.siteError?.let { Text(resources.domainErrorText(it)) } },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = viewModel::addSite) { Text(stringResource(R.string.picker_add_site)) }
            }
            val apps = viewModel.apps
            if (apps == null) {
                CircularProgressIndicator()
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(viewModel.sites, key = { "site:${it.name}" }) { site ->
                        TargetRow(resources.targetText(site, emptyMap()), checked = true) { viewModel.toggle(site) }
                    }
                    items(apps, key = { it.packageName }) { app ->
                        val target = Target.App(app.packageName)
                        TargetRow(app.label, checked = target in viewModel.selected) { viewModel.toggle(target) }
                    }
                }
            }
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.picker_done)) }
        }
    }
}

@Composable
private fun TargetRow(text: String, checked: Boolean, onToggle: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(text, modifier = Modifier.padding(start = 12.dp))
    }
}
