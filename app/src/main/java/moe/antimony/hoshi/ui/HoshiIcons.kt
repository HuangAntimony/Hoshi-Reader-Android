package moe.antimony.hoshi.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.ui.graphics.vector.ImageVector

/** Destinations and actions shared by otherwise independent screens. */
internal object HoshiIcons {
    val Statistics: ImageVector get() = Icons.Rounded.Analytics
    val TextToSpeech: ImageVector get() = Icons.Rounded.RecordVoiceOver
    val Audiobook: ImageVector get() = Icons.Rounded.Headphones
    val MoveToShelf: ImageVector get() = Icons.AutoMirrored.Rounded.DriveFileMove
    val SaveFile: ImageVector get() = Icons.Rounded.SaveAlt
}
