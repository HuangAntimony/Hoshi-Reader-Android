package moe.antimony.hoshi.features.reader

import android.content.Context
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.ui.HoshiTabRow
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderAppearanceSelectionTest {
    @get:Rule val composeRule = createComposeRule()
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun lightSheetSelections() = checkSelections(sheet = true, dark = false, eInk = false)
    @Test fun darkSettingsSelections() = checkSelections(sheet = false, dark = true, eInk = false)
    @Test fun lightEInkSettingsSelections() = checkSelections(sheet = false, dark = false, eInk = true)
    @Test fun darkEInkSheetSelections() = checkSelections(sheet = true, dark = true, eInk = true)

    @Test fun overflowingTabsAcceptSuccessiveTapsDuringIndicatorAnimation() {
        val labels = listOf("Text", "Layout", "Progress", "Display", "Popup")
        val selected = mutableStateOf(0)
        composeRule.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = false) {
                HoshiTabRow(labels, selected.value, { selected.value = it }, Modifier.width(230.dp))
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.onNodeWithText("Progress").performTouchInput { click() }
            composeRule.mainClock.advanceTimeBy(64)
            composeRule.onNodeWithText("Progress").assertIsSelected()
            composeRule.onNodeWithText("Layout").performTouchInput { click() }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithText("Layout").assertIsSelected()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    private fun checkSelections(sheet: Boolean, dark: Boolean, eInk: Boolean) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val fontManager = ReaderFontManager(temporaryFolder.root, scope, Dispatchers.IO)
        val model = ReaderAppearanceViewModel(
            fontManager,
            ReaderFontDownloaderFactory(HttpReaderFontRemoteDataSource(), Dispatchers.IO),
            Dispatchers.IO,
        )
        val modelStore = ViewModelStore().apply { put("appearance", model) }
        val settings = mutableStateOf(ReaderSettings(
            eInkMode = eInk,
            verticalWriting = true,
            furiganaMode = FuriganaMode.Toggle,
            paragraphMode = true,
            showProgress = true,
            alwaysShowProgress = false,
            showProgressTop = true,
        ))
        val playback = SettingsLoadState.Loaded(SasayakiSettings())
        val update: ((ReaderSettings) -> ReaderSettings) -> Unit = { settings.value = it(settings.value) }
        try {
            composeRule.setContent {
                HoshiReaderTheme(darkTheme = dark, eInkMode = eInk) {
                    if (sheet) {
                        ReaderAppearanceSheet(
                            settings = settings.value,
                            onSettingsChange = update,
                            sasayakiSettings = playback,
                            onRetrySasayakiSettings = {},
                            onSasayakiSettingsChange = {},
                            fontManager = fontManager,
                            onDismiss = {},
                            viewModel = model,
                        )
                    } else {
                        ReaderAppearanceScreen(
                            settings = SettingsLoadState.Loaded(settings.value),
                            onRetrySettings = {},
                            profileName = "Selection test",
                            onSettingsChange = update,
                            sasayakiSettings = playback,
                            onRetrySasayakiSettings = {},
                            onSasayakiSettingsChange = {},
                            fontManager = fontManager,
                            onClose = {},
                            viewModel = model,
                        )
                    }
                }
            }
            val context = ApplicationProvider.getApplicationContext<Context>()
            fun node(label: Int) = composeRule.onNodeWithText(context.getString(label))
            fun selectTab(label: Int) {
                node(label).performScrollTo().performClick().assertIsSelected()
            }

            val pages = composeRule.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange),
            )
            // Use the real five-tab pager, including labels clipped on narrow screens.
            val range = pages.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange]
            composeRule.mainClock.autoAdvance = false
            try {
                fun tap(label: Int) {
                    node(label).performSemanticsAction(SemanticsActions.OnClick)
                    composeRule.mainClock.advanceTimeBy(64)
                    node(label).assertIsSelected()
                }
                tap(R.string.reader_appearance_popup)
                assertEquals(range.maxValue(), range.value(), 1f)
                tap(R.string.reader_appearance_text)
                assertEquals(0f, range.value(), 1f)
                tap(R.string.reader_appearance_layout)
                val layoutOffset = range.maxValue() / 4f
                if (eInk) assertEquals(layoutOffset, range.value(), 1f)
                else assertTrue(range.value() > 0f && range.value() < layoutOffset)
                tap(R.string.reader_appearance_popup)
                assertEquals(range.maxValue(), range.value(), 1f)
                tap(R.string.reader_appearance_text)
            } finally {
                composeRule.mainClock.autoAdvance = true
            }
            composeRule.waitForIdle()
            pages.performTouchInput { swipe(Offset(width * .85f, 4.dp.toPx()), Offset(width * .15f, 4.dp.toPx())) }
            node(R.string.reader_appearance_layout).assertIsSelected()
            pages.performTouchInput { swipe(Offset(width * .15f, 4.dp.toPx()), Offset(width * .85f, 4.dp.toPx())) }
            node(R.string.reader_appearance_text).assertIsSelected()

            node(R.string.reader_appearance_vertical).performScrollTo().assertIsOn()
            node(R.string.reader_appearance_horizontal).performClick().assertIsOn()
            node(R.string.reader_appearance_vertical).assertIsOff()
            node(FuriganaMode.Toggle.labelResId).performScrollTo().assertIsDisplayed()
            node(FuriganaMode.Dimmed.labelResId).assertDoesNotExist()
            node(R.string.reader_appearance_hide_furigana).performClick()
            node(FuriganaMode.Dimmed.labelResId).performClick()
            node(FuriganaMode.Toggle.labelResId).assertDoesNotExist()
            node(FuriganaMode.Dimmed.labelResId).assertIsDisplayed()
            composeRule.runOnIdle {
                assertFalse(settings.value.verticalWriting)
                assertEquals(FuriganaMode.Dimmed, settings.value.furiganaMode)
            }

            // A short viewport can precompose the font group without placing it.
            val settingsList = composeRule.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
            )
            settingsList.performScrollToNode(hasText(context.getString(R.string.reader_appearance_font)))
            val font = node(R.string.reader_appearance_font).assertIsDisplayed().getUnclippedBoundsInRoot()
            val variant = node(R.string.reader_appearance_font_variant).performScrollTo().getUnclippedBoundsInRoot()
            val importFont = node(R.string.reader_appearance_import_font)
                .performScrollTo().assertHasClickAction().getUnclippedBoundsInRoot()
            val page = pages.getUnclippedBoundsInRoot()
            assertEquals(16f, (font.left - page.left).value, 0.5f)
            assertEquals(16f, (page.right - font.right).value, 0.5f)
            assertEquals(font.left, importFont.left)
            assertEquals(font.right, importFont.right)
            assertEquals(variant.left, importFont.left)
            assertEquals(variant.right, importFont.right)

            node(R.string.reader_appearance_font_system_sans_serif).assertDoesNotExist()
            node(R.string.reader_appearance_font).performScrollTo().performClick()
            node(R.string.reader_appearance_font_system_sans_serif).performScrollTo().performClick()
            composeRule.waitUntil(5_000) {
                settings.value.selectedFontFamilyId == ReaderFontManager.systemGothicFamilyId
            }
            node(R.string.reader_appearance_font_system_sans_serif).performScrollTo().assertIsDisplayed()

            selectTab(R.string.reader_appearance_layout)
            node(R.string.reader_appearance_paginated).performScrollTo().assertIsOn()
            val disableSwipes = node(R.string.reader_disable_page_swipes)
            disableSwipes.performScrollTo().assertIsOff().performClick().assertIsOn()
            composeRule.runOnIdle { assertTrue(settings.value.disablePageSwipes) }
            node(R.string.reader_page_turn_animation).assertDoesNotExist()
            val centerText = node(R.string.reader_paragraph_center_text)
            centerText.performScrollTo().assertIsOn().performClick().assertIsOff()
            composeRule.runOnIdle { assertFalse(settings.value.centerText) }
            node(R.string.reader_paragraph_mode).performScrollTo().performClick().assertIsOff()
            centerText.assertDoesNotExist()
            if (eInk) {
                node(R.string.reader_page_turn_animation).assertDoesNotExist()
            } else {
                node(R.string.reader_page_turn_curl).performScrollTo().assertIsOn()
                composeRule.onNode(
                    hasText(context.getString(R.string.reader_page_turn_off)) and
                        hasAnySibling(hasText(context.getString(R.string.reader_page_turn_curl))),
                ).performClick().assertIsOn()
                composeRule.runOnIdle { assertEquals(ReaderPageTurnAnimation.Off, settings.value.pageTurnAnimation) }
                node(R.string.reader_page_turn_card).performClick().assertIsOn()
                composeRule.runOnIdle { assertEquals(ReaderPageTurnAnimation.Card, settings.value.pageTurnAnimation) }
            }
            node(R.string.reader_appearance_continuous).performScrollTo().performClick().assertIsOn()
            composeRule.runOnIdle { assertEquals(ReaderViewMode.Continuous, settings.value.viewMode) }
            node(R.string.reader_page_turn_animation).assertDoesNotExist()
            disableSwipes.assertDoesNotExist()
            node(R.string.reader_appearance_paginated).performClick()
            disableSwipes.performScrollTo().assertIsOn().performClick().assertIsOff()
            composeRule.runOnIdle { assertFalse(settings.value.disablePageSwipes) }
            if (!eInk) node(R.string.reader_page_turn_card).performScrollTo().assertIsOn()
            node(R.string.reader_paragraph_mode).performScrollTo().performClick().assertIsOn()
            centerText.performScrollTo().assertIsOff().performClick().assertIsOn()

            selectTab(R.string.reader_appearance_progress)
            node(R.string.reader_appearance_progress_top).performScrollTo().assertIsOn()
            node(R.string.reader_appearance_progress_bottom).performClick().assertIsOn()
            composeRule.runOnIdle { assertFalse(settings.value.showProgressTop) }

            val scrubber = node(R.string.reader_appearance_show_progress_scrubber)
            scrubber.performScrollTo().assertIsOn().performClick().assertIsOff()
            composeRule.runOnIdle { assertFalse(settings.value.showProgressScrubber) }
            scrubber.performClick().assertIsOn()
            composeRule.runOnIdle { assertTrue(settings.value.showProgressScrubber) }

            selectTab(R.string.reader_appearance_display)
            node(R.string.reader_appearance_show_title).performScrollTo().performClick().assertIsOff()
            composeRule.runOnIdle { assertFalse(settings.value.showTitle) }

            selectTab(R.string.reader_appearance_popup)
            node(R.string.reader_appearance_full_width).performScrollTo().performClick().assertIsOn()
            composeRule.runOnIdle { assertTrue(settings.value.popupFullWidth) }

            selectTab(R.string.reader_appearance_text)
            node(R.string.reader_appearance_horizontal).performScrollTo().assertIsOn()
        } finally {
            composeRule.runOnIdle { modelStore.clear() }
            scope.cancel()
        }
    }
}
