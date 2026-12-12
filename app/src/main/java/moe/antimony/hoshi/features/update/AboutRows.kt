package moe.antimony.hoshi.features.update

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.features.settings.SettingsItem
import androidx.compose.ui.graphics.Color
import moe.antimony.hoshi.features.settings.SettingsNavigationRow

@Composable
internal fun AboutLinkRow(
    label: String,
    url: String,
    openLink: (String) -> Unit,
    supportingText: String? = null,
) {
    SettingsNavigationRow(label, external = true, supportingText = supportingText) { openLink(url) }
}

@Composable
internal fun AboutRow(
    title: String,
    detail: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    SettingsItem(
        headlineContent = {
            Text(title, color = if (enabled && !busy && onClick != null) MaterialTheme.colorScheme.primary else Color.Unspecified)
        },
        supportingContent = detail?.takeIf { it.isNotEmpty() }?.let { { Text(it) } },
        enabled = enabled && !busy,
        onClick = onClick,
        trailingContent = when {
            busy -> ({ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) })
            value != null -> ({ Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(max = 180.dp)) })
            else -> null
        },
    )
}
