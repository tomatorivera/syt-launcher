package tomatorivera.syt.launcher

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** The favorites in their order, each with buttons to move it: no drag gestures. */
@Composable
fun FavoritesSection(viewModel: FavoritesViewModel) {
    val favorites by viewModel.favorites.collectAsState()
    Text(
        text = stringResource(R.string.settings_favorites),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    if (favorites.isEmpty()) Text(stringResource(R.string.settings_favorites_empty))
    favorites.forEachIndexed { index, app ->
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(app.label, modifier = Modifier.weight(1f))
            val up = stringResource(R.string.settings_favorite_up_of, app.label)
            TextButton(
                onClick = { viewModel.move(app, -1) },
                enabled = index > 0,
                modifier = Modifier.semantics { contentDescription = up },
            ) { Text(stringResource(R.string.settings_favorite_up)) }
            val down = stringResource(R.string.settings_favorite_down_of, app.label)
            TextButton(
                onClick = { viewModel.move(app, 1) },
                enabled = index < favorites.lastIndex,
                modifier = Modifier.semantics { contentDescription = down },
            ) { Text(stringResource(R.string.settings_favorite_down)) }
        }
    }
}
