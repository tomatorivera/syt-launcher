package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tomatorivera.syt.launcher.rules.NotificationLevel

/** Where the apps that go on notifying are marked, once. It closes when the choice is made. */
class InitialChoiceActivity : ComponentActivity() {
    private val viewModel: InitialChoiceViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = sytApplication
                InitialChoiceViewModel(
                    app.notificationRepository,
                    app.appListCache.apps,
                    app.configChanges,
                    app.packageName,
                    suggestions = { app.suggestedNotifyingApps(app.essentialApps) },
                    savedState = createSavedStateHandle(),
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SytTheme { InitialChoiceScreen(viewModel, onMade = ::finish) } }
    }
}

@Composable
private fun InitialChoiceScreen(viewModel: InitialChoiceViewModel, onMade: () -> Unit) {
    val choice by viewModel.choice.collectAsState()
    val isMade = choice?.isMade == true
    LaunchedEffect(isMade) { if (isMade) onMade() }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.choice_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.choice_explanation))
            val apps = choice?.apps
            if (apps == null) {
                CircularProgressIndicator()
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(apps, key = { it.app.packageName }) { app -> ChoiceRow(app, viewModel) }
                }
                Button(onClick = viewModel::confirm, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.choice_confirm))
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(app: ChoiceApp, viewModel: InitialChoiceViewModel) {
    val kept = app.kept
    val selected by viewModel.selected.collectAsState()
    val checked = if (kept == null) app.app.packageName in selected.orEmpty() else kept == NotificationLevel.Normal
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(
            value = checked,
            enabled = kept == null,
            role = Role.Checkbox,
            onValueChange = { viewModel.toggle(app.app) },
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = kept == null)
        Text(
            text = if (kept == null) app.label else stringResource(R.string.choice_kept, app.label, stringResource(kept.label)),
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
