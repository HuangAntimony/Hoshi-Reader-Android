package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.features.sync.syncKey

enum class MainTab(@param:StringRes val labelRes: Int) {
    Books(R.string.main_tab_books),
    Dictionary(R.string.main_tab_dictionary),
    Statistics(R.string.main_tab_statistics),
    Settings(R.string.main_tab_settings),
}

enum class MainShellNavigationLayout {
    BottomBar,
    NavigationRail,
}

enum class MainShellTextStyle {
    BodyMedium,
    BodyLarge,
    TitleMedium,
}

enum class MainShellFontWeight {
    Normal,
    Medium,
    SemiBold,
}

enum class MainShellTextOverflow {
    Clip,
    Ellipsis,
}

data class BookshelfHeaderTextLayout(
    val titleMaxLines: Int,
    val titleOverflow: MainShellTextOverflow,
    val titleUsesRemainingWidth: Boolean,
    val countMaxLines: Int,
    val countSoftWrap: Boolean,
)

internal fun bookshelfHeaderTextLayout(): BookshelfHeaderTextLayout =
    BookshelfHeaderTextLayout(
        titleMaxLines = 1,
        titleOverflow = MainShellTextOverflow.Ellipsis,
        titleUsesRemainingWidth = true,
        countMaxLines = 1,
        countSoftWrap = false,
    )

data class MainShellLayoutSpec(
    val navigationLayout: MainShellNavigationLayout,
    val pageHorizontalPaddingDp: Int,
    val contentMaxWidthDp: Int,
    val bookGridMinCellWidthDp: Int,
    val bookGridMaxColumns: Int,
    val bookGridSpacingDp: Int,
    val compactNavigationHeightDp: Int,
    val shelfTitleTextStyle: MainShellTextStyle,
    val shelfTitleFontWeight: MainShellFontWeight,
    val shelfCountTextStyle: MainShellTextStyle,
    val shelfHeaderVerticalPaddingDp: Int,
    val bookGridTopPaddingDp: Int,
    val bookGridVerticalSpacingDp: Int,
    val bookGridBottomPaddingDp: Int,
    val bookTitleTextStyle: MainShellTextStyle,
    val bookTitleFontWeight: MainShellFontWeight,
) {
    fun constrainedContentWidthDp(windowWidthDp: Int): Int =
        windowWidthDp.coerceAtMost(contentMaxWidthDp)

    fun bookGridColumns(contentWidthDp: Int): Int {
        val available = (contentWidthDp - pageHorizontalPaddingDp * 2).coerceAtLeast(bookGridMinCellWidthDp)
        val columns = (available + bookGridSpacingDp) / (bookGridMinCellWidthDp + bookGridSpacingDp)
        return columns.coerceIn(1, bookGridMaxColumns)
    }

    fun collapsedShelfPreviewColumns(contentWidthDp: Int): Int {
        val available = (contentWidthDp - pageHorizontalPaddingDp * 2).coerceAtLeast(CollapsedShelfCoverTargetWidthDp)
        val adaptiveColumns =
            ((available + CollapsedShelfCoverSpacingDp) / (CollapsedShelfCoverTargetWidthDp + CollapsedShelfCoverSpacingDp))
                .coerceAtLeast(1)
        val minimumPreviewColumns = (bookGridColumns(contentWidthDp) + 2).coerceAtLeast(4)
        return maxOf(adaptiveColumns, minimumPreviewColumns)
    }

    fun collapsedShelfPreviewCoverWidthDp(contentWidthDp: Int): Int {
        val available = (contentWidthDp - pageHorizontalPaddingDp * 2).coerceAtLeast(CollapsedShelfCoverTargetWidthDp)
        val columns = collapsedShelfPreviewColumns(contentWidthDp)
        return ((available - CollapsedShelfCoverSpacingDp * (columns - 1)) / columns).coerceAtLeast(1)
    }

    companion object {
        fun forWidthDp(widthDp: Int): MainShellLayoutSpec = when {
            widthDp < MediumWidthBreakpointDp -> MainShellLayoutSpec(
                navigationLayout = MainShellNavigationLayout.BottomBar,
                pageHorizontalPaddingDp = 16,
                contentMaxWidthDp = widthDp,
                bookGridMinCellWidthDp = 148,
                bookGridMaxColumns = 2,
                bookGridSpacingDp = 16,
                compactNavigationHeightDp = 64,
                shelfTitleTextStyle = MainShellTextStyle.TitleMedium,
                shelfTitleFontWeight = MainShellFontWeight.SemiBold,
                shelfCountTextStyle = MainShellTextStyle.BodyMedium,
                shelfHeaderVerticalPaddingDp = 0,
                bookGridTopPaddingDp = 0,
                bookGridVerticalSpacingDp = 6,
                bookGridBottomPaddingDp = 0,
                bookTitleTextStyle = MainShellTextStyle.BodyLarge,
                bookTitleFontWeight = MainShellFontWeight.Normal,
            )
            widthDp < ExpandedWidthBreakpointDp -> MainShellLayoutSpec(
                navigationLayout = MainShellNavigationLayout.NavigationRail,
                pageHorizontalPaddingDp = 24,
                contentMaxWidthDp = 640,
                bookGridMinCellWidthDp = 148,
                bookGridMaxColumns = 3,
                bookGridSpacingDp = 20,
                compactNavigationHeightDp = 64,
                shelfTitleTextStyle = MainShellTextStyle.TitleMedium,
                shelfTitleFontWeight = MainShellFontWeight.SemiBold,
                shelfCountTextStyle = MainShellTextStyle.BodyMedium,
                shelfHeaderVerticalPaddingDp = 0,
                bookGridTopPaddingDp = 0,
                bookGridVerticalSpacingDp = 6,
                bookGridBottomPaddingDp = 0,
                bookTitleTextStyle = MainShellTextStyle.BodyLarge,
                bookTitleFontWeight = MainShellFontWeight.Normal,
            )
            else -> MainShellLayoutSpec(
                navigationLayout = MainShellNavigationLayout.NavigationRail,
                pageHorizontalPaddingDp = 32,
                contentMaxWidthDp = 1040,
                bookGridMinCellWidthDp = 176,
                bookGridMaxColumns = 5,
                bookGridSpacingDp = 24,
                compactNavigationHeightDp = 64,
                shelfTitleTextStyle = MainShellTextStyle.TitleMedium,
                shelfTitleFontWeight = MainShellFontWeight.SemiBold,
                shelfCountTextStyle = MainShellTextStyle.BodyMedium,
                shelfHeaderVerticalPaddingDp = 0,
                bookGridTopPaddingDp = 0,
                bookGridVerticalSpacingDp = 6,
                bookGridBottomPaddingDp = 0,
                bookTitleTextStyle = MainShellTextStyle.BodyLarge,
                bookTitleFontWeight = MainShellFontWeight.Normal,
            )
        }
    }
}

