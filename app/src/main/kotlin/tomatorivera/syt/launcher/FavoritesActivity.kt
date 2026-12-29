package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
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
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge

/** The favorites in their order, each with buttons to move it: no drag gestures. */
class FavoritesActivity : ComponentActivity() {
    private val viewModel: FavoritesViewModel by viewModels {
        viewModelFactory {
            initializer { FavoritesViewModel(sytApplication.favoriteRepository, sytApplication.appListCache.apps) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent { SytTheme { FavoritesScreen(viewModel, onBack = ::finish) } }
    }
}

@Composable
private fun FavoritesScreen(viewModel: FavoritesViewModel, onBack: () -> Unit) {
    val favorites by viewModel.favorites.collectAsState()
    SytScreen {
        BackBar(onBack)
        ScreenTitle(stringResource(R.string.settings_favorites), Modifier.padding(top = 12.dp, bottom = 16.dp))
        if (favorites.isEmpty()) Hint(stringResource(R.string.settings_favorites_empty))
        favorites.forEachIndexed { index, app ->
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    app.label,
                    Modifier.weight(1f),
                    style = SytType.AppName.copy(fontSize = 24.sp, lineHeight = 30.sp),
                )
                MoveButton(
                    R.drawable.ic_chevron_up,
                    stringResource(R.string.settings_favorite_up_of, app.label),
                    enabled = index > 0,
                ) { viewModel.move(app, -1) }
                MoveButton(
                    R.drawable.ic_chevron_down,
                    stringResource(R.string.settings_favorite_down_of, app.label),
                    enabled = index < favorites.lastIndex,
                ) { viewModel.move(app, 1) }
            }
        }
    }
}

@Composable
private fun MoveButton(icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        SytIcon(icon, tint = if (enabled) SytColors.Secondary else SytColors.Outline, description = description)
    }
}
