package tomatorivera.syt.launcher

import android.app.role.RoleManager
import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Whether this app is the one Android opens with the home button. */
fun isHomeScreen(context: Context): Boolean =
    context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)

/** Says whether the app is the home screen, and leads to the Android setting that chooses it. */
@Composable
fun HomeScreenSection(isHomeScreen: Boolean, onChoose: () -> Unit) {
    Text(
        text = stringResource(R.string.settings_home_screen),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    val status = if (isHomeScreen) R.string.settings_home_screen_is_us else R.string.settings_home_screen_is_not_us
    Text(stringResource(status, stringResource(R.string.app_name)))
    OutlinedButton(onClick = onChoose) { Text(stringResource(R.string.settings_home_screen_choose)) }
}
