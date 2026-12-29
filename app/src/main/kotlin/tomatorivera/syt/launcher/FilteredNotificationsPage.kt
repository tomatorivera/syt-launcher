package tomatorivera.syt.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

private const val TEXT_LINES = 6

/** The notifications taken off Android's panel to be read later. They are only read while this page is composed. */
@Composable
fun FilteredNotificationsPage(
    viewModel: FilteredNotificationsViewModel,
    onOpen: (FilteredItem) -> Unit,
    onDiscardAll: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.observe() }
    }
    val items = viewModel.items
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 24.dp)) {
        Text(
            text = stringResource(R.string.filtered_title),
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        if (items == null) return@Column
        if (items.isEmpty()) {
            Text(
                text = stringResource(R.string.filtered_empty),
                color = Color.White,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
        } else {
            TextButton(onClick = onDiscardAll, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(stringResource(R.string.filtered_discard_all), color = Color.White)
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                items(items, key = { it.key }) { item ->
                    FilteredRow(item, onOpen = { onOpen(item) }, onDiscard = { viewModel.discard(item) })
                }
            }
        }
    }
}

@Composable
private fun FilteredRow(item: FilteredItem, onOpen: () -> Unit, onDiscard: () -> Unit) {
    val open = stringResource(R.string.filtered_open)
    Column(
        Modifier.fillMaxWidth().clickable(onClickLabel = open, onClick = onOpen).padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(item.appLabel, color = Color.White, style = MaterialTheme.typography.labelLarge)
            Text(item.time, color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
        if (item.title.isNotEmpty()) {
            Text(item.title, color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
        if (item.title.isEmpty() && item.text.isEmpty()) {
            Text(stringResource(R.string.filtered_no_text), color = Color.White)
        }
        if (item.text.isNotEmpty()) {
            // Every message of a chat is shown: a cut one couldn't be read.
            val maxLines = if (item.isConversation) Int.MAX_VALUE else TEXT_LINES
            Text(item.text, color = Color.White, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = onDiscard) { Text(stringResource(R.string.filtered_discard), color = Color.White) }
    }
}

@Composable
fun DiscardAllDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(stringResource(R.string.filtered_discard_all_question)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.filtered_discard_all)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.filtered_cancel)) } },
    )
}
