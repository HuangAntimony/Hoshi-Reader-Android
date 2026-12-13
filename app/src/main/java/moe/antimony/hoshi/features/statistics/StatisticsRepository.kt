package moe.antimony.hoshi.features.statistics

import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.epub.BookStatisticsStore
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.epub.ReadingSessions
import moe.antimony.hoshi.epub.StatisticsArchiveSummary
import moe.antimony.hoshi.features.sync.SyncStorage

internal class StatisticsChanges(
    private val statistics: StateFlow<Int>,
    private val books: StateFlow<Int>,
) {
    data class Revision(val statistics: Int, val books: Int)

    val current get() = Revision(statistics.value, books.value)
    val revisions = combine(statistics, books, ::Revision)
}

internal interface StatisticsRepository {
    val changes: StatisticsChanges
    suspend fun loadSnapshot(): StatisticsSnapshot
    suspend fun loadBookStatistics(folder: String): StatisticsBookRecords?
    suspend fun editSession(folder: String, id: String, characters: Int?, readingTime: Double?)
    suspend fun deleteSessions(folder: String, ids: Collection<String>)
    suspend fun loadArchiveSummary(): StatisticsArchiveSummary
    suspend fun clearArchive()
}

internal data class StatisticsBookRecords(
    val folder: String,
    val title: String,
    val isArchived: Boolean,
    val sessions: ReadingSessions,
)

internal data class StatisticsSnapshot(
    val days: List<StatisticsDayAggregate>,
    val availableYears: List<Int>,
    val skippedCorruptBookIds: Set<String> = emptySet(),
    val readErrors: Map<String, Throwable> = emptyMap(),
)

@Singleton
internal class AndroidStatisticsRepository(
    private val statisticsStore: BookStatisticsStore,
    private val ioDispatcher: CoroutineDispatcher,
    bookChanges: StateFlow<Int>,
    private val onSessionsDeleted: (String) -> Unit = {},
) : StatisticsRepository {
    @Inject constructor(
        statisticsStore: BookStatisticsStore,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        syncStorage: SyncStorage,
    ) : this(statisticsStore, ioDispatcher, syncStorage.booksChanged, syncStorage::notifySessionsDeleted)

    override val changes = StatisticsChanges(statisticsStore.changes, bookChanges)

    override suspend fun loadSnapshot(): StatisticsSnapshot = withContext(ioDispatcher) {
        val stored = statisticsStore.loadSnapshot()
        val contributionsByDate = linkedMapOf<LocalDate, MutableList<StatisticsBookContribution>>()
        val readErrors = stored.readErrors.toMutableMap()
        stored.books.forEach { book ->
            book.days.forEach { day ->
                val date = day.date
                val statistic = day.total
                contributionsByDate.getOrPut(date) { mutableListOf() } += StatisticsBookContribution(
                    bookId = book.metadata.id,
                    title = book.metadata.displayTitle.ifBlank { book.folder },
                    coverPath = book.coverPath,
                    characters = statistic.charactersRead,
                    readingSeconds = statistic.readingTime,
                    folder = book.folder,
                    isArchived = book.isArchived,
                    epubRemoved = book.metadata.epubRemoved,
                )
            }
        }
        val days = contributionsByDate.toSortedMap().map { (date, contributions) ->
            StatisticsDayAggregate(
                date = date,
                totalCharacters = contributions.sumOf { it.characters },
                readingSeconds = contributions.sumOf { it.readingSeconds },
                activeBookCount = contributions.size,
                bookContributions = contributions.sortedBy { it.title.lowercase() },
            )
        }
        StatisticsSnapshot(days, days.map { it.date.year }.distinct().sortedDescending(), stored.corruptBookIds + readErrors.keys, readErrors)
    }

    override suspend fun loadBookStatistics(folder: String): StatisticsBookRecords? =
        statisticsStore.loadBook(folder)?.let { book ->
            StatisticsBookRecords(book.folder, book.metadata.displayTitle.ifBlank { book.folder }, book.isArchived, book.sessions)
        }

    override suspend fun editSession(folder: String, id: String, characters: Int?, readingTime: Double?) =
        statisticsStore.edit(id, folder, characters, readingTime)

    override suspend fun deleteSessions(folder: String, ids: Collection<String>) {
        try {
            statisticsStore.delete(ids, folder)
        } finally {
            // The last live session can be the only reason the shelf offers Mark unread.
            // The write can also succeed before sync bookkeeping reports an error.
            onSessionsDeleted(folder)
        }
    }

    override suspend fun loadArchiveSummary(): StatisticsArchiveSummary = statisticsStore.loadArchiveSummary()
    override suspend fun clearArchive() = statisticsStore.clearArchive()
}
