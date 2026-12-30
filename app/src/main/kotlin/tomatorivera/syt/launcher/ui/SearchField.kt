package tomatorivera.syt.launcher.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.R

const val SEARCH_FIELD_TAG = "search_field"

/**
 * The field that narrows a list by name. It never takes the focus by itself, so the keyboard only comes up when asked.
 * [onSubmit] is what the keyboard's action does; by default it just closes it.
 */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    onSubmit: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        // A label and not a placeholder: it stays as the field's name, also for TalkBack, once something is written.
        label = { Text(placeholder) },
        leadingIcon = { SytIcon(R.drawable.ic_search, size = 20.dp) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            {
                SytIconButton(R.drawable.ic_x, stringResource(R.string.search_clear), { onQueryChange("") })
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke() ?: focus.clearFocus() }),
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = SytColors.Surface,
            unfocusedContainerColor = SytColors.Surface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = modifier.fillMaxWidth().testTag(SEARCH_FIELD_TAG),
    )
}
