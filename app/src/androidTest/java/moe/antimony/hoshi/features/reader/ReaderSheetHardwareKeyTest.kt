package moe.antimony.hoshi.features.reader

import android.view.KeyEvent
import android.view.Window
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderSheetHardwareKeyTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun modalWindowRoutesReaderKeysAndKeepsDeclinedAndTypingKeysInTheSheet() {
        val readerEvents = mutableListOf<KeyEvent>()
        val focusedKeys = mutableListOf<Int>()
        val requester = FocusRequester()
        lateinit var sheetWindow: Window
        val readerHandler: (KeyEvent) -> Boolean = { event ->
            readerEvents += event
            event.keyCode != KeyEvent.KEYCODE_PAGE_UP
        }
        compose.setContent {
            CompositionLocalProvider(LocalReaderHardwareKeyHandler provides readerHandler) {
                HoshiReaderTheme {
                    ReaderBottomPanel(readerSheetStyle(), onDismiss = {}) {
                        val window = (LocalView.current.parent as DialogWindowProvider).window
                        SideEffect { sheetWindow = window }
                        Box(
                            Modifier.size(48.dp).onPreviewKeyEvent {
                                focusedKeys += it.nativeKeyEvent.keyCode
                                true
                            }.focusRequester(requester).focusable(),
                        )
                    }
                }
            }
        }
        compose.runOnIdle {
            val callback = requireNotNull(sheetWindow.callback)
            val volumeDown = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN)
            val volumeUp = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN)
            val pageUp = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_UP)
            val letter = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A)
            val enter = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
            assertTrue(callback.dispatchKeyEvent(volumeDown))
            assertTrue(callback.dispatchKeyEvent(volumeUp))
            requester.requestFocus()
            assertTrue(callback.dispatchKeyEvent(pageUp))
            assertTrue(callback.dispatchKeyEvent(letter))
            assertTrue(callback.dispatchKeyEvent(enter))
            assertEquals(listOf(volumeDown, volumeUp, pageUp), readerEvents)
            assertEquals(listOf(pageUp.keyCode, letter.keyCode, enter.keyCode), focusedKeys)
        }
    }
}
