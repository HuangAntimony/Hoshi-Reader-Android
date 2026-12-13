package moe.antimony.hoshi.features.bookshelf

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import moe.antimony.hoshi.epub.BookSortOption

enum class BookshelfCoverMode {
    Show,
    Blur,
    Hide,
}

enum class BookshelfHomeLayout {
    Grid,
    List,
    Spines,
}

internal enum class BookSortDirection { Ascending, Descending }

data class BookshelfSettings(
    val sortOption: BookSortOption = BookSortOption.Recent,
    val showReading: Boolean = false,
    val coverMode: BookshelfCoverMode = BookshelfCoverMode.Show,
    val homeLayout: BookshelfHomeLayout = BookshelfHomeLayout.Grid,
    val showCompleted: Boolean = true,
    val showSeries: Boolean = true,
    val sortReversed: Boolean = false,
)

// The stored flag reverses each criterion's native order (newest first or A–Z).
internal val BookshelfSettings.sortDirection: BookSortDirection
    get() = when (sortOption) {
        BookSortOption.Recent -> if (sortReversed) BookSortDirection.Ascending else BookSortDirection.Descending
        BookSortOption.Title -> if (sortReversed) BookSortDirection.Descending else BookSortDirection.Ascending
    }

internal fun BookshelfSettings.withSortDirection(direction: BookSortDirection): BookshelfSettings =
    if (direction == sortDirection) this else copy(sortReversed = !sortReversed)

class BookshelfSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<BookshelfSettings> = dataStore.data.map { it.toBookshelfSettings() }

    suspend fun update(transform: (BookshelfSettings) -> BookshelfSettings): BookshelfSettings =
        dataStore.edit { preferences ->
            val next = transform(preferences.toBookshelfSettings())
            preferences[KEY_SORT_OPTION] = next.sortOption.name
            preferences[KEY_SORT_REVERSED] = next.sortReversed
            preferences[KEY_SHOW_READING] = next.showReading
            preferences[KEY_COVER_MODE] = next.coverMode.name
            preferences[KEY_HOME_LAYOUT] = next.homeLayout.name
            preferences[KEY_SHOW_COMPLETED] = next.showCompleted
            preferences[KEY_SHOW_SERIES] = next.showSeries
        }.toBookshelfSettings()

    private fun Preferences.toBookshelfSettings() = BookshelfSettings(
        sortOption = bookSortOptionFromRawValue(this[KEY_SORT_OPTION]),
        showReading = this[KEY_SHOW_READING] ?: false,
        coverMode = bookshelfCoverModeFromRawValue(this[KEY_COVER_MODE]),
        homeLayout = this[KEY_HOME_LAYOUT].let { value ->
            BookshelfHomeLayout.entries.firstOrNull { it.name == value } ?: BookshelfHomeLayout.Grid
        },
        showCompleted = this[KEY_SHOW_COMPLETED] ?: true,
        showSeries = this[KEY_SHOW_SERIES] ?: true,
        sortReversed = this[KEY_SORT_REVERSED] ?: false,
    )

    private companion object {
        val KEY_SORT_OPTION = stringPreferencesKey("bookshelfSortOption")
        val KEY_SORT_REVERSED = booleanPreferencesKey("bookshelfSortReversed")
        val KEY_SHOW_READING = booleanPreferencesKey("bookshelfShowReading")
        val KEY_COVER_MODE = stringPreferencesKey("bookshelfCoverMode")
        val KEY_HOME_LAYOUT = stringPreferencesKey("bookshelfHomeLayout")
        val KEY_SHOW_COMPLETED = booleanPreferencesKey("bookshelfShowCompleted")
        val KEY_SHOW_SERIES = booleanPreferencesKey("bookshelfShowSeries")
    }
}

private val Context.bookshelfDataStore by preferencesDataStore(name = "bookshelf-settings")

fun Context.bookshelfSettingsRepository(): BookshelfSettingsRepository =
    BookshelfSettingsRepository(bookshelfDataStore)

private fun bookSortOptionFromRawValue(rawValue: String?): BookSortOption =
    BookSortOption.entries.firstOrNull { it.name == rawValue } ?: BookSortOption.Recent

internal fun bookshelfCoverModeFromRawValue(rawValue: String?): BookshelfCoverMode =
    BookshelfCoverMode.entries.firstOrNull { it.name == rawValue } ?: BookshelfCoverMode.Show
