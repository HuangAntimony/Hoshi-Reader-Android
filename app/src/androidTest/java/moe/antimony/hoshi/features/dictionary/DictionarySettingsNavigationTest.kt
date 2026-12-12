package moe.antimony.hoshi.features.dictionary

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DictionarySettingsNavigationTest {
    @get:Rule val compose = createComposeRule()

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
