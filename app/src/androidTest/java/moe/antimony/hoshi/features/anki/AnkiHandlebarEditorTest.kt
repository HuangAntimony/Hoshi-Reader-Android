package moe.antimony.hoshi.features.anki

import android.app.ActivityManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextRange
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class AnkiHandlebarEditorTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var saved: String? = null
    private var dismissed = false

    private fun open(value: String, ink: Boolean = false) {
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false, eInkMode = ink) {
                AnkiHandlebarEditor(
                    title = "Field",
                    value = value,
                    firstField = true,
                    dictionaryNames = listOf("JMdict") + List(77) { "Test $it" },
                    onDismiss = { dismissed = true },
                    onSave = { saved = it },
                )
            }
        }
    }

    private fun label(id: Int) = compose.onNodeWithText(context.getString(id))
    private fun saveButton() = compose.onNodeWithContentDescription(context.getString(R.string.action_save))
    private fun close() = compose.onNodeWithContentDescription(context.getString(R.string.action_close)).performClick()
    private fun input(index: Int) = compose.onAllNodes(hasSetTextAction())[index]
    private fun back() = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    @Test fun bothFuriganaFormatsCanBeInsertedFromTheSameSearch() {
        open("{expression}")
        input(1).performTextInput("furigana")
        label(R.string.anki_handle_furigana_html).performScrollTo().assertIsDisplayed().performTouchInput {
            click(percentOffset(.85f, .5f))
        }
        input(0).assertTextContains("{furigana}")
        label(R.string.anki_handle_furigana).performScrollTo().assertIsDisplayed().performTouchInput {
            click(percentOffset(.85f, .5f))
        }
        input(0).assertTextContains("{furigana}{furigana-plain}")
        saveButton().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("{furigana}{furigana-plain}", saved) }
    }

    @Test fun advancedFallbackRowsHaveIndependentPresetAndCustomValues() {
        var settings by mutableStateOf(AnkiSettings())
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                AnkiFallbackSettings(
                    settings = settings,
                    onGlossaryChange = { settings = settings.copy(selectedGlossaryFallback = it) },
                    onSelectionChange = { settings = settings.copy(popupSelectionTextFallback = it) },
                )
            }
        }
        label(R.string.anki_selected_glossary_fallback).performClick()
        compose.onNodeWithText("{bilingual-definition}").performClick()
        label(R.string.anki_popup_selection_text_fallback).performClick()
        label(R.string.anki_custom_handlebar).performClick()
        input(0).performTextReplacement("{furigana}")
        label(R.string.action_save).performClick()
        compose.runOnIdle {
            assertEquals("{bilingual-definition}", settings.selectedGlossaryFallback)
            assertEquals("{furigana}", settings.popupSelectionTextFallback)
        }
    }

    @Test fun closingHelpKeepsTheKeyboardHiddenAndTheTemplateCaretInPlace() {
        open("<b>{expression}</b>")
        val field = input(0)
        val caret = TextRange(3)
        val keyboard = EditorKeyboard(field)
        keyboard.dismissAfterTaskSwitch(caret)

        val hint = context.getString(R.string.anki_handle_expression_hint)
        compose.onNodeWithContentDescription(hint).performClick()
        compose.onNodeWithText(hint).assertIsDisplayed()
        back()
        compose.onNodeWithText(hint).assertDoesNotExist()
        keyboard.assertStaysHidden()
        assertEquals(caret, field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        keyboard.openByTouch()
    }

    @Test fun choosingAFormatKeepsTheSearchKeyboardHiddenAfterManualDismissal() {
        open("{reading}", ink = true)
        val keyboard = EditorKeyboard(input(1))
        keyboard.dismissAfterTaskSwitch()
        // Changing the draft also causes Compose to update the dialog window.
        label(R.string.action_clear).performClick()
        label(R.string.anki_glossary_style).performClick()
        label(R.string.anki_glossary_brief).performClick()
        label(R.string.anki_glossary_brief_description).assertDoesNotExist()
        keyboard.assertStaysHidden()
        keyboard.openByTouch()
    }

    private inner class EditorKeyboard(private val field: SemanticsNodeInteraction) {
        private val view = (field.fetchSemanticsNode().root as ViewRootForTest).view
        private fun visible() = compose.runOnIdle {
            ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }

        fun openByTouch() {
            field.performTouchInput { click() }
            compose.waitUntil(5_000) { visible() }
        }

        fun dismissAfterTaskSwitch(caret: TextRange? = null) {
            openByTouch()
            // A task snapshot taken with the IME open can outlive manual dismissal.
            val activity = compose.activity
            val task = activity.getSystemService(ActivityManager::class.java).appTasks.single {
                it.taskInfo?.baseActivity == activity.componentName
            }
            compose.runOnIdle { activity.moveTaskToBack(true) }
            compose.waitUntil(5_000) { activity.lifecycle.currentState == Lifecycle.State.CREATED }
            task.moveToFront()
            compose.waitUntil(5_000) { activity.lifecycle.currentState == Lifecycle.State.RESUMED }
            openByTouch()
            if (caret != null) field.performTextInputSelection(caret)
            back()
            compose.waitUntil(5_000) { !visible() }
            field.assertIsFocused()
        }

        fun assertStaysHidden() {
            field.assertIsFocused()
            compose.waitUntil(5_000) { compose.runOnIdle { view.hasWindowFocus() } }
            // Android may restore the IME asynchronously after the popup has disappeared.
            val start = SystemClock.uptimeMillis()
            compose.waitUntil(2_000) {
                assertFalse("Keyboard reopened after popup dismissal", visible())
                SystemClock.uptimeMillis() - start >= 500
            }
        }
    }

    @Test fun singleTokenIsReplacedThenAdditionalChoicesAreInsertedUntilSave() {
        open("{expression}")
        input(0).assertIsNotFocused()
        input(1).assertIsNotFocused()
        label(R.string.anki_handle_reading).performClick()
        label(R.string.advanced_audio).performScrollTo().performClick()
        compose.runOnIdle { assertNull(saved) }
        saveButton().performClick()
        compose.runOnIdle { assertEquals("{reading}{audio}", saved) }
    }

    @Test fun movingFocusToSearchPreservesASelectionInsideMarkup() {
        open("<b>{expression}</b>")
        input(0).performClick().performTextInputSelection(TextRange(3, 15))
        input(1).performClick().performTextInput("READING")
        label(R.string.anki_handle_reading).performScrollTo().performClick()
        saveButton().performClick()
        compose.runOnIdle { assertEquals("<b>{reading}</b>", saved) }
    }

    @Test fun movingTheCursorAndChangingFocusKeepTheSameResultsInPlaceUntilFiltering() {
        open("{book-cover}")
        input(0).performClick().performTextInputSelection(TextRange(2))
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("single-glossary-Test 40")
        val result = compose.onNodeWithText("Test 40")
        val top = result.assertIsDisplayed().getUnclippedBoundsInRoot().top

        input(0).assertIsFocused().performTextInputSelection(TextRange(5))
        assertEquals(top, result.assertIsDisplayed().getUnclippedBoundsInRoot().top)
        input(1).performClick()
        assertEquals(top, result.assertIsDisplayed().getUnclippedBoundsInRoot().top)
        input(0).performClick()
        assertEquals(top, result.assertIsDisplayed().getUnclippedBoundsInRoot().top)

        input(1).performTextInput("Test")
        compose.onNodeWithText("Test 0").assertIsDisplayed()
    }

    @Test fun selectedGlossaryHelpCanBeDismissedWithoutInsertingTheHandlebar() {
        open("{reading}")
        label(R.string.anki_handles_definitions).performClick()
        val hint = context.getString(R.string.anki_handle_selected_hint)
        compose.onNodeWithText(hint).assertDoesNotExist()
        compose.onNodeWithContentDescription(hint).performScrollTo().performClick()
        compose.onNodeWithText(hint).assertIsDisplayed()
        input(0).assertTextContains("{reading}")
        back()
        compose.onNodeWithText(hint).assertDoesNotExist()
        label(R.string.anki_handle_selected).performClick()
        saveButton().performClick()
        compose.runOnIdle { assertEquals("{selected-glossary}", saved) }
    }

    @Test fun formatMenuDescribesAllStylesAndSharesTheSelectionAcrossCategoriesInInkMode() {
        open("", ink = true)
        label(R.string.anki_template_empty_first).assertIsDisplayed()
        label(R.string.anki_glossary_style).performClick()
        GlossaryStyle.entries.forEach { label(it.description).assertIsDisplayed() }
        label(R.string.anki_glossary_brief).performClick()
        label(R.string.anki_handles_definitions).performClick()
        compose.onNodeWithText("{glossary-brief}").assertIsDisplayed()
        label(R.string.settings_dictionaries).performClick()
        label(R.string.anki_glossary_brief).assertIsDisplayed()
        input(1).performTextInput("jmdict")
        compose.onNodeWithText("JMdict").performScrollTo().performClick()
        saveButton().performClick()
        compose.runOnIdle { assertEquals("{single-glossary-JMdict-brief}", saved) }
    }

    @Test fun changingFormatOnlyAffectsFutureInsertionsAndLeavesOtherGroupsAlone() {
        open("Note {glossary} ")
        label(R.string.dictionary_type_term).performClick()
        label(R.string.anki_glossary_style).assertDoesNotExist()
        label(R.string.anki_handles_definitions).performClick()
        label(R.string.anki_glossary_style).performClick()
        label(R.string.anki_glossary_without_name).performClick()
        compose.onNodeWithText("{glossary-first-no-dictionary}").performScrollTo().performClick()
        saveButton().performClick()
        compose.runOnIdle { assertEquals("Note {glossary} {glossary-first-no-dictionary}", saved) }
    }

    @Test fun rawSuffixSearchInsertsTheDisplayedStyle() {
        open("{expression}")
        input(1).performTextInput("{selected-glossary-brief}")
        label(R.string.anki_glossary_style).assertDoesNotExist()
        label(R.string.anki_handle_selected).performScrollTo().performClick()
        saveButton().performClick()
        compose.runOnIdle { assertEquals("{selected-glossary-brief}", saved) }
    }

    @Test fun searchingByFormatNameOnlyOverridesTheFormatWhileSearching() {
        open("{expression}")
        label(R.string.anki_handles_definitions).performClick()
        input(1).performTextInput(context.getString(R.string.anki_glossary_without_name))
        label(R.string.anki_glossary_style).assertDoesNotExist()
        compose.onNodeWithText("{glossary-no-dictionary}").assertIsDisplayed()
        input(1).performTextClearance()
        label(R.string.anki_glossary_full).assertIsDisplayed()
        compose.onNodeWithText("{glossary}").assertIsDisplayed()
    }

    @Test fun filtersAloneDoNotRequireDiscardConfirmation() {
        open("Hoshi {document-title}")
        label(R.string.anki_handles_definitions).performClick()
        label(R.string.anki_glossary_style).performClick()
        label(R.string.anki_glossary_without_name).performClick()
        saveButton().assertIsNotEnabled()
        input(1).performTextInput("first")
        close()
        compose.runOnIdle { assertEquals(true, dismissed) }
    }

    @Test fun canKeepEditingOrDiscardTheDraftWithoutSaving() {
        open("{reading}")
        label(R.string.action_clear).performClick()
        close()
        label(R.string.action_cancel).performClick()
        label(R.string.anki_template_empty_first).assertIsDisplayed()
        close()
        label(R.string.action_discard).performClick()
        compose.runOnIdle {
            assertEquals(true, dismissed)
            assertNull(saved)
        }
    }
}
