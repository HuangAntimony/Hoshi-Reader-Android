package moe.antimony.hoshi.features.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Wallpaper
import moe.antimony.hoshi.R
import org.junit.Assert.assertEquals
import org.junit.Test

class AdvancedSettingsRowsTest {
    @Test
    fun syncingAndBackupShareTheGroupBeforeBookCoverLockScreen() {
        val sections = advancedSettingsSections()

        assertEquals(
            listOf(
                listOf(R.string.advanced_audio, R.string.tts_title, R.string.advanced_sasayaki_audiobooks),
                listOf(R.string.sync_title, R.string.settings_backup),
                listOf(R.string.settings_book_cover_wallpaper),
                listOf(R.string.advanced_external_lookup),
            ),
            sections.map { section -> section.rows.map { it.titleRes } },
        )

        val data = sections[1].rows
        assertEquals(listOf(AdvancedDestination.Syncing, AdvancedDestination.Backup), data.map { it.destination })
        assertEquals(listOf(Icons.Rounded.CloudSync, Icons.Rounded.SettingsBackupRestore), data.map { it.icon })
        val wallpaper = sections[2].rows.single()
        assertEquals(AdvancedDestination.BookCoverWallpaper, wallpaper.destination)
        assertEquals(Icons.Rounded.Wallpaper, wallpaper.icon)
        assertEquals(AdvancedDestination.ExternalLookup, sections.last().rows.single().destination)
    }
}
