package moe.antimony.hoshi.features.audio

import android.graphics.Bitmap
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SectionTitle
import moe.antimony.hoshi.ui.ReorderableLazyColumn
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Renders the real database controls with a scratch ViewModel; never accesses installed settings. */
@RunWith(AndroidJUnit4::class)
class LocalAudioImportEntryDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun noDatabaseShowsImport() {
        withSettings(Actions(isExternal = false, hasDatabase = false)) { _, selections ->
            node(R.string.audio_import_android_db).assertIsDisplayed()
            screenshot("empty")
            node(R.string.audio_import_android_db).performTouchInput { click(percentOffset(.95f, .5f)) }
            compose.runOnIdle { assertEquals(1, selections()) }
        }
    }

    @Test fun privateCopyHidesImportUntilDeleted() = verifyRemoval(isExternal = false)

    @Test fun validLinkHidesImportUntilUnlinked() = verifyRemoval(isExternal = true)

    @Test fun deletingPreviousCopyLeavesTheActiveLinkIntact() {
        withSettings(Actions(isExternal = true, retainedCopy = true)) { model, _ ->
            icon(R.string.action_delete).performClick()
            node(R.string.audio_delete_previous_copy_title).assertIsDisplayed()
            node(R.string.action_cancel).performClick()
            node(R.string.audio_retained_private_database).assertIsDisplayed()
            icon(R.string.action_delete).performClick()
            node(R.string.action_delete).performClick()
            awaitIdle(model)
            node(R.string.audio_retained_private_database).assertDoesNotExist()
            icon(R.string.audio_unlink_database).assertIsDisplayed()
            assertNoImportEntry()
        }
    }

    @Test fun unavailableLinkUsesImportAndRecoveryHidesIt() {
        val actions = Actions(isExternal = true).apply { readFailure = IOException("所选文件不可用。") }
        withSettings(actions) { model, selections ->
            icon(R.string.audio_unlink_database).assertDoesNotExist()
            compose.onNodeWithText("android.db").assertDoesNotExist()
            node(R.string.audio_local_database_read_failed, substring = true).assertIsDisplayed()
            node(R.string.audio_import_android_db).assertIsDisplayed()
            screenshot("unavailable-link")
            node(R.string.audio_import_android_db).performClick()
            compose.runOnIdle { assertEquals(1, selections()) }

            actions.readFailure = null
            compose.runOnIdle { model.refresh() }
            awaitIdle(model)
            assertNoImportEntry()
            icon(R.string.audio_unlink_database).assertIsDisplayed()
            screenshot("recovered-link")
        }
    }

    @Test fun sourceSettingFailureDoesNotExposeImportForHealthyLink() {
        withSettings(Actions(isExternal = true)) { model, _ ->
            compose.runOnIdle { model.setSourceEnabled("nhk16", false) }
            awaitIdle(model)
            assertNoImportEntry()
            icon(R.string.audio_unlink_database).assertIsDisplayed()
            screenshot("source-save-failure")
        }
    }

    @Test fun draggingLocalSourcesSavesOneOrderForTheActiveDatabase() {
        val original = listOf("nhk16", "forvo")
        val reordered = listOf("forvo", "nhk16")
        val actions = Actions(isExternal = true, sourceOrder = original)
        withSettings(actions) { model, _ ->
            val list = compose.onNodeWithTag("local-audio-section")
            val origin = list.fetchSemanticsNode().boundsInRoot.topLeft
            val first = compose.onNodeWithText("nhk16")
            val second = compose.onNodeWithText("forvo")
            val start = first.fetchSemanticsNode().boundsInRoot.center - origin
            val target = second.fetchSemanticsNode().boundsInRoot.center - origin
            val handles = compose.onAllNodesWithContentDescription(context.getString(R.string.action_reorder), useUnmergedTree = true)
            assertEquals(2, handles.fetchSemanticsNodes().size)

            list.performTouchInput { down(start) }
            compose.waitUntil(3_000) { handles.fetchSemanticsNodes().size == 1 }
            compose.runOnIdle { assertTrue(actions.sourceOrderWrites.isEmpty()) }
            list.performTouchInput {
                moveTo(target)
                up()
            }
            awaitIdle(model)
            compose.runOnIdle {
                assertEquals(listOf(SourceOrderWrite("fixture", original, reordered)), actions.sourceOrderWrites)
                assertEquals(reordered, model.state.value.source.config?.sourceOrder)
            }
            assertTrue(second.fetchSemanticsNode().boundsInRoot.top < first.fetchSemanticsNode().boundsInRoot.top)
        }
    }

    private fun verifyRemoval(isExternal: Boolean) {
        withSettings(Actions(isExternal)) { model, selections ->
            assertNoImportEntry()
            screenshot(if (isExternal) "linked" else "copied")
            val action = if (isExternal) R.string.audio_unlink_database else R.string.action_delete
            val title = if (isExternal) R.string.audio_unlink_title else R.string.audio_delete_copy_title
            icon(action).performClick()
            compose.onNodeWithText(context.getString(title, "android.db")).assertIsDisplayed()
            if (isExternal) node(R.string.audio_unlink_message).assertIsDisplayed()
            node(R.string.action_cancel).performClick()
            assertNoImportEntry()
            icon(action).performClick()
            node(action).performClick()
            awaitIdle(model)
            node(R.string.audio_import_android_db).assertIsDisplayed()
            screenshot(if (isExternal) "after-unlink" else "after-delete")
            node(R.string.audio_import_android_db).performClick()
            compose.runOnIdle { assertEquals(1, selections()) }
        }
    }

    private fun withSettings(actions: Actions, check: (LocalAudioSettingsViewModel, () -> Int) -> Unit) {
        val model = LocalAudioSettingsViewModel(actions)
        var selections = 0
        try {
            compose.setContent {
                val state by model.state.collectAsState()
                HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                    val sources = localAudioSourceGroup(state, model::setSourceOrder, model::setSourceEnabled)
                    ReorderableLazyColumn(
                        groups = listOfNotNull(sources),
                        modifier = Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp),
                        listModifier = Modifier.testTag("local-audio-section"),
                    ) { reorder ->
                        item {
                            SectionTitle(context.getString(R.string.audio_local_audio))
                            SettingsGroup {
                                if (state.database is SettingsLoadState.Loaded) {
                                    LocalAudioDatabaseSettings(
                                        database = state.databaseInfo, state = state,
                                        onSelect = { selections++ }, onDelete = model::deleteDatabase,
                                        onDeleteRetainedCopy = model::deleteRetainedPrivateDatabase,
                                    )
                                }
                            }
                        }
                        if (sources != null) with(reorder) { reorderableItems(sources) }
                    }
                }
            }
            awaitIdle(model)
            check(model) { selections }
        } finally {
            runBlocking { model.viewModelScope.coroutineContext.job.cancelAndJoin() }
        }
    }

    private fun awaitIdle(model: LocalAudioSettingsViewModel) {
        compose.waitUntil(5_000) { !model.state.value.isBusy }
        compose.waitForIdle()
    }

    private fun assertNoImportEntry() {
        node(R.string.audio_import_android_db).assertDoesNotExist()
        node(R.string.action_import).assertDoesNotExist()
    }

    private fun screenshot(name: String) {
        val bitmap = compose.onNodeWithTag("local-audio-section").captureToImage().asAndroidBitmap()
        context.cacheDir.resolve("local-audio-entry-$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun icon(resource: Int) = compose.onNodeWithContentDescription(context.getString(resource))

    private fun node(resource: Int, substring: Boolean = false) = compose.onNodeWithText(context.getString(resource), substring = substring)

    private data class SourceOrderWrite(val generation: String, val original: List<String>, val reordered: List<String>)

    private class Actions(
        isExternal: Boolean,
        hasDatabase: Boolean = true,
        private var retainedCopy: Boolean = false,
        sourceOrder: List<String> = listOf("nhk16"),
    ) : LocalAudioSettingsActions {
        private var database: LocalAudioDatabaseInfo? = LocalAudioDatabaseInfo("android.db", 6218461184, isExternal, "fixture").takeIf { hasDatabase }
        private var config = LocalAudioSourceConfig(sourceOrder = sourceOrder)
        val sourceOrderWrites = mutableListOf<SourceOrderWrite>()
        var readFailure: IOException? = null
        override suspend fun databaseInfo() = database
        override suspend fun ensureSourceConfig(): LocalAudioSourceConfig {
            readFailure?.let { throw it }
            return config
        }
        override suspend fun hasRetainedPrivateDatabase() = retainedCopy
        override suspend fun deleteDatabase() { database = null }
        override suspend fun deleteRetainedPrivateDatabase() { retainedCopy = false }
        override suspend fun importDatabase(uri: Uri, mode: LocalAudioImportMode, onProgress: (LocalAudioImportProgress) -> Unit) =
            error("No document picker in this fixture")
        override suspend fun updateSourceOrder(
            generation: String,
            expectedOrder: List<String>,
            sourceOrder: List<String>,
        ): LocalAudioSourceConfig {
            sourceOrderWrites += SourceOrderWrite(generation, expectedOrder, sourceOrder)
            config = config.copy(sourceOrder = sourceOrder)
            return config
        }
        override suspend fun updateSourceEnabled(source: String, enabled: Boolean): LocalAudioSourceConfig =
            throw IOException("暂时无法保存设置。")
    }
}
