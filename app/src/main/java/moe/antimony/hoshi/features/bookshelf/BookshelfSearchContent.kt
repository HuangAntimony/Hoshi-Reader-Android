package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.navigation.MainTabHeadingBar
import moe.antimony.hoshi.ui.HoshiSearchHeader
import moe.antimony.hoshi.ui.HoshiSearchInput
import moe.antimony.hoshi.ui.HoshiVerticalMenu
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal const val BookshelfSearchListTag = "bookshelf-search-results"
internal const val BookshelfSearchBlankTag = "bookshelf-search-blank"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookshelfHomeBar(
    scroll: TopAppBarScrollBehavior?,
    search: TextFieldState?,
    contentLanguageProfile: ContentLanguageProfile,
    enabled: Boolean,
    onSearch: () -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    // Only an explicit tap should open the keyboard. Restoring results never replays it.
    var focusOnOpen by remember { mutableStateOf(false) }
    val label = stringResource(R.string.bookshelf_home_search)
    HoshiSearchHeader(search) { field, transition ->
        if (field == null) {
            MainTabHeadingBar(
                title = stringResource(R.string.main_tab_books),
                scroll = scroll,
                navigationIcon = {
                    transition.SearchButton(label, enabled) {
                        focusOnOpen = true
                        onSearch()
                    }
                },
                actions = actions,
            )
        } else {
            val focus = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            fun edit() {
                focus.requestFocus()
                keyboard?.show()
            }
            LaunchedEffect(focusOnOpen) {
                if (focusOnOpen) {
                    focusOnOpen = false
                    edit()
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Keep the original search tap inside Back's touch target even at the width cap.
                Box(Modifier.weight(1f).padding(end = 8.dp)) {
                    HoshiSearchInput(
                        state = field,
                        placeholder = label,
                        contentLanguageProfile = contentLanguageProfile,
                        onSubmit = onSubmit,
                        onClear = { field.clearText(); edit() },
                        onClose = onClose,
                        enabled = enabled,
                        transition = transition,
                        modifier = Modifier.widthIn(max = 720.dp).focusRequester(focus),
                    )
                }
                CompositionLocalProvider(LocalContentColor provides TopAppBarDefaults.topAppBarColors().actionIconContentColor) {
                    actions()
                }
            }
        }
    }
}

// Observe presses and wheel scrolling without consuming a book tap, hold or drag.
internal fun Modifier.dismissSearchKeyboard(onDismiss: () -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            when (awaitPointerEvent(PointerEventPass.Initial).type) {
                PointerEventType.Press, PointerEventType.Scroll -> onDismiss()
            }
        }
    }
}

@Composable
internal fun BookshelfSearchHeading(
    section: BookshelfSectionModel,
    enabled: Boolean,
    allowShelfMenu: Boolean,
    onOpen: () -> Unit,
    menuItems: @Composable (dismiss: () -> Unit) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val interactive = section.shelfName != null || section.seriesKey != null
    Box {
        BookshelfSectionHeader(
            title = section.titleRes?.let { stringResource(it) } ?: section.title,
            count = section.books.size,
            showChevron = interactive,
            modifier = if (interactive) {
                Modifier.combinedClickable(
                    enabled = enabled,
                    onClick = onOpen,
                    onLongClick = if (allowShelfMenu && section.shelfName != null) ({ menu = true }) else null,
                )
            } else Modifier,
        )
        HoshiVerticalMenu(expanded = menu, onDismissRequest = { menu = false }) {
            menuItems { menu = false }
        }
    }
}

@Composable
internal fun BookshelfSearchEmpty() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.SearchOff, null, Modifier.size(36.dp), tint = hoshiSurfaces.muted)
        Text(stringResource(R.string.bookshelf_home_search_empty), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.bookshelf_search_retry), style = MaterialTheme.typography.bodyMedium, color = hoshiSurfaces.muted)
    }
}
