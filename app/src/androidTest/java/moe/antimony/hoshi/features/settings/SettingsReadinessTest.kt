package moe.antimony.hoshi.features.settings

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.LoadingIndicatorDelayMillis
import moe.antimony.hoshi.features.bookshelf.MainShellLayoutSpec
import moe.antimony.hoshi.features.bookshelf.SettingsTab
import moe.antimony.hoshi.features.dictionary.DictionarySettingsNavigation
import moe.antimony.hoshi.features.reader.HttpReaderFontRemoteDataSource
import moe.antimony.hoshi.features.reader.ReaderAppearanceScreen
import moe.antimony.hoshi.features.reader.ReaderAppearanceSheet
import moe.antimony.hoshi.features.reader.ReaderAppearanceViewModel
import moe.antimony.hoshi.features.reader.ReaderFontDownloaderFactory
import moe.antimony.hoshi.features.reader.ReaderFontManager
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.navigation.AppRoute
import moe.antimony.hoshi.navigation.SettingsDetailSection
import moe.antimony.hoshi.navigation.RetainedRootNavDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Delayed in-memory settings only; does not read/write installed app preferences. */
@RunWith(AndroidJUnit4::class)
class SettingsReadinessTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()

    @Test fun backRestoresScrolledMenuOnTheFirstFrame() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val open = mutableStateOf(false)
        val menu = NavEntry<NavKey>(AppRoute.SettingsRoute) {
            SettingsTab(onDestination = { open.value = true }, layoutSpec = MainShellLayoutSpec.forWidthDp(360))
        }
        val detail = NavEntry<NavKey>(AppRoute.SettingsDetailRoute(SettingsDetailSection.About)) {
            StaticSettingsDetailScaffold("Detail", { open.value = false }) {}
        }
        lateinit var back: () -> Unit
        compose.setContent {
            val dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            back = dispatcher::onBackPressed
            MaterialTheme {
                Box(Modifier.requiredSize(360.dp, 380.dp)) {
                    RetainedRootNavDisplay(true, if (open.value) listOf(menu, detail) else listOf(menu)) { open.value = false }
                }
            }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        val about = compose.onNodeWithText(context.getString(R.string.settings_about))
        val before = about.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        about.performClick()
        compose.onNodeWithText("Detail").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { back() }
            compose.mainClock.advanceTimeByFrame()
            assertEquals(before, about.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun quickLoadKeepsMenuUntilControlsAreReady() = checkPageChange(nested = false, slow = false)

    @Test fun dictionaryStackKeepsMenuUntilControlsAreReady() = checkPageChange(nested = true, slow = false)

    @Test fun slowLoadReplacesMenuWithTitleAndIndicatorTogether() = checkPageChange(nested = false, slow = true)

    @Test fun backWhileLoadingCancelsPendingDictionaryPage() =
        checkPageChange(nested = true, slow = false, cancel = true)

    private fun checkPageChange(nested: Boolean, slow: Boolean, cancel: Boolean = false) {
        val loading = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
        val state = mutableStateOf<SettingsLoadState<String>>(SettingsLoadState.Loading)
        val open = mutableStateOf(false)
        lateinit var back: () -> Unit
        compose.setContent {
            MaterialTheme {
                val dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                back = dispatcher::onBackPressed
                val menu = remember {
                    NavEntry<NavKey>(AppRoute.SettingsRoute) {
                        Box(Modifier.fillMaxSize().background(Color.Green)) { Text("Menu") }
                    }
                }
                val detail = remember {
                    NavEntry<NavKey>(AppRoute.SettingsDetailRoute(SettingsDetailSection.Dictionaries)) {
                        val body: @Composable () -> Unit = {
                            SettingsDetailScaffold(state = state.value, title = "Fixture", onClose = { open.value = false }) { _, value ->
                                Text(value)
                            }
                        }
                        if (nested) DictionarySettingsNavigation({ open.value = false }) { _, _, _ -> body() }
                        else body()
                    }
                }
                RetainedRootNavDisplay(true, if (open.value) listOf(menu, detail) else listOf(menu)) { open.value = false }
            }
        }
        val original = compose.onRoot().captureToImage().asAndroidBitmap()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { open.value = true }
            compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis / 2L)
            compose.onNodeWithText("Fixture").assertDoesNotExist()
            loading.assertDoesNotExist()
            assertTrue("Menu disappeared before content arrived", original.sameAs(compose.onRoot().captureToImage().asAndroidBitmap()))
            if (cancel) {
                compose.runOnUiThread { back() }
                compose.mainClock.advanceTimeByFrame()
                compose.runOnUiThread { state.value = SettingsLoadState.Loaded("Ready") }
                compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis * 2L)
                compose.onNodeWithText("Ready").assertDoesNotExist()
                compose.onNodeWithText("Menu").assertExists()
                return
            }
            if (slow) {
                compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis.toLong())
                compose.onNodeWithText("Fixture").assertExists()
                loading.assertExists()
            }
            compose.runOnUiThread { state.value = SettingsLoadState.Loaded("Ready") }
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText("Fixture").assertExists()
            compose.onNodeWithText("Ready").assertExists()
            loading.assertDoesNotExist()
            compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis.toLong())
            compose.onNodeWithText("Menu").assertExists().assertIsNotDisplayed()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun appearanceScreenWaitsForBothReaderAndPlaybackPreferences() = delayedAppearanceInputs(sheet = false)

    @Test fun appearanceSheetWaitsForPlaybackPreferences() = delayedAppearanceInputs(sheet = true)

    private fun delayedAppearanceInputs(sheet: Boolean) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val fonts = ReaderFontManager(temporary.root, scope, Dispatchers.IO)
        val model = ReaderAppearanceViewModel(fonts, ReaderFontDownloaderFactory(HttpReaderFontRemoteDataSource(), Dispatchers.IO), Dispatchers.IO)
        val models = ViewModelStore().apply { put("fixture", model) }
        val reader = mutableStateOf<SettingsLoadState<ReaderSettings>>(SettingsLoadState.Loading)
        val playback = mutableStateOf<SettingsLoadState<SasayakiSettings>>(SettingsLoadState.Loading)
        val savedReader = ReaderSettings(verticalWriting = true)
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.reader_appearance_vertical)
        try {
            compose.setContent {
                MaterialTheme {
                    if (sheet) {
                        ReaderAppearanceSheet(savedReader, onSettingsChange = {},
                            sasayakiSettings = playback.value, onRetrySasayakiSettings = {}, onSasayakiSettingsChange = {},
                            fontManager = fonts, onDismiss = {}, viewModel = model)
                    } else {
                        ReaderAppearanceScreen(reader.value, onRetrySettings = {}, profileName = "Fixture", onSettingsChange = {},
                            sasayakiSettings = playback.value, onRetrySasayakiSettings = {}, onSasayakiSettingsChange = {},
                            fontManager = fonts, onClose = {}, viewModel = model)
                    }
                }
            }
            compose.onNodeWithText(label).assertDoesNotExist()
            compose.runOnIdle { reader.value = SettingsLoadState.Loaded(savedReader) }
            compose.onNodeWithText(label).assertDoesNotExist()
            compose.runOnIdle { playback.value = SettingsLoadState.Loaded(SasayakiSettings(showReaderToggle = false)) }
            compose.onNodeWithText(label).assertExists()
        } finally {
            compose.runOnUiThread { models.clear() }
            scope.cancel()
        }
    }

    @Test
    fun enteringAndReenteringNeverShowsDefaultSwitchBeforeStorageResponds() {
        val stored = MutableSharedFlow<Boolean>()
        val visible = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (visible.value) {
                    val loader = stored.rememberSettingsLoader()
                    SettingsDetailScaffold(state = loader.state, title = "Settings fixture", onClose = {}, onRetry = loader.retry) { _, saved ->
                        Switch(saved, {}, Modifier.testTag("saved-switch"))
                    }
                }
            }
        }
        compose.onNodeWithTag("saved-switch").assertDoesNotExist()
        runBlocking { stored.emit(true) }
        compose.onNodeWithTag("saved-switch").assertIsOn()
        runBlocking { stored.emit(false) }
        compose.onNodeWithTag("saved-switch").assertIsOff()
        compose.runOnIdle { visible.value = false }
        compose.runOnIdle { visible.value = true }
        compose.onNodeWithTag("saved-switch").assertDoesNotExist()
        runBlocking { stored.emit(true) }
        compose.onNodeWithTag("saved-switch").assertIsOn()
    }

    @Test
    fun replacingProfileSourceHidesOldProfileUntilNewSettingsArrive() {
        val first = MutableSharedFlow<Boolean>()
        val next = MutableSharedFlow<Boolean>()
        val source = mutableStateOf<Flow<Boolean>>(first)
        compose.setContent {
            MaterialTheme {
                val loader = source.value.rememberSettingsLoader()
                SettingsContent(loader.state, onRetry = loader.retry) { saved ->
                    Switch(saved, {}, Modifier.testTag("profile-switch"))
                }
            }
        }
        runBlocking { first.emit(true) }
        compose.onNodeWithTag("profile-switch").assertIsOn()
        compose.runOnIdle { source.value = next }
        compose.onNodeWithTag("profile-switch").assertDoesNotExist()
        runBlocking { first.emit(true) }
        compose.onNodeWithTag("profile-switch").assertDoesNotExist()
        runBlocking { next.emit(false) }
        compose.onNodeWithTag("profile-switch").assertIsOff()
    }

    @Test
    fun failedStorageReadShowsLocalizedRetryAndThenActualValue() {
        var unavailable = true
        val source = flow {
            if (unavailable) error("fixture storage failure")
            emit(true)
        }
        compose.setContent {
            MaterialTheme {
                val loader = source.rememberSettingsLoader()
                SettingsContent(loader.state, onRetry = loader.retry) { saved ->
                    Switch(saved, {}, Modifier.testTag("retry-switch"))
                }
            }
        }
        compose.onNodeWithTag("retry-switch").assertDoesNotExist()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.settings_load_failed) + "\nfixture storage failure").assertExists()
        compose.runOnIdle { unavailable = false }
        compose.onNodeWithText(context.getString(R.string.settings_retry)).performClick()
        compose.onNodeWithTag("retry-switch").assertIsOn()
    }

    @Test
    fun successfullyLoadedNullIsContentRatherThanLoading() {
        compose.setContent {
            SettingsContent(SettingsLoadState.Loaded<String?>(null)) { value ->
                if (value == null) Text("No record", Modifier.testTag("empty-record"))
            }
        }
        compose.onNodeWithTag("empty-record").assertExists()
    }
}
