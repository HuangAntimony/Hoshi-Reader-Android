package moe.antimony.hoshi.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline

// The field grows from the button's bounds. Search and Back travel between their own slots.
internal class SearchHeaderTransition(
    val field: Modifier = Modifier,
    val button: Modifier = Modifier,
) {
    @Composable
    fun SearchButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
        Box(field) {
            IconButton(onClick = onClick, enabled = enabled, modifier = button) {
                Icon(Icons.Rounded.Search, label)
            }
        }
    }
}

@Composable
internal fun <T> HoshiSearchHeader(
    search: T,
    modifier: Modifier = Modifier,
    content: @Composable (T, SearchHeaderTransition) -> Unit,
) {
    if (LocalHoshiEInkMode.current) {
        Box(modifier.fillMaxWidth()) { content(search, SearchHeaderTransition()) }
        return
    }
    // Compose shared bounds don't inherit the Material motion scheme automatically.
    val motion = MaterialTheme.motionScheme
    val transform = remember(motion) { BoundsTransform { _, _ -> motion.defaultSpatialSpec() } }
    val enter = fadeIn(motion.fastEffectsSpec())
    val exit = fadeOut(motion.fastEffectsSpec())
    SharedTransitionLayout(modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = search,
            label = "Search header",
            // Let the shared bounds animate without resizing the results on every frame.
            transitionSpec = { (enter togetherWith exit).using(null) },
        ) { state ->
            val field = Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState("search-field"),
                animatedVisibilityScope = this,
                enter = enter,
                exit = fadeOut(motion.slowEffectsSpec()),
                boundsTransform = transform,
                // Reveal the field without scaling or reflowing its text on every frame.
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.None, Alignment.CenterStart),
                clipInOverlayDuringTransition = OverlayClip(SearchBarDefaults.inputFieldShape),
            )
            val button = Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState("search-button"),
                animatedVisibilityScope = this,
                enter = enter,
                exit = exit,
                boundsTransform = transform,
                zIndexInOverlay = 1f,
            )
            content(state, SearchHeaderTransition(field, button))
        }
    }
}

// Keep one editable Material input above the page's own results. SearchBar's
// collapsed slot disables the keyboard and expects a separate results window.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HoshiSearchField(
    state: TextFieldState,
    placeholder: String,
    contentLanguageProfile: ContentLanguageProfile,
    active: Boolean,
    expandOnFocus: Boolean,
    onOpen: () -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    inputModifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    scrollState: ScrollState = rememberScrollState(),
) {
    val bar = rememberInlineSearchState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    Box(
        modifier.fillMaxWidth().windowInsetsPadding(SearchBarDefaults.windowInsets)
            .heightIn(min = TopAppBarDefaults.TopAppBarExpandedHeight),
        contentAlignment = Alignment.Center,
    ) {
        HoshiSearchInput(
            state = state,
            bar = bar,
            placeholder = placeholder,
            contentLanguageProfile = contentLanguageProfile,
            onSubmit = {
                focusManager.clearFocus()
                onSubmit()
            },
            modifier = Modifier
                .searchFieldWidth(expandOnFocus, bar.targetValue == SearchBarValue.Expanded)
                .then(inputModifier)
                .onFocusChanged {
                    if (it.isFocused) {
                        if (!active) onOpen()
                    } else if (bar.targetValue == SearchBarValue.Expanded) {
                        scope.launch { bar.animateToCollapsed() }
                    }
                },
            enabled = enabled,
            readOnly = !active,
            scrollState = scrollState,
            textStyle = textStyle,
            onClose = onClose.takeIf { active },
            onClear = onClear,
        )
    }
}

// Page and sheet hosts own the transition. InputField only needs to track focus.
@Composable
private fun rememberInlineSearchState() = remember {
    SearchBarState(SearchBarValue.Collapsed, animationSpecForExpand = snap(), animationSpecForCollapse = snap())
}

@Composable
internal fun HoshiSearchInput(
    state: TextFieldState,
    placeholder: String,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    transition: SearchHeaderTransition = SearchHeaderTransition(),
    onClose: (() -> Unit)? = null,
    contentLanguageProfile: ContentLanguageProfile? = null,
    containerColor: Color = SearchBarDefaults.collapsedContainedSearchBarColor,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    scrollState: ScrollState = rememberScrollState(),
    bar: SearchBarState = rememberInlineSearchState(),
) {
    SearchBarDefaults.InputField(
        textFieldState = state,
        searchBarState = bar,
        onSearch = { onSubmit() },
        modifier = modifier.then(transition.field).fillMaxWidth().hoshiContainerOutline(SearchBarDefaults.inputFieldShape),
        enabled = enabled,
        readOnly = readOnly,
        keyboardOptions = contentLanguageProfile?.let { hoshiContentKeyboardOptions(it, imeAction = ImeAction.Search) }
            ?: KeyboardOptions(imeAction = ImeAction.Search),
        scrollState = scrollState,
        textStyle = textStyle,
        colors = SearchBarDefaults.inputFieldColors(
            focusedContainerColor = containerColor,
            unfocusedContainerColor = containerColor,
            disabledContainerColor = containerColor,
        ),
        placeholder = {
            Text(placeholder, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingIcon = {
            // InputField offsets icons inward without reserving the 4 dp gap to the text.
            val icon = Modifier.padding(end = 4.dp)
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = icon.then(transition.button), enabled = enabled) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.search_close))
                }
            } else Icon(Icons.Rounded.Search, null, icon.minimumInteractiveComponentSize())
        },
        trailingIcon = if (readOnly || state.text.isEmpty()) null else ({
            IconButton(onClick = onClear, modifier = Modifier.padding(start = 4.dp), enabled = enabled) {
                Icon(Icons.Rounded.Close, stringResource(R.string.action_clear))
            }
        }),
    )
}

@Composable
private fun Modifier.searchFieldWidth(expandOnFocus: Boolean, expanded: Boolean): Modifier {
    val target = if (expandOnFocus && expanded) 1f else 0f
    val expansion = if (expandOnFocus && !LocalHoshiEInkMode.current) {
        animateFloatAsState(target, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Search expansion")
    } else null
    // Read the spring during measurement so only the field needs to relayout.
    return layout { measurable, constraints ->
        val pane = constraints.maxWidth
        val restingWidth = minOf(720.dp.roundToPx(), (pane - 2 * 24.dp.roundToPx()).coerceAtLeast(0))
        val restingStart = (pane - restingWidth) / 2
        val progress = expansion?.value ?: target
        val focusedMargin = 12.dp.roundToPx()
        val start = lerp(restingStart, focusedMargin, progress).coerceAtLeast(0)
        val end = lerp(restingStart + restingWidth, pane - focusedMargin, progress).coerceAtMost(pane)
        val width = (end - start).coerceAtLeast(0)
        val field = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(pane, field.height) { field.placeRelative(start, 0) }
    }
}
