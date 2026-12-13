package moe.antimony.hoshi.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

private val CompactSearchHeight = 48.dp
private val CompactSearchStartPadding = 12.dp
private val CompactSearchIconSpacing = 8.dp

@Composable
private fun CompactSearchIcon(modifier: Modifier = Modifier) {
    Icon(Icons.Rounded.Search, null, modifier.size(20.dp), tint = hoshiSurfaces.muted)
}

@Composable
internal fun HoshiSearchField(
    state: TextFieldState,
    placeholder: String,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    contentLanguageProfile: ContentLanguageProfile? = null,
    onClose: (() -> Unit)? = null,
    inputModifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    containerColor: Color = SearchBarDefaults.collapsedContainedSearchBarColor,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    scrollState: ScrollState = rememberScrollState(),
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextField(
            state = state,
            modifier = Modifier.weight(1f).heightIn(min = if (compact) CompactSearchHeight else SearchBarDefaults.InputFieldHeight)
                .hoshiContainerOutline(SearchBarDefaults.inputFieldShape).then(inputModifier),
            onKeyboardAction = { onSubmit() },
            enabled = enabled,
            textStyle = textStyle,
            keyboardOptions = contentLanguageProfile?.let { hoshiContentKeyboardOptions(it, imeAction = ImeAction.Search) }
                ?: KeyboardOptions(imeAction = ImeAction.Search),
            scrollState = scrollState,
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = SearchBarDefaults.inputFieldShape,
            contentPadding = if (compact) {
                TextFieldDefaults.contentPaddingWithoutLabel(start = CompactSearchStartPadding, top = 8.dp, bottom = 8.dp)
            } else TextFieldDefaults.contentPaddingWithoutLabel(),
            colors = SearchBarDefaults.inputFieldColors(
                focusedContainerColor = containerColor,
                unfocusedContainerColor = containerColor,
            ).copy(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
            placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = if (compact) null else ({ Icon(Icons.Rounded.Search, null) }),
            prefix = if (compact) ({
                // Material adds 2 dp between a prefix and the editable text.
                CompactSearchIcon(Modifier.padding(end = CompactSearchIconSpacing - 2.dp))
            }) else null,
            trailingIcon = if (state.text.isEmpty()) null else ({
                IconButton(onClick = onClear) {
                    Icon(Icons.Rounded.Cancel, stringResource(R.string.action_clear), Modifier.size(20.dp))
                }
            }),
        )
        if (onClose != null) FilledTonalIconButton(
            onClick = onClose,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = containerColor,
                contentColor = hoshiSurfaces.content,
            ),
        ) { Icon(Icons.Rounded.Close, stringResource(R.string.search_close)) }
    }
}

@Composable
internal fun HoshiSearchButton(
    placeholder: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    containerColor: Color = SearchBarDefaults.collapsedContainedSearchBarColor,
) {
    val shape = SearchBarDefaults.inputFieldShape
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth()
            .heightIn(min = if (compact) CompactSearchHeight else SearchBarDefaults.InputFieldHeight)
            .hoshiContainerOutline(shape),
        shape = shape,
        enabled = enabled,
        color = containerColor,
    ) {
        Row(
            Modifier.padding(start = if (compact) CompactSearchStartPadding else 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) CompactSearchIconSpacing else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (compact) CompactSearchIcon() else Icon(Icons.Rounded.Search, null, tint = hoshiSurfaces.muted)
            Text(
                placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = hoshiSurfaces.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
