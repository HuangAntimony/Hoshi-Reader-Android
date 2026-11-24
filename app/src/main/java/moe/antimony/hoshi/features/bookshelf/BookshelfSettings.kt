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
}

data class BookshelfSettings(
    val sortOption: BookSortOption = BookSortOption.Recent,
    val showReading: Boolean = false,
    val hideCollapsedShelfThumbnails: Boolean = false,
    val coverMode: BookshelfCoverMode = BookshelfCoverMode.Show,
    val homeLayout: BookshelfHomeLayout = BookshelfHomeLayout.Grid,
    val showCompleted: Boolean = true,
) : java.io.Serializable {
    internal fun applyingChanges(original: BookshelfSettings, edited: BookshelfSettings) = BookshelfSettings(
        sortOption = if (original.sortOption != edited.sortOption) edited.sortOption else sortOption,
        homeLayout = if (original.homeLayout != edited.homeLayout) edited.homeLayout else homeLayout,
        coverMode = if (original.coverMode != edited.coverMode) edited.coverMode else coverMode,
        showReading = if (original.showReading != edited.showReading) edited.showReading else showReading,
        showCompleted = if (original.showCompleted != edited.showCompleted) edited.showCompleted else showCompleted,
        hideCollapsedShelfThumbnails = if (original.hideCollapsedShelfThumbnails != edited.hideCollapsedShelfThumbnails)
            edited.hideCollapsedShelfThumbnails else hideCollapsedShelfThumbnails,
    )
}

class BookshelfSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<BookshelfSettings> = dataStore.data.map { it.toBookshelfSettings() }

    suspend fun update(transform: (BookshelfSettings) -> BookshelfSettings): BookshelfSettings =
        dataStore.edit { preferences ->
            val next = transform(preferences.toBookshelfSettings())
            preferences[KEY_SORT_OPTION] = next.sortOption.name
            preferences[KEY_SHOW_READING] = next.showReading
            preferences[KEY_HIDE_COLLAPSED_SHELF_THUMBNAILS] = next.hideCollapsedShelfThumbnails
            preferences[KEY_COVER_MODE] = next.coverMode.name
            preferences[KEY_HOME_LAYOUT] = next.homeLayout.name
            preferences[KEY_SHOW_COMPLETED] = next.showCompleted
        }.toBookshelfSettings()

    private fun Preferences.toBookshelfSettings() = BookshelfSettings(
        sortOption = bookSortOptionFromRawValue(this[KEY_SORT_OPTION]),
        showReading = this[KEY_SHOW_READING] ?: false,
        coverMode = bookshelfCoverModeFromRawValue(this[KEY_COVER_MODE]),
        hideCollapsedShelfThumbnails = this[KEY_HIDE_COLLAPSED_SHELF_THUMBNAILS] ?: false,
        homeLayout = this[KEY_HOME_LAYOUT].let { value ->
            BookshelfHomeLayout.entries.firstOrNull { it.name == value } ?: BookshelfHomeLayout.Grid
        },
        showCompleted = this[KEY_SHOW_COMPLETED] ?: true,
    )

    private companion object {
        val KEY_SORT_OPTION = stringPreferencesKey("bookshelfSortOption")
        val KEY_SHOW_READING = booleanPreferencesKey("bookshelfShowReading")
        val KEY_HIDE_COLLAPSED_SHELF_THUMBNAILS = booleanPreferencesKey("bookshelfHideCollapsedShelfThumbnails")
        val KEY_COVER_MODE = stringPreferencesKey("bookshelfCoverMode")
        val KEY_HOME_LAYOUT = stringPreferencesKey("bookshelfHomeLayout")
        val KEY_SHOW_COMPLETED = booleanPreferencesKey("bookshelfShowCompleted")
    }
}

private val Context.bookshelfDataStore by preferencesDataStore(name = "bookshelf-settings")

fun Context.bookshelfSettingsRepository(): BookshelfSettingsRepository =
    BookshelfSettingsRepository(bookshelfDataStore)

private fun bookSortOptionFromRawValue(rawValue: String?): BookSortOption =
    BookSortOption.entries.firstOrNull { it.name == rawValue } ?: BookSortOption.Recent

internal fun bookshelfCoverModeFromRawValue(rawValue: String?): BookshelfCoverMode =
    BookshelfCoverMode.entries.firstOrNull { it.name == rawValue } ?: BookshelfCoverMode.Show
