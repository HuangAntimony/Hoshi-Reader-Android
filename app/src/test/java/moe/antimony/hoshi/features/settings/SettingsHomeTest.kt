package moe.antimony.hoshi.features.settings

import moe.antimony.hoshi.R
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsHomeTest {
    @Test
    fun settingsGroupsIncludeAndroidReaderBehaviorEntry() {
        val groups = settingsGroups

        assertEquals(
            listOf(
                R.string.settings_profiles,
                R.string.settings_dictionaries,
                R.string.settings_anki,
                R.string.settings_display,
                R.string.settings_appearance,
                R.string.settings_behavior,
                R.string.reader_statistics,
                R.string.settings_advanced,
            ),
            groups.first().map { it.labelRes },
        )
        assertEquals(
            listOf(R.string.settings_diagnostics, R.string.settings_about),
            groups.last().map { it.labelRes },
        )
    }
}