private const val MediumWidthBreakpointDp = 600
private const val ExpandedWidthBreakpointDp = 840
internal const val CollapsedShelfCoverTargetWidthDp = 80
internal const val CollapsedShelfCoverSpacingDp = 12
internal const val GoogleDriveSectionCollapseKey = "__google_drive__"
private const val CompletedProgressThreshold = 0.999

enum class SettingsDestination {
    Dictionaries,
    Anki,
    Profiles,
    Display,
    Appearance,
    Behavior,
    Advanced,
    ReportIssue,
    Diagnostics,
    About,
}

data class SettingsRowModel(
    @param:StringRes val labelRes: Int,
    val destination: SettingsDestination,
)

data class BookshelfSectionModel(
    val title: String,
    val books: List<BookEntry>,
    @param:StringRes val titleRes: Int? = null,
    val shelfName: String? = null,
    val isReading: Boolean = false,
    val isCollapsible: Boolean = false,
    val seriesKey: String? = null,
) {
    val layoutKey: String
        get() = when {
            isReading -> "__reading__"
            shelfName != null -> "shelf:$shelfName"
            seriesKey != null -> "series:$seriesKey"
            titleRes == R.string.bookshelf_section_completed -> "__completed__"
            else -> "unshelved"
        }

    val collapseKey: String?
        get() = when {
            isCollapsible -> layoutKey
            else -> null
        }
}

fun settingsGroups(): List<List<SettingsRowModel>> = listOf(
    listOf(
        SettingsRowModel(R.string.settings_profiles, SettingsDestination.Profiles),
        SettingsRowModel(R.string.settings_dictionaries, SettingsDestination.Dictionaries),
        SettingsRowModel(R.string.settings_anki, SettingsDestination.Anki),
        SettingsRowModel(R.string.settings_display, SettingsDestination.Display),
        SettingsRowModel(R.string.settings_appearance, SettingsDestination.Appearance),
        SettingsRowModel(R.string.settings_behavior, SettingsDestination.Behavior),
        SettingsRowModel(R.string.settings_advanced, SettingsDestination.Advanced),
    ),
    listOf(
        SettingsRowModel(R.string.settings_report_issue, SettingsDestination.ReportIssue),
        SettingsRowModel(R.string.settings_diagnostics, SettingsDestination.Diagnostics),
        SettingsRowModel(R.string.settings_about, SettingsDestination.About),
    ),
)

