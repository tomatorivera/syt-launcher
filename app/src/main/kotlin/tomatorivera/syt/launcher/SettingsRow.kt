package tomatorivera.syt.launcher

import androidx.annotation.DrawableRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytType

/** An entry of Settings: what it is about and how it stands, leading to where it is changed. */
@Composable
fun SettingsRow(@DrawableRes icon: Int, title: String, value: String?, onClick: () -> Unit) {
    ItemRow(title = title, onClick = onClick, minHeight = 56.dp, leading = { SytIcon(icon) }) {
        value?.let { Text(it, color = SytColors.Tertiary, style = SytType.Secondary) }
    }
}
