package moe.antimony.hoshi.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.awaitCancellation
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.features.bookshelf.BookSeriesCatalog
import moe.antimony.hoshi.features.bookshelf.BookSeriesEditDialog
import moe.antimony.hoshi.features.bookshelf.BookshelfFixture
import moe.antimony.hoshi.features.bookshelf.BookshelfUiState
import moe.antimony.hoshi.features.bookshelf.SeriesPickerDialog
import moe.antimony.hoshi.features.reader.ReaderChapterPosition
import moe.antimony.hoshi.features.reader.ReaderGoToSheet
import moe.antimony.hoshi.features.reader.ReaderGoToTab
import moe.antimony.hoshi.features.reader.readerProgressDisplay
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.tts.TtsPreferences
import moe.antimony.hoshi.features.tts.TtsSettings
import moe.antimony.hoshi.features.tts.TtsWord
import moe.antimony.hoshi.features.tts.TtsWordEditorDialog
import moe.antimony.hoshi.profiles.HoshiProfile
import moe.antimony.hoshi.profiles.ProfileState
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContentKeyboardLocaleTest {
    @get:Rule val compose = createComposeRule()

    @Volatile private var editorInfo: EditorInfo? = null
    private val captureIme = PlatformTextInputInterceptor { request, _ ->
        editorInfo = EditorInfo().also { request.createInputConnection(it).closeConnection() }
        awaitCancellation()
    }

    @Test
    fun librarySearchUpdatesTheImeAsTheProfileChanges() {
        val profiles = listOf(
            HoshiProfile("ja", "Japanese", "ja"), HoshiProfile("en", "English", "en"),
            HoshiProfile("zh", "Chinese", "zh"), HoshiProfile("ko", "Korean", "ko"),
        )
        var profileState by mutableStateOf(ProfileState(profiles, "ja", "zh", null, emptyMap()))
        setContent {
            BookshelfFixture(BookshelfUiState(hasLoadedBooks = true), profileState = profileState)
        }
        compose.onNodeWithContentDescription(text(R.string.bookshelf_home_search)).performClick()
        assertEditor("zh-CN", EditorInfo.IME_ACTION_SEARCH)

        compose.runOnIdle { profileState = profileState.copy(globalActiveProfileId = "en") }
        assertEditor("en-US", EditorInfo.IME_ACTION_SEARCH, forceAscii = true)
        compose.runOnIdle { profileState = profileState.copy(globalActiveProfileId = "ko") }
        assertEditor("ko-KR", EditorInfo.IME_ACTION_SEARCH)
        compose.runOnIdle { profileState = profileState.copy(globalActiveProfileId = "ja") }
        assertEditor("ja-JP", EditorInfo.IME_ACTION_SEARCH)
    }

    @Test
    fun bookSearchUsesTheReaderProfileLanguage() {
        val activeLanguage = ContentLanguageProfile.Korean
        val book = EpubBook("Sample", language = "ja", chapters = emptyList())
        var selectedTab by mutableStateOf(ReaderGoToTab.Chapters)
        setContent {
            ReaderGoToSheet(
                book = book,
                contentLanguageProfile = activeLanguage,
                currentPosition = ReaderChapterPosition(index = 0, progress = 0.0),
                progressDisplay = readerProgressDisplay(activeLanguage),
                highlights = emptyList(),
                selectedTab = selectedTab,
                onSelectedTabChange = { selectedTab = it },
                onChapterJump = { _, _ -> },
                onCharacterJump = {},
                onSearchResultJump = {},
                onHighlightJump = {},
                onHighlightDelete = {},
                onGalleryImageSelected = {},
                onDismiss = {},
            )
        }
        compose.onNodeWithContentDescription(text(R.string.reader_search_in_book)).performClick()
        assertEditor("ko-KR", EditorInfo.IME_ACTION_SEARCH)
    }

    @Test
    fun seriesPickerHintsTheLibraryProfileLanguage() {
        setContent {
            SeriesPickerDialog(
                catalog = BookSeriesCatalog(), current = null, contentLanguageProfile = ContentLanguageProfile.Chinese,
                onChoose = {}, onDismiss = {},
            )
        }
        compose.onNodeWithText(text(R.string.bookshelf_series_search_or_create)).performClick()
        assertEditor("zh-CN")
        val clear = compose.onNodeWithContentDescription(text(R.string.action_clear))
        clear.assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput("系列")
        compose.onNodeWithText(text(R.string.bookshelf_series_auto_recognize)).assertDoesNotExist()
        clear.performClick()
        clear.assertDoesNotExist()
        compose.onNodeWithText(text(R.string.bookshelf_series_auto_recognize)).assertExists()
    }

    @Test
    fun volumeEditorUsesTheCurrentKeyboardWithAJapaneseProfile() {
        val entry = BookEntry(
            File("sample"), BookMetadata(id = "sample", title = "Sample", lastAccess = 0.0, seriesVolumeOverride = "12"),
        )
        setContent {
            BookSeriesEditDialog(
                entry = entry, catalog = BookSeriesCatalog(), library = SeriesLibrary(),
                contentLanguageProfile = ContentLanguageProfile.Japanese,
                onSetSeries = {}, onSaveVolume = { _, _ -> }, onDismiss = {},
            )
        }
        compose.onNodeWithText(text(R.string.bookshelf_series_volume)).performClick()
        compose.onNode(hasSetTextAction()).performClick()
        assertEditor(null)
    }

    @Test
    fun pronunciationFieldsUseTheLanguageOfTheTtsSettings() {
        setContent {
            TtsWordEditorDialog(
                initial = TtsWord("sample", "책", "책들"), bookId = null, sentence = null,
                preferencesState = SettingsLoadState.Loaded(TtsPreferences(settings = TtsSettings(languageId = "ko"))),
                busy = false, previewError = null, onPreview = {}, onSave = { null }, onDelete = { null }, onDismiss = {},
            )
        }
        val fields = compose.onAllNodes(hasSetTextAction())
        compose.waitUntil(5_000) { fields.fetchSemanticsNodes().size == 3 }
        fields[0].performScrollTo().performClick()
        assertEditor("ko-KR")
        fields[1].performScrollTo().performClick()
        assertEditor("ko-KR", EditorInfo.IME_ACTION_DONE)
        fields[2].performScrollTo().performClick()
        assertEditor("ko-KR")
    }

    private fun setContent(content: @Composable () -> Unit) {
        compose.setContent {
            HoshiReaderTheme { InterceptPlatformTextInput(captureIme, content) }
        }
    }

    private fun assertEditor(locale: String?, action: Int? = null, forceAscii: Boolean = false) {
        val info = compose.runOnIdle { checkNotNull(editorInfo).also { editorInfo = null } }
        assertEquals(locale, info.hintLocales?.toLanguageTags())
        if (action != null) assertEquals(action, info.imeOptions and EditorInfo.IME_MASK_ACTION)
        assertEquals(forceAscii, info.imeOptions and EditorInfo.IME_FLAG_FORCE_ASCII != 0)
    }

    private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
}
