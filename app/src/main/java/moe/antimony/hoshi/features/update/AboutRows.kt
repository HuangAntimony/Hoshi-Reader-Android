package moe.antimony.hoshi.features.update

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.features.settings.SettingsItem
import androidx.compose.ui.graphics.Color
import moe.antimony.hoshi.ui.HoshiLinearProgressIndicator
import moe.antimony.hoshi.ui.HoshiLoadingIndicator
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
    downloading: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    SettingsItem(
        headlineContent = {
            Text(title, color = if (enabled && !busy && onClick != null) MaterialTheme.colorScheme.primary else Color.Unspecified)
        },
        supportingContent = if (downloading) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!detail.isNullOrEmpty()) Text(detail)
                    HoshiLinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        } else detail?.takeIf { it.isNotEmpty() }?.let { { Text(it) } },
        enabled = enabled && !busy,
        onClick = onClick,
        trailingContent = when {
            busy && !downloading -> ({ HoshiLoadingIndicator(Modifier.size(18.dp)) })
            value != null -> ({ Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(max = 180.dp)) })
            else -> null
        },
    )
}
