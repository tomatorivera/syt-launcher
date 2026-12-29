package tomatorivera.syt.launcher

import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** The entry of Settings to the diagnostics. */
@Composable
fun DiagnosticsSection() {
    val context = LocalContext.current
    Text(
        text = stringResource(R.string.settings_diagnostics),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    OutlinedButton(onClick = { context.startActivity(Intent(context, DiagnosticsActivity::class.java)) }) {
        Text(stringResource(R.string.settings_open_diagnostics))
    }
}
