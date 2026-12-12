package moe.antimony.hoshi.features.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.dictionary.DictionaryDestination
import moe.antimony.hoshi.features.dictionary.DictionaryLibraryContent
import moe.antimony.hoshi.features.dictionary.DictionarySettings
import moe.antimony.hoshi.features.dictionary.DictionaryUiState
import moe.antimony.hoshi.features.reader.ReaderAppearanceScreen
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsDetailLayoutTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun dictionariesTitleUsesCompactHeader() {
        showDictionaries()
        val title = compose.onNodeWithText(context.getString(R.string.settings_dictionaries))
            .getUnclippedBoundsInRoot()
        val root = compose.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        assertEquals(
            "Dictionary title should be centered",
            (root.left.value + root.right.value) / 2,
            (title.left.value + title.right.value) / 2,
            1f,
        )
        assertTrue("Expected a compact header, got $title in $root", title.bottom - root.top < 112.dp)
    }

    @Test
    fun appearanceContentStartsDirectlyBelowCompactHeader() {
        compose.withAppearanceFixture(temporary.root) { fonts, model ->
            showCompactPage {
                ReaderAppearanceScreen(
                    settings = SettingsLoadState.Loaded(ReaderSettings()),
                    onRetrySettings = {},
                    profileName = "Japanese",
                    onSettingsChange = {},
                    sasayakiSettings = SettingsLoadState.Loaded(SasayakiSettings()),
                    onRetrySasayakiSettings = {},
                    onSasayakiSettingsChange = {},
                    fontManager = fonts,
                    onClose = {},
                    viewModel = model,
                )
            }
            val title = compose.onNodeWithText(context.getString(R.string.reader_settings_profile_title, "Japanese"))
                .getUnclippedBoundsInRoot()
            val tab = compose.onNodeWithText(context.getString(R.string.reader_appearance_text))
                .getUnclippedBoundsInRoot()
            assertTrue(
                "Appearance tabs should follow the compact title, got $tab below $title",
                tab.top - title.bottom in 0.dp..56.dp,
            )
        }
    }

    @Test
    fun dictionaryFrequencyLabelStaysOnOneLineAtCompactWidth() {
        showDictionaries()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(context.getString(R.string.dictionary_type_frequency), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().hasVisualOverflow)
    }

    @Test
    fun dictionaryHeaderKeepsImportDownloadAndSubmenuActionsSeparate() {
        val opened = mutableListOf<DictionaryDestination>()
        var imports = 0
        var downloads = 0
        showDictionaries(onOpen = { opened += it }, onImport = { imports++ }, onDownload = { downloads++ })
        fun row(label: Int) = compose.onNodeWithText(context.getString(label))
        row(R.string.dictionary_download_recommended).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.dictionary_import_action)).performClick()
        row(R.string.dictionary_default_tab).assertIsOff().performClick().assertIsOn()
        row(R.string.dictionary_custom_css).performClick()
        row(R.string.settings_title).performClick()
        row(R.string.dictionary_type_frequency).performClick().assertIsSelected()
        compose.runOnIdle {
            assertEquals(listOf(DictionaryDestination.CustomCss, DictionaryDestination.Settings), opened)
            assertEquals(1, imports)
            assertEquals(1, downloads)
        }
    }

    private fun showDictionaries(
        onOpen: (DictionaryDestination) -> Unit = {},
        onImport: () -> Unit = {},
        onDownload: () -> Unit = {},
    ) {
        var state by mutableStateOf(
            DictionaryUiState(
                settingsLoadState = SettingsLoadState.Loaded(DictionarySettings(dictionaryTabDefault = false)),
                dictionariesLoadState = SettingsLoadState.Loaded(emptyMap()),
            ),
        )
        showCompactPage {
            DictionaryLibraryContent(
                uiState = state,
                onClose = {},
                onOpen = onOpen,
                onRetry = {},
                onImport = onImport,
                onDownload = onDownload,
                onDownloadFont = {},
                onUpdate = {},
                onSettingsChange = { change ->
                    val updated = change(state.settings)
                    state = state.copy(settings = updated, settingsLoadState = SettingsLoadState.Loaded(updated))
                },
                onSelectType = { state = state.copy(selectedType = it) },
                onMove = { _, _ -> },
                onEnabledChange = { _, _ -> },
                onDelete = {},
            )
        }
    }

    private fun showCompactPage(content: @Composable () -> Unit) {
        compose.setContent {
            HoshiReaderTheme {
                Box(Modifier.requiredSize(360.dp, 780.dp).testTag(RootTag)) { content() }
            }
        }
    }

    private companion object {
        const val RootTag = "settings-detail-root"
    }
}
