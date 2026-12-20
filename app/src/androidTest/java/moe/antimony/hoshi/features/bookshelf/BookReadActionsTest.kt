package moe.antimony.hoshi.features.bookshelf

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.attribute.FileTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookEpubFile
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.assertDialogDimming
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.SettingsLoader
import moe.antimony.hoshi.features.sync.SyncDirection
import moe.antimony.hoshi.features.sync.SyncMode
import moe.antimony.hoshi.features.sync.SyncProvider
import moe.antimony.hoshi.features.sync.Timestamped
import moe.antimony.hoshi.features.sync.SyncSettings
import moe.antimony.hoshi.profiles.HoshiProfile
import moe.antimony.hoshi.profiles.ProfileState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** In-memory UI only; never opens the installed library or changes preferences. */
@RunWith(AndroidJUnit4::class)
class BookReadActionsTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var entry by mutableStateOf(BookEntry(File("fixture"), BookMetadata("fixture", "Fixture book", lastAccess = 0.0)))
    private var readingState by mutableStateOf(BookReadingState())
    private var expanded by mutableStateOf(true)
    private var unreadCandidate by mutableStateOf<BookEntry?>(null)
    private var confirmed = 0
    private var markedRead = 0
    private val moved = mutableListOf<String?>()
    private val assigned = mutableListOf<String?>()
    private var exported = 0

    @Test fun singleAndBulkDeletionKeepCancelAndDeleteOnTheSameLine() = checkBookDeletion(ink = false)

    @Test fun singleAndBulkDeletionLeaveTheInkBackgroundUndimmed() = checkBookDeletion(ink = true)

    private fun checkBookDeletion(ink: Boolean) {
        var count by mutableStateOf(1)
        var dismissed = 0
        compose.setContent {
            HoshiReaderTheme(eInkMode = ink) {
                BookDeletionDialog(
                    title = if (count == 1) context.getString(R.string.bookshelf_delete_book_title_format, "Fixture")
                        else context.resources.getQuantityString(R.plurals.bookshelf_bulk_delete_title, count, count),
                    sync = SettingsLoader(SettingsLoadState.Loaded(SyncSettings(enabled = false))) {},
                    localCount = count, totalCount = count,
                    onDeleteLocal = { error("Unexpected local deletion") },
                    onDelete = { error("Unexpected deletion") },
                    onDismiss = { dismissed++ },
                )
            }
        }
        for (size in 1..2) {
            compose.runOnIdle { count = size }
            val cancel = compose.onNodeWithText(context.getString(R.string.action_cancel))
            val delete = compose.onNodeWithText(context.getString(R.string.action_delete))
            cancel.assertDialogDimming(eInkMode = ink)
            assertEquals(cancel.fetchSemanticsNode().boundsInRoot.center.y, delete.fetchSemanticsNode().boundsInRoot.center.y, 1f)
            cancel.performClick()
        }
        compose.runOnIdle { assertEquals(2, dismissed) }
    }

    @Test fun deletionWaitsForConfirmedSyncSettingsAndAllowsRetry() {
        var state by mutableStateOf<SettingsLoadState<SyncSettings>>(SettingsLoadState.Loading)
        compose.setContent {
            HoshiReaderTheme {
                BookDeletionDialog(
                    title = "Fixture",
                    sync = SettingsLoader(state) { state = SettingsLoadState.Loading },
                    localCount = 1, totalCount = 1,
                    onDeleteLocal = { error("Unexpected local deletion") },
                    onDelete = { error("Unexpected deletion") },
                    onDismiss = {},
                )
            }
        }
        val delete = compose.onNodeWithText(context.getString(R.string.action_delete))
        val all = compose.onNodeWithText(context.getString(R.string.sync_delete_everywhere))
        val local = compose.onNodeWithText(context.getString(R.string.sync_delete_local))
        delete.assertDoesNotExist()
        all.assertDoesNotExist()
        local.assertDoesNotExist()
        compose.runOnIdle { state = SettingsLoadState.Failed(UiText.Literal("Unavailable")) }
        delete.assertDoesNotExist()
        all.assertDoesNotExist()
        local.assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.settings_retry)).performClick()
        compose.runOnIdle {
            assertEquals(SettingsLoadState.Loading, state)
            state = SettingsLoadState.Loaded(SyncSettings(enabled = true, provider = SyncProvider.Gdrive))
        }
        delete.assertDoesNotExist()
        all.assertIsDisplayed()
        local.assertIsDisplayed()
    }

    @Test fun synchronizedDeletionKeepsLocalAndEverywhereActionsSeparate() {
        var localCount by mutableStateOf(1)
        var totalCount by mutableStateOf(1)
        val actions = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                BookDeletionDialog(
                    title = "Fixture",
                    sync = SettingsLoader(SettingsLoadState.Loaded(SyncSettings(enabled = true, provider = SyncProvider.Gdrive))) {},
                    localCount = localCount, totalCount = totalCount,
                    onDeleteLocal = { actions += "local" }, onDelete = { actions += "all" }, onDismiss = { actions += "dismiss" },
                )
            }
        }
        val local = compose.onNodeWithText(context.getString(R.string.sync_delete_local))
        local.assertIsDisplayed().assertDialogDimming(eInkMode = true)
        compose.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        compose.runOnIdle { assertEquals(listOf("dismiss"), actions) }
        compose.runOnIdle { totalCount = 2 }
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.bookshelf_bulk_delete_local, 1, 1)).performClick()
        compose.runOnIdle { localCount = 2 }
        local.performClick()
        compose.runOnIdle { localCount = 0 }
        local.assertDoesNotExist()
        val everywhere = compose.onNodeWithText(context.getString(R.string.sync_delete_everywhere))
        everywhere.assertDialogDimming(eInkMode = true)
        everywhere.performClick()
        compose.runOnIdle {
            assertEquals(listOf("dismiss", "dismiss", "local", "dismiss", "local", "dismiss", "all"), actions)
        }
    }

    @Test fun menuUsesStoredCapabilitiesForLocalAndCloudBooks() {
        setContent()
        assertMainMenu()
        val mark = compose.onNodeWithText(context.getString(R.string.bookshelf_mark))
        mark.performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_read)).assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        assertMainMenu()
        mark.performClick()
        val cases = listOf(
            null to BookReadingState(0.0, true, false),
            "book.epub" to BookReadingState(0.5, false, true),
            null to BookReadingState(0.0, false, true),
            null to BookReadingState(),
        )
        for ((epub, state) in cases) {
            compose.runOnIdle { entry = entry.copy(metadata = entry.metadata.copy(epub = epub)); readingState = state }
            val read = compose.onNodeWithText(context.getString(R.string.bookshelf_read))
            val unread = compose.onNodeWithText(context.getString(R.string.bookshelf_unread))
            if (state.canMarkRead) read.assertIsEnabled() else read.assertIsNotEnabled()
            if (state.canMarkUnread) unread.assertIsEnabled() else unread.assertIsNotEnabled()
        }
        compose.runOnIdle { readingState = BookReadingState(canMarkRead = true) }
        compose.onNodeWithText(context.getString(R.string.bookshelf_read)).performClick()
        compose.runOnIdle { assertEquals(1, markedRead); expanded = true }
        assertMainMenu()
    }

    @Test fun singleSeriesEditorShowsTheAliasAndSavesVolumeIndependently() {
        entry = entry.copy(metadata = entry.metadata.copy(title = "作品 第1巻", author = "著者", seriesVolumeOverride = "9"))
        val second = BookEntry(File("second"), BookMetadata("second", "作品 第2巻", lastAccess = 0.0, author = "著者"))
        val original = resolveBookSeries(listOf(entry, second))
        val key = original.groups.single().key
        var library by mutableStateOf(SeriesLibrary(names = mapOf(key to "B"))
            .assignBooks(setOf(entry.metadata.seriesMembershipKey), SeriesChoice.Existing(key), original))
        val seriesWrites = mutableListOf<SeriesChoice>()
        val volumeWrites = mutableListOf<String?>()
        lateinit var finishVolumeWrite: (Boolean) -> Unit
        compose.setContent {
            val books = listOf(entry, second)
            val catalog = resolveBookSeries(books, library)
            MaterialTheme {
                BookSeriesEditDialog(entry, catalog, library, ContentLanguageProfile.Japanese, onSetSeries = { choice ->
                    seriesWrites += choice
                    library = library.assignBooks(setOf(entry.metadata.seriesMembershipKey), choice, catalog)
                }, onSaveVolume = { volume, done ->
                    finishVolumeWrite = { success ->
                        if (success) {
                            volumeWrites += volume
                            entry = entry.copy(metadata = entry.metadata.copy(seriesVolumeOverride = volume))
                        }
                        done(success)
                    }
                }, onDismiss = {})
            }
        }
        val volume = compose.onNodeWithText(context.getString(R.string.bookshelf_series_volume))
        val save = compose.onNodeWithText(context.getString(R.string.action_save))
        compose.onNodeWithText("B").assertIsDisplayed()
        volume.performClick()
        volume.performTextClearance()
        compose.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        compose.onNodeWithText("9").assertIsDisplayed()
        volume.performClick()
        volume.performTextReplacement("12")
        save.performClick()
        save.assertIsNotEnabled()
        compose.runOnIdle { finishVolumeWrite(false) }
        save.assertIsEnabled()
        compose.onNodeWithText("12").assertIsDisplayed()
        save.performClick()
        compose.runOnIdle { finishVolumeWrite(true) }
        compose.onNodeWithText("12").assertIsDisplayed()
        volume.performClick()
        volume.performTextClearance()
        save.performClick()
        compose.runOnIdle { finishVolumeWrite(true) }
        compose.onNodeWithText(context.getString(R.string.none)).assertIsDisplayed()
        compose.onNodeWithText("B").performClick()
        compose.onNodeWithText("B").assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.bookshelf_series_auto_recognize)).performClick()
        compose.runOnIdle {
            assertEquals(listOf("12", ""), volumeWrites)
            assertEquals(listOf(SeriesChoice.Automatic), seriesWrites)
        }
        compose.onNodeWithText(context.getString(R.string.bookshelf_series_inferred, "B")).assertIsDisplayed()
        volume.performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_series_automatic)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("1").fetchSemanticsNodes().isNotEmpty() }
        save.performClick()
        compose.runOnIdle { finishVolumeWrite(true) }
        compose.onNodeWithText(context.getString(R.string.bookshelf_series_inferred, "1")).assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("12", "", null), volumeWrites) }
    }

    @Test fun mixedSelectionCanPickEitherNamesakeOrExplicitlyCreateANewSeries() {
        val occupied = BookSeriesGroup("source", "Original", listOf(entry), "Author One", displayName = "B")
        val namesake = BookSeriesGroup("${ManualSeriesKeyPrefix}other", "Original Two", listOf(entry), "Author Two", displayName = "B")
        val catalog = BookSeriesCatalog(groups = listOf(occupied, namesake))
        val choices = mutableListOf<SeriesChoice>()
        compose.setContent {
            MaterialTheme {
                SeriesPickerDialog(
                    catalog, current = null, contentLanguageProfile = ContentLanguageProfile.Japanese,
                    onChoose = { choices += it }, onDismiss = {},
                )
            }
        }
        val auto = compose.onNodeWithText(context.getString(R.string.bookshelf_series_auto_recognize))
        val none = compose.onNodeWithText(context.getString(R.string.bookshelf_series_none))
        auto.assertIsNotSelected().performClick()
        none.assertIsNotSelected().performClick()
        val search = compose.onNodeWithText(context.getString(R.string.bookshelf_series_search_or_create))
        search.performTextReplacement("ｂ")
        compose.onNodeWithText(context.getString(R.string.bookshelf_series_create_format, "ｂ")).assertDoesNotExist()
        for (author in listOf("Author One", "Author Two")) {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(author))
            compose.onNode(hasText("B") and hasText(author)).performClick()
        }
        search.performTextReplacement(" New Series ")
        compose.onNodeWithText(context.getString(R.string.bookshelf_series_create_format, "New Series")).performClick()
        compose.runOnIdle {
            assertEquals(listOf(SeriesChoice.Automatic, SeriesChoice.None, SeriesChoice.Existing(occupied.key),
                SeriesChoice.Existing(namesake.key), SeriesChoice.New("New Series")), choices)
        }
    }

    @Test fun completionDialogCanRecordUnknownDateAndOnlyRemovesEpubWhenChosen() {
        entry = entry.copy(metadata = entry.metadata.copy(epub = "fixture.epub"))
        var result: Pair<Long, Boolean>? = null
        compose.setContent {
            MaterialTheme {
                CompletionDateDialog(listOf(entry), 12_000, onDismiss = {}) { date, remove -> result = date to remove }
            }
        }
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark_read)).assertIsDisplayed()
        compose.onNodeWithText(entry.displayTitle).assertIsDisplayed()
        val edit = compose.onNodeWithText(context.getString(R.string.bookshelf_completion_date))
        edit.assertIsEnabled()
        val unknown = compose.onNodeWithText(context.getString(R.string.bookshelf_completion_unknown))
        unknown.assertIsOff().performTouchInput { click(percentOffset(.08f, .5f)) }
        unknown.assertIsOn()
        edit.assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.bookshelf_no_completion_date)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.action_confirm)).performClick()
        compose.runOnIdle { assertEquals(0L to false, result) }
        compose.onNodeWithText(context.getString(R.string.bookshelf_remove_epub)).performClick()
        compose.onNodeWithText(context.getString(R.string.action_confirm)).performClick()
        compose.runOnIdle { assertEquals(0L to true, result) }
    }

    @Test fun editingInInkModeRestoresThePreviousDateAndKeepsTheOriginalTimestamp() {
        val day = LocalDate.of(2025, 2, 7)
        val stored = day.atTime(13, 45).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        entry = entry.copy(metadata = entry.metadata.copy(completed = Timestamped(10, stored)))
        var result: Pair<Long, Boolean>? = null
        compose.setContent {
            HoshiReaderTheme(eInkMode = true) {
                CompletionDateDialog(listOf(entry), null, onDismiss = {}) { date, remove -> result = date to remove }
            }
        }
        compose.onNodeWithText(context.getString(R.string.bookshelf_edit_completion_date)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bookshelf_remove_epub)).assertDoesNotExist()
        val unknown = compose.onNodeWithText(context.getString(R.string.bookshelf_completion_unknown))
        val before = unknown.fetchSemanticsNode().boundsInRoot
        unknown.performClick()
        assertEquals(before, unknown.fetchSemanticsNode().boundsInRoot)
        unknown.performClick()
        compose.onNodeWithText(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))).assertIsEnabled().performClick()
        val cancel = compose.onNodeWithText(context.getString(R.string.action_cancel))
        cancel.assertIsDisplayed().assertDialogDimming(eInkMode = true)
        cancel.performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_edit_completion_date)).assertDialogDimming(eInkMode = true)
        compose.onNodeWithText(context.getString(R.string.action_confirm)).performClick()
        compose.runOnIdle { assertEquals(stored to false, result) }
    }

    @Test fun calendarEditSavesTheChosenLocalDay() {
        val day = LocalDate.of(2024, 3, 11)
        val zone = ZoneId.systemDefault()
        entry = entry.copy(metadata = entry.metadata.copy(
            completed = Timestamped(10, day.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()),
        ))
        var confirmed: Long? = null
        compose.setContent {
            MaterialTheme {
                CompletionDateDialog(listOf(entry), null, onDismiss = {}) { date, _ -> confirmed = date }
            }
        }
        val confirm = context.getString(R.string.action_confirm)
        compose.onNodeWithText(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))).performClick()
        compose.onNodeWithText(confirm).assertDialogDimming(eInkMode = false)
        // The calendar exposes a localized full date to accessibility services.
        compose.onNode(hasText("12", substring = true) or hasContentDescription("12", substring = true)).performClick()
        compose.onNodeWithText(confirm).performClick()
        compose.onNodeWithText(confirm).performClick()
        compose.runOnIdle { assertEquals(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), confirmed) }
    }

    @Test fun completionDialogCanRemoveEpubsWhenSomeOfTheBooksAreCloudOnly() {
        val local = entry.copy(metadata = entry.metadata.copy(epub = "fixture.epub"))
        val cloud = entry.copy(metadata = entry.metadata.copy(id = "cloud", epub = null))
        var file by mutableStateOf(BookEpubFile(File("fixture.epub"), 12_000, FileTime.fromMillis(1), null))
        var removesEpubs: Boolean? = null
        compose.setContent {
            MaterialTheme {
                CompletionDateDialog(listOf(local, cloud), file.size, onDismiss = {}, removalFiles = setOf(file)) { _, remove ->
                    removesEpubs = remove
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.bookshelf_selected_count_format, 2)).assertIsDisplayed()
        val confirm = compose.onNodeWithText(context.getString(R.string.action_confirm))
        confirm.performClick()
        compose.runOnIdle { assertEquals(false, removesEpubs) }
        val remove = compose.onNodeWithText(context.getString(R.string.bookshelf_remove_epubs))
        remove.performClick()
        compose.runOnIdle { file = file.copy(modified = FileTime.fromMillis(2)) }
        confirm.performClick()
        compose.runOnIdle { assertEquals(false, removesEpubs) }
        remove.performClick()
        confirm.performClick()
        compose.runOnIdle { assertEquals(true, removesEpubs) }
    }

    @Test fun archivedBookCanEditCompletionDateButCannotDownloadOrResetHistory() {
        entry = entry.copy(metadata = entry.metadata.copy(epubRemoved = true,
            completed = Timestamped(10, 0)))
        setContent(SyncSettings(enabled = true, provider = SyncProvider.Gdrive))
        compose.onNodeWithText(context.getString(R.string.action_download)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark)).performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_unread)).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.bookshelf_completion_date)).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, markedRead) }
    }

    @Test fun unreadRequiresConfirmationAndCancelDoesNotReset() {
        readingState = BookReadingState(0.5, true, true)
        setContent()
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark)).performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_unread)).performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark_unread_title_format, "Fixture book")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark_unread_confirmation)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, confirmed) }
        compose.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        compose.runOnIdle { assertEquals(0, confirmed); expanded = true }
        assertMainMenu()
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark)).performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_unread)).performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark_unread)).performClick()
        compose.runOnIdle { assertEquals(1, confirmed) }
    }

    @Test fun moveAndProfileReturnToTheirParentOrApplyTheSelectedDestination() {
        setContent()
        val move = compose.onNodeWithText(context.getString(R.string.bookshelf_move))
        val profile = compose.onNodeWithText(context.getString(R.string.bookshelf_profile))
        val export = compose.onNodeWithText(context.getString(R.string.action_export))
        export.assertIsNotEnabled()
        move.performClick()
        compose.onNodeWithText("Shelf 1").assertIsNotEnabled()
        compose.onNodeWithText("Shelf 25").performScrollTo().assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        export.performScrollTo().assertIsDisplayed()
        move.performScrollTo().performClick()
        compose.onNodeWithText("Shelf 25").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("Shelf 25"), moved); expanded = true }
        profile.performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_profile_automatic)).assertIsSelected()
        compose.onNodeWithText("Study English").performClick()
        compose.runOnIdle {
            assertEquals(listOf("en"), assigned)
            entry = entry.copy(metadata = entry.metadata.copy(profileId = "en", epub = "fixture.epub"))
            expanded = true
        }
        profile.performClick()
        compose.onNodeWithText("Study English").assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.bookshelf_profile_automatic)).performClick()
        compose.runOnIdle { assertEquals(listOf("en", null), assigned); expanded = true }
        export.performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, exported) }
    }

    @Test fun manualSyncSubmenuReturnsToBookOrSubmitsOneDirectionInInkMode() {
        val directions = mutableListOf<SyncDirection?>()
        setContent(
            syncSettings = SyncSettings(enabled = true, provider = SyncProvider.Ttu, mode = SyncMode.Manual),
            eInk = true,
            onSync = { directions += it },
        )
        val sync = compose.onNodeWithText(context.getString(R.string.bookshelf_sync))
        val importAction = compose.onNodeWithText(context.getString(R.string.action_import))
        sync.performScrollTo().performClick()
        importAction.assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        importAction.assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<SyncDirection?>(), directions) }

        sync.performClick()
        importAction.performClick()
        compose.runOnIdle {
            assertEquals(listOf(SyncDirection.ImportFromTtu), directions)
            assertEquals(false, expanded)
        }
    }

    private fun assertMainMenu() {
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bookshelf_read)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.bookshelf_unread)).assertDoesNotExist()
    }

    private fun setContent(
        syncSettings: SyncSettings = SyncSettings(),
        eInk: Boolean = false,
        onSync: (SyncDirection?) -> Unit = {},
    ) {
        compose.setContent {
            HoshiReaderTheme(eInkMode = eInk) {
                BookContextMenu(
                    preview = FocusedBookPreview(Rect(48f, 48f, 176f, 216f)) {},
                    entry = entry, readingState = readingState, shelves = (1..25).map { BookShelf("Shelf $it", emptyList()) }, currentShelfName = "Shelf 1",
                    hideMove = false, expanded = expanded, onDismiss = { expanded = false },
                    onMoveBook = { _, name -> moved += name }, onCreateShelfForBook = {}, onMarkReadCandidate = { markedRead++ },
                    onMarkUnreadCandidate = { unreadCandidate = it }, onRenameCandidate = {}, onEditSeries = {},
                    onDeleteCandidate = {}, onExportCandidate = { exported++ },
                    profileState = ProfileState(listOf(HoshiProfile("ja", "Japanese profile", "ja"), HoshiProfile("en", "Study English", "en")),
                        "ja", "ja", null, emptyMap()),
                    onSetBookProfile = { _, id -> assigned += id }, syncSettings = syncSettings, onSyncBook = { _, direction -> onSync(direction) }, onDownloadBook = {},
                )
                unreadCandidate?.let {
                    MarkUnreadConfirmationDialog(it, onConfirm = { confirmed++; unreadCandidate = null },
                        onDismiss = { unreadCandidate = null })
                }
            }
        }
    }
}
