package tomatorivera.syt.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import tomatorivera.syt.launcher.ui.AppIcon
import tomatorivera.syt.launcher.ui.ScreenHeader
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytType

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
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 16.dp)) {
        ScreenHeader(stringResource(R.string.filtered_title), Modifier.padding(start = 24.dp, end = 12.dp)) {
            if (!items.isNullOrEmpty()) {
                SytIconButton(
                    R.drawable.ic_list_x,
                    stringResource(R.string.filtered_discard_all),
                    onDiscardAll,
                    iconSize = 22.dp,
                )
            }
        }
        if (items == null) return@Column
        if (items.isEmpty()) {
            Text(
                text = stringResource(R.string.filtered_empty),
                color = SytColors.Secondary,
                style = SytType.Body,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)) {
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
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = open, onClick = onOpen)
            .padding(start = 24.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
    ) {
        AppIcon(item.packageName, item.app?.activityName, 64.dp)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(
                stringResource(R.string.filtered_item_header, item.appLabel, item.time),
                color = SytColors.Tertiary,
                style = SytType.Caption,
            )
            if (item.title.isNotEmpty()) {
                Text(
                    item.title,
                    color = SytColors.Text,
                    style = SytType.ItemTitle,
                    modifier = Modifier.padding(top = 1.dp, bottom = 3.dp),
                )
            }
            if (item.title.isEmpty() && item.text.isEmpty()) {
                Text(stringResource(R.string.filtered_no_text), color = SytColors.Secondary, style = SytType.Secondary)
            }
            if (item.text.isNotEmpty()) {
                // Every message of a chat is shown: a cut one couldn't be read.
                val maxLines = if (item.isConversation) Int.MAX_VALUE else TEXT_LINES
                Text(
                    text = remember(item) { body(item) },
                    color = SytColors.Secondary,
                    style = SytType.Secondary,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SytIconButton(
            R.drawable.ic_x,
            stringResource(R.string.filtered_discard_one, item.appLabel),
            onDiscard,
            // Up, so the cross lines up with the first line.
            modifier = Modifier.offset(y = (-14).dp),
        )
    }
}

/** A chat's messages a line each, with who wrote them standing out; anything else as it is. */
private fun body(item: FilteredItem): AnnotatedString = buildAnnotatedString {
    if (item.messages.isEmpty()) {
        append(item.text)
        return@buildAnnotatedString
    }
    item.messages.forEachIndexed { index, message ->
        if (index > 0) append('\n')
        message.sender?.let {
            withStyle(SpanStyle(color = SytColors.Text, fontWeight = FontWeight.Medium)) { append(it) }
            append(' ')
        }
        append(message.text)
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
