package moe.antimony.hoshi.features.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.antimony.hoshi.R

@Composable
internal fun AppLanguageListItem(
    selected: AppLanguageMode,
    onSelected: (AppLanguageMode) -> Unit,
) {
    SettingsMenuRow(
        label = stringResource(R.string.settings_language),
        leadingContent = { Icon(Icons.Rounded.Language, null) },
        value = stringResource(selected.labelRes),
        options = AppLanguageMode.entries,
        isSelected = { it == selected },
        itemLabel = { stringResource(it.labelRes) },
        onSelect = onSelected,
    )
}

@get:StringRes
private val AppLanguageMode.labelRes: Int
    get() = when (this) {
        AppLanguageMode.System -> R.string.language_follow_system
        AppLanguageMode.English -> R.string.language_english
        AppLanguageMode.SimplifiedChinese -> R.string.language_simplified_chinese
    }
