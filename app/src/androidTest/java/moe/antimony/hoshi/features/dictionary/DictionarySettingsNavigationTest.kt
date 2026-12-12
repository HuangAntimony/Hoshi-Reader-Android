package moe.antimony.hoshi.features.dictionary

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DictionarySettingsNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun collapseMenuShowsOnlyTheControlsForTheSelectedMode() {
        val settings = mutableStateOf(DictionarySettings(collapseMode = DictionaryCollapseMode.ExpandAll))
        var opens = 0
        compose.setContent {
            HoshiReaderTheme {
                DictionarySettingsView(
                    onOpenCollapsed = { opens++ },
                    settings = settings.value,
                    termDictionaries = emptyList(),
                    frequencyDictionaries = emptyList(),
                    scanOtherLanguageTextLabelRes = null,
                    onSettingsChange = { settings.value = it(settings.value) },
                    onClose = {},
                )
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun node(label: Int) = compose.onNodeWithText(context.getString(label))
        fun choose(mode: DictionaryCollapseMode) {
            node(R.string.dictionary_mode).performScrollTo().performClick()
            node(mode.labelRes).performClick()
            node(mode.labelRes).assertIsDisplayed()
            compose.runOnIdle { assertEquals(mode, settings.value.collapseMode) }
        }
        val first = node(R.string.dictionary_expand_first)
        val configure = node(R.string.action_configure)
        node(DictionaryCollapseMode.ExpandAll.labelRes).performScrollTo().assertIsDisplayed()
        first.assertDoesNotExist()
        configure.assertDoesNotExist()
        choose(DictionaryCollapseMode.CollapseAll)
        first.performScrollTo().assertIsDisplayed()
        configure.assertDoesNotExist()
        choose(DictionaryCollapseMode.Custom)
        first.performScrollTo().assertIsDisplayed()
        configure.performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, opens) }
        choose(DictionaryCollapseMode.ExpandAll)
        first.assertDoesNotExist()
        configure.assertDoesNotExist()
    }

    @Test fun restoresNestedPageAndReturnsThroughEachParent() {
        val restoration = StateRestorationTester(compose)
        var closes = 0
        restoration.setContent {
            DictionarySettingsNavigation({ closes++ }) { page, open, back ->
                Column {
                    Text(page.name)
                    Button(onClick = back) { Text("Back") }
                    Button(onClick = { open(DictionaryDestination.Settings) }) { Text("Preferences") }
                    Button(onClick = { open(DictionaryDestination.Collapsed) }) { Text("Choose") }
                    Button(onClick = { open(DictionaryDestination.CustomCss) }) { Text("CSS") }
                }
            }
        }
        compose.onNodeWithText("Preferences").performClick()
        compose.onNodeWithText("Choose").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Collapsed").assertExists()
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Settings").assertExists()
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Library").assertExists()
        compose.onNodeWithText("CSS").performClick()
        compose.onNodeWithText("CustomCss").assertExists()
        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithText("Library").assertExists()
        compose.onNodeWithText("Back").performClick()
        compose.runOnIdle { assertEquals(1, closes) }
    }
}
