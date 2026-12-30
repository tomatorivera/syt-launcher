package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge
import tomatorivera.syt.launcher.ui.toEdge

/** The favorites in their order, each with buttons to move it: no drag gestures. */
class FavoritesActivity : ComponentActivity() {
    private val viewModel: FavoritesViewModel by viewModels {
        viewModelFactory {
            initializer { sytApplication.favoritesViewModel() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent {
            SytTheme {
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    AppPickerActivity.targetsIn(result.data)?.let(viewModel::onPicked)
                }
                FavoritesScreen(
                    viewModel,
                    onBack = ::finish,
                    onAdd = { picker.launch(AppPickerActivity.favoritesIntent(this, viewModel.current())) },
                )
            }
        }
    }
}

@Composable
private fun FavoritesScreen(viewModel: FavoritesViewModel, onBack: () -> Unit, onAdd: () -> Unit) {
    val favorites by viewModel.favorites.collectAsState()
    SytScreen {
        BackBar(onBack) {
            SytIconButton(R.drawable.ic_plus, stringResource(R.string.settings_add_favorites), onAdd, tint = SytColors.Blue)
        }
        ScreenTitle(stringResource(R.string.settings_favorites), Modifier.padding(top = 12.dp, bottom = 16.dp))
        if (favorites.isEmpty()) Hint(stringResource(R.string.settings_favorites_empty))
        favorites.forEachIndexed { index, app ->
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    app.label,
                    Modifier.weight(1f),
                    style = SytType.AppName.copy(fontSize = 24.sp, lineHeight = 30.sp),
                )
                Row(Modifier.toEdge()) {
                    SytIconButton(
                        R.drawable.ic_chevron_up,
                        stringResource(R.string.settings_favorite_up_of, app.label),
                        { viewModel.move(app, -1) },
                        tint = SytColors.Secondary,
                        iconSize = 22.dp,
                        enabled = index > 0,
                    )
                    SytIconButton(
                        R.drawable.ic_chevron_down,
                        stringResource(R.string.settings_favorite_down_of, app.label),
                        { viewModel.move(app, 1) },
                        tint = SytColors.Secondary,
                        iconSize = 22.dp,
                        enabled = index < favorites.lastIndex,
                    )
                }
            }
        }
    }
}
