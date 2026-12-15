package tomatorivera.syt.launcher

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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/** Lets the user mark the apps of a rule. Receives the current selection and returns the new one as a result. */
class AppPickerActivity : ComponentActivity() {
    private val viewModel: AppPickerViewModel by viewModels {
        viewModelFactory {
            initializer {
                AppPickerViewModel(
                    initiallySelected = intent.getStringArrayExtra(EXTRA_PACKAGES).orEmpty().toSet(),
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
        setResult(RESULT_OK, Intent().putExtra(EXTRA_PACKAGES, viewModel.selected.toTypedArray()))
        finish()
    }

    companion object {
        const val EXTRA_PACKAGES = "packages"
    }
}

@Composable
private fun AppPickerScreen(viewModel: AppPickerViewModel, onDone: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.picker_title), style = MaterialTheme.typography.headlineMedium)
            val apps = viewModel.apps
            if (apps == null) {
                CircularProgressIndicator()
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(apps, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { viewModel.toggle(app.packageName) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = app.packageName in viewModel.selected, onCheckedChange = null)
                            Text(app.label, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.picker_done)) }
        }
    }
}
