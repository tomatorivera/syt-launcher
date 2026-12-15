package tomatorivera.syt.launcher

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Test build only: closes the app with an uncaught exception, to try the crash handler on the phone. */
@Composable
fun CrashTestButton() {
    Button(
        onClick = { throw IllegalStateException("Test crash from the Settings screen") },
        modifier = Modifier.padding(top = 24.dp),
    ) {
        Text(stringResource(R.string.settings_crash_test))
    }
}