internal fun List<BookEntry>.sortedBooks(sortOption: BookSortOption, sortReversed: Boolean): List<BookEntry> {
    val order: Comparator<BookEntry> = when (sortOption) {
        BookSortOption.Recent -> compareByDescending { it.metadata.lastAccess }
        BookSortOption.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayTitle }
    }
    return sortedWith(if (sortReversed) order.reversed() else order)
}

internal fun List<BookEntry>.inShelfBookOrder(folders: List<String>?): List<BookEntry> {
    if (folders.isNullOrEmpty()) return this
    val ranks = folders.mapIndexed { index, folder -> folder.syncKey() to index }.toMap()
    return sortedBy { ranks[it.root.name.syncKey()] ?: Int.MAX_VALUE }
}

fun bookshelfSections(
    entries: List<BookEntry>,
    shelves: List<BookShelf> = emptyList(),
    progressById: Map<String, Double> = emptyMap(),
    showReading: Boolean = false,
    sortOption: BookSortOption = BookSortOption.Recent,
    sortReversed: Boolean = false,
): List<BookshelfSectionModel> {
    if (entries.isEmpty()) return emptyList()

    val entriesById = entries.associateBy { it.metadata.id }
    val sections = mutableListOf<BookshelfSectionModel>()
    if (showReading) {
        val reading = entries
            .filter { entry ->
                val progress = progressById[entry.metadata.id] ?: 0.0
                entry.metadata.completed?.value == null && progress > 0.0 && !isBookCompleted(progress)
            }
            .sortedBooks(sortOption, sortReversed)
        if (reading.isNotEmpty()) {
            sections += BookshelfSectionModel(
                title = "Reading",
                books = reading,
                titleRes = R.string.bookshelf_section_reading,
                isReading = true,
                isCollapsible = true,
            )
        }
    }

    shelves.forEach { shelf ->
        val sorted = shelf.bookIds.mapNotNull(entriesById::get).sortedBooks(sortOption, sortReversed)
        val books = sorted.inShelfBookOrder(shelf.bookOrder?.value)
        sections += BookshelfSectionModel(
            title = shelf.name,
            books = books,
            shelfName = shelf.name,
            isCollapsible = true,
        )
    }

    val shelvedIds = shelves.flatMapTo(mutableSetOf()) { it.bookIds }
    val unshelved = entries
        .filterNot { it.metadata.id in shelvedIds }
        .sortedBooks(sortOption, sortReversed)
    if (unshelved.isNotEmpty()) {
        sections += BookshelfSectionModel("Unshelved", unshelved, titleRes = R.string.bookshelf_section_unshelved)
    }
    return sections
}

internal fun googleDriveSectionInsertionIndex(sections: List<BookshelfSectionModel>): Int {
    val unshelvedIndex = sections.indexOfFirst { it.titleRes == R.string.bookshelf_section_unshelved }
    return if (unshelvedIndex >= 0) unshelvedIndex else sections.size
}

internal data class GoogleDriveSectionPresentation(
    val isCollapsible: Boolean,
    val isExpanded: Boolean,
    val alpha: Float,
    val allowsHitTesting: Boolean,
)

internal fun googleDriveSectionPresentation(
    shelfExpansionState: Map<String, Boolean>,
    isSelecting: Boolean,
): GoogleDriveSectionPresentation {
    val isExpanded = !isSelecting && (shelfExpansionState[GoogleDriveSectionCollapseKey] ?: false)
    return GoogleDriveSectionPresentation(
        isCollapsible = true,
        isExpanded = isExpanded,
        alpha = if (isSelecting) 0.4f else 1.0f,
        allowsHitTesting = !isSelecting,
    )
}

fun isBookCompleted(progress: Double): Boolean =
    progress >= CompletedProgressThreshold

fun bookshelfProgressText(progress: Double, wholePercent: Boolean = false): String {
    if (isBookCompleted(progress)) return if (wholePercent) "100%" else "100.0%"
    val percentage = progress.coerceIn(0.0, 1.0) * 100.0
    return if (wholePercent) "${Math.round(percentage).coerceAtMost(99)}%"
    else String.format(java.util.Locale.US, "%.1f%%", percentage)
}
