package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.SearchIndex
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SearchField
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytCheckbox
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytLazyScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.TargetIcon
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge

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
        enableSytEdgeToEdge()
        setContent { SytTheme { InitialChoiceScreen(viewModel, onMade = ::finish) } }
    }
}

@Composable
private fun InitialChoiceScreen(viewModel: InitialChoiceViewModel, onMade: () -> Unit) {
    val choice by viewModel.choice.collectAsState()
    val isMade = choice?.isMade == true
    LaunchedEffect(isMade) { if (isMade) onMade() }
    val all = choice?.apps
    val query = viewModel.query
    val index = remember(all) { all?.let { apps -> SearchIndex(apps) { it.label } } }
    val apps = remember(index, query) { index?.matching(query) }
    SytLazyScreen(
        bottom = all?.let {
            {
                SytButton(
                    stringResource(R.string.choice_confirm),
                    viewModel::confirm,
                    icon = R.drawable.ic_check,
                    kind = SytButtonKind.Accent,
                )
            }
        },
    ) {
        item {
            ScreenTitle(stringResource(R.string.choice_title), Modifier.padding(top = 24.dp))
            Text(
                stringResource(R.string.choice_explanation),
                Modifier.padding(top = 10.dp, bottom = 14.dp),
                color = SytColors.Secondary,
                style = SytType.Body,
            )
            SearchField(
                query,
                viewModel::onQueryChange,
                placeholder = stringResource(R.string.search_apps),
                modifier = Modifier.padding(bottom = 8.dp),
            )
            if (apps?.isEmpty() == true) Hint(stringResource(R.string.search_no_results))
        }
        if (apps == null) {
            item { CircularProgressIndicator() }
        } else {
            items(apps, key = { it.app.packageName }) { app -> ChoiceRow(app, viewModel) }
        }
    }
}

@Composable
private fun ChoiceRow(app: ChoiceApp, viewModel: InitialChoiceViewModel) {
    val kept = app.kept
    val selected by viewModel.selected.collectAsState()
    val checked = if (kept == null) app.app.packageName in selected.orEmpty() else kept == NotificationLevel.Normal
    ItemRow(
        title = if (kept == null) app.label else stringResource(R.string.choice_kept, app.label, stringResource(kept.label)),
        modifier = Modifier.toggleable(
            value = checked,
            enabled = kept == null,
            role = Role.Checkbox,
            onValueChange = { viewModel.toggle(app.app) },
        ),
        titleColor = if (kept == null) SytColors.Text else SytColors.Tertiary,
        leading = { TargetIcon(app.app) },
    ) { SytCheckbox(checked, enabled = kept == null) }
}
