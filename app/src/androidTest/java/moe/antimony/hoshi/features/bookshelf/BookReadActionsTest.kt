package moe.antimony.hoshi.features.bookshelf

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookReadingState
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

    @Test fun seriesDialogRestoresAutomaticNameAndKeepsExplicitlyBlankVolume() {
        entry = entry.copy(metadata = entry.metadata.copy(seriesNameOverride = "Manual"))
        val books = listOf(entry)
        val catalog = resolveBookSeries(books)
        var saved: Pair<String?, String?>? = null
        compose.setContent {
            MaterialTheme {
                BookSeriesEditDialog(entry, books, catalog, onSave = { name, volume -> saved = name to volume }, onDismiss = {})
            }
        }
        val automatic = compose.onAllNodesWithText(context.getString(R.string.bookshelf_series_automatic))
        automatic[0].performScrollTo().performClick()
        automatic[1].performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.bookshelf_series_volume)).performTextClearance()
        compose.onNodeWithText(context.getString(R.string.action_save)).performClick()
        compose.runOnIdle { assertEquals(null to "", saved) }
    }

    @Test fun restoringBothAutomaticFieldsPreviewsTheDraftBeforeSaving() {
        val first = entry.copy(metadata = entry.metadata.copy(
            title = "作品", author = "著者", seriesNameOverride = "手動", seriesVolumeOverride = "序章",
        ))
        val later = BookEntry(File("later"), BookMetadata("later", "作品2", lastAccess = 0.0, author = "著者"))
        val books = listOf(first, later)
        val catalog = resolveBookSeries(books)
        compose.setContent {
            MaterialTheme {
                BookSeriesEditDialog(first, books, catalog, onSave = { _, _ -> }, onDismiss = {})
            }
        }
        val automatic = compose.onAllNodesWithText(context.getString(R.string.bookshelf_series_automatic))
        automatic[0].performScrollTo().performClick()
        automatic[1].performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("作品").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("1").fetchSemanticsNodes().isNotEmpty()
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
        compose.onNodeWithText(context.getString(R.string.bookshelf_completion_unknown)).performClick()
        compose.onNodeWithText(context.getString(R.string.action_confirm)).performClick()
        compose.runOnIdle { assertEquals(0L to false, result) }
        compose.onNodeWithText(context.getString(R.string.bookshelf_remove_epub)).performClick()
        compose.onNodeWithText(context.getString(R.string.action_confirm)).performClick()
        compose.runOnIdle { assertEquals(0L to true, result) }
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
        // The calendar exposes a localized full date to accessibility services.
        compose.onNode(hasText("12", substring = true) or hasContentDescription("12", substring = true)).performClick()
        compose.onNodeWithText(confirm).performClick()
        compose.onNodeWithText(confirm).performClick()
        compose.runOnIdle { assertEquals(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), confirmed) }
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
        export.assertIsDisplayed()
        move.performClick()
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
        export.performClick()
        compose.runOnIdle { assertEquals(1, exported) }
    }

    private fun assertMainMenu() {
        compose.onNodeWithText(context.getString(R.string.bookshelf_mark)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.bookshelf_read)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.bookshelf_unread)).assertDoesNotExist()
    }

    private fun setContent(syncSettings: SyncSettings = SyncSettings()) {
        compose.setContent {
            MaterialTheme {
                BookContextMenu(
                    entry = entry, readingState = readingState, shelves = (1..25).map { BookShelf("Shelf $it", emptyList()) }, currentShelfName = "Shelf 1",
                    hideMove = false, expanded = expanded, onDismiss = { expanded = false },
                    onMoveBook = { _, name -> moved += name }, onCreateShelfForBook = {}, onMarkReadCandidate = { markedRead++ },
                    onMarkUnreadCandidate = { unreadCandidate = it }, onRenameCandidate = {}, onEditSeries = {},
                    onDeleteCandidate = {}, onExportCandidate = { exported++ },
                    profileState = ProfileState(listOf(HoshiProfile("ja", "Japanese profile", "ja"), HoshiProfile("en", "Study English", "en")),
                        "ja", "ja", null, emptyMap()),
                    onSetBookProfile = { _, id -> assigned += id }, syncSettings = syncSettings, onSyncBook = { _, _ -> }, onDownloadBook = {},
                )
                unreadCandidate?.let {
                    MarkUnreadConfirmationDialog(it, onConfirm = { confirmed++; unreadCandidate = null },
                        onDismiss = { unreadCandidate = null })
                }
            }
        }
    }
}
