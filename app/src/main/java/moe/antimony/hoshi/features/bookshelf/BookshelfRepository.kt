package moe.antimony.hoshi.features.bookshelf

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.di.CacheDir
import moe.antimony.hoshi.di.DefaultDispatcher
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.BookInfoCountCache
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookEpubFile
import moe.antimony.hoshi.epub.readBookEpubFile
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.SavedShelfEdit
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.epub.Bookmark
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubBookParser
import moe.antimony.hoshi.epub.LegacyBookMigrationProgress
import moe.antimony.hoshi.epub.isUuidString
import moe.antimony.hoshi.features.sync.GoogleDriveSyncManager
import moe.antimony.hoshi.features.sync.syncKey
import moe.antimony.hoshi.features.sync.StatisticsSyncMode
import moe.antimony.hoshi.features.sync.DriveAuthStatus
import moe.antimony.hoshi.features.sync.DriveAuthorizer
import moe.antimony.hoshi.features.sync.DriveSyncDataSource
import moe.antimony.hoshi.features.sync.GoogleDriveApiException
import moe.antimony.hoshi.features.sync.SyncDirection
import moe.antimony.hoshi.features.sync.TtuSyncManager
import moe.antimony.hoshi.features.sync.SyncShelves
import moe.antimony.hoshi.features.sync.SyncResult
import moe.antimony.hoshi.features.sync.SyncProvider
import moe.antimony.hoshi.features.sync.SyncSettingsRepository
import moe.antimony.hoshi.features.sync.TtuBookDataConverter
import moe.antimony.hoshi.features.sync.TtuProgress
import moe.antimony.hoshi.features.sync.TtuSyncRules
import moe.antimony.hoshi.features.sync.TtuAudioBook
import moe.antimony.hoshi.features.sync.googleDriveCoverCacheDirectory
import moe.antimony.hoshi.features.sync.hasCurrentRemoteEpub
import moe.antimony.hoshi.features.sync.hasOlderLocalEpub
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.features.sync.resolveTtuCharacterPosition
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import java.text.Collator
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow

internal interface BookshelfRepository {
    val remoteBooksRevision: StateFlow<Long>

    suspend fun loadBooks(
        sortOption: BookSortOption,
        onLegacyBookMigrationProgress: (LegacyBookMigrationProgress) -> Unit,
        resolveSeries: (List<BookEntry>, SeriesLibrary) -> BookSeriesCatalog,
    ): BookshelfLoadResult
    suspend fun loadBook(entry: BookEntry): BookshelfBookSnapshot?
    suspend fun loadBookReadingStates(entries: List<BookEntry>): Map<String, BookReadingState>
    suspend fun syncLibrary()
    suspend fun loadRemoteBooks(localEntries: List<BookEntry>): RemoteBookshelfLoadResult
    suspend fun openBook(entry: BookEntry): BookEntry
    suspend fun downloadBook(entry: BookEntry, onProgress: (Double) -> Unit)
    suspend fun importBook(uri: Uri, targetShelf: String? = null): BookEntry
    suspend fun exportBook(entry: BookEntry, uri: Uri)
    suspend fun importRemoteBook(
        entry: RemoteBookEntry,
        syncStats: Boolean,
        syncAudioBook: Boolean,
        onProgress: (Double) -> Unit,
    ): String
    suspend fun deleteRemoteBook(entry: RemoteBookEntry)
    suspend fun deleteBook(entry: BookEntry)
    suspend fun deleteLocalBook(entry: BookEntry)
    suspend fun removeBookEpub(entry: BookEntry, expected: BookEpubFile): Boolean
    suspend fun bookEpubFiles(entries: List<BookEntry>): Map<String, BookEpubFile>
    suspend fun deleteBooks(entries: Collection<BookEntry>)
    suspend fun moveBooks(entries: List<BookEntry>, shelfName: String?): Boolean
    suspend fun loadShelfOrdering(): SyncShelves
    suspend fun createShelf(name: String): SavedShelfEdit?
    suspend fun createShelfAndMoveBooks(name: String, bookIds: Set<String>): SavedShelfEdit?
    suspend fun deleteShelf(name: String): SavedShelfEdit?
    suspend fun updateSeriesLibrary(transform: (SeriesLibrary) -> SeriesLibrary): SeriesLibrary
    suspend fun renameShelf(oldName: String, newName: String): SavedShelfEdit?
    suspend fun reorderShelves(expectedOrder: List<String>, newOrder: List<String>): Boolean
    suspend fun setShelfBookOrder(shelf: BookShelf, folders: List<String>?): Boolean
    suspend fun markRead(entry: BookEntry, completedDate: Long)
    suspend fun updateCompletionDate(entry: BookEntry, date: Long)
    suspend fun markUnread(entry: BookEntry)
    suspend fun setSeriesVolume(entry: BookEntry, volume: String?): BookMetadata?
    suspend fun renameBook(entry: BookEntry, title: String?)
    suspend fun setBookProfile(entry: BookEntry, profileId: String?)
    suspend fun updateViewSettings(transform: (BookshelfSettings) -> BookshelfSettings): BookshelfSettings
    suspend fun syncBook(
        entry: BookEntry,
        direction: SyncDirection?,
        syncStats: Boolean,
        statsSyncMode: StatisticsSyncMode,
        syncAudioBook: Boolean,
    ): SyncResult
}

@Singleton
internal class AndroidBookshelfRepository @Inject constructor(
    private val contentResolver: ContentResolver,
    private val bookRepository: BookRepository,
    private val settingsRepository: BookshelfSettingsRepository,
    private val syncSettingsRepository: SyncSettingsRepository,
    private val syncManager: TtuSyncManager,
    private val hoshiSync: GoogleDriveSyncManager,
    private val drive: DriveSyncDataSource,
    private val driveAuthorizer: DriveAuthorizer,
    private val ttuBookDataConverter: TtuBookDataConverter,
    private val bookParser: EpubBookParser,
    private val bookCoverThumbnailStore: BookCoverThumbnailStore,
    @param:CacheDir private val cacheDir: File,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    @param:DefaultDispatcher private val calculationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : BookshelfRepository {
    override val remoteBooksRevision get() = syncSettingsRepository.remoteBooksRevision

    override suspend fun loadBooks(
        sortOption: BookSortOption,
        onLegacyBookMigrationProgress: (LegacyBookMigrationProgress) -> Unit,
        resolveSeries: (List<BookEntry>, SeriesLibrary) -> BookSeriesCatalog,
    ): BookshelfLoadResult = withContext(ioDispatcher) {
        // A restored route or media intent can open Reader before any shelf snapshot exists.
        bookRepository.awaitReaderSaves()
        val entries = hoshiSync.store.reconcileEpubRemovals(bookRepository.loadBookEntries(sortOption, onLegacyBookMigrationProgress))
        val library = bookRepository.loadSeriesLibrary()
        val catalog = async(calculationDispatcher) { resolveSeries(entries, library) }
        val shelves = bookRepository.loadShelves(entries)
        val counts = BookInfoCountCache(cacheDir.resolve("bookshelf-bookinfo-counts-v1.json"))
        val readingStates = loadBookReadingStatesById(entries, bookRepository, counts)
        counts.finish()
        BookshelfLoadResult(
            entries = entries,
            progressById = readingStates.mapValues { it.value.progress },
            readingStateById = readingStates,
            coverSourcesById = loadBookCoverSourcesById(entries, bookRepository),
            shelves = shelves,
            settings = settingsRepository.settings.first(),
            seriesLibrary = library,
            canDeleteLocalBookIds = hoshiSync.store.transaction {
                entries.filter { it.metadata.epub != null && !it.metadata.epubRemoved &&
                    hoshiSync.store.state.books[it.root.name.syncKey()].hasCurrentRemoteEpub
                }.mapTo(mutableSetOf()) { it.metadata.id }
            },
            seriesCatalog = catalog.await(),
        )
    }

    override suspend fun loadBook(entry: BookEntry): BookshelfBookSnapshot? = withContext(ioDispatcher) {
        loadBookshelfBookSnapshot(entry, bookRepository) { current ->
            current.metadata.epub != null && !current.metadata.epubRemoved &&
                hoshiSync.store.state.books[current.root.name.syncKey()].hasCurrentRemoteEpub
        }
    }

    override suspend fun loadBookReadingStates(entries: List<BookEntry>): Map<String, BookReadingState> = withContext(ioDispatcher) {
        loadBookReadingStatesById(entries, bookRepository)
    }

    override suspend fun syncLibrary() {
        if (syncSettingsRepository.settings.first().provider != SyncProvider.Gdrive) return
        hoshiSync.syncOrThrow()
    }

    override suspend fun loadRemoteBooks(localEntries: List<BookEntry>): RemoteBookshelfLoadResult = withContext(ioDispatcher) {
        val remoteEntries = loadRemoteBookEntries(localEntries)
        RemoteBookshelfLoadResult(
            remoteEntries = remoteEntries,
            remoteProgressById = remoteEntries.mapNotNull { remote ->
                TtuSyncRules.parseProgressValue(remote.syncFiles.progress)?.let { remote.id to it }
            }.toMap(),
            remoteCoverSourcesById = loadRemoteCoverSources(remoteEntries, cacheDir) { cover, destination, progress ->
                val thumbnailLink = cover.thumbnailLink
                if (thumbnailLink != null) {
                    drive.downloadThumbnailTo(thumbnailLink, destination, progress)
                } else {
                    drive.downloadFileTo(cover.id, destination, progress)
                }
            },
        )
    }

    override suspend fun downloadBook(entry: BookEntry, onProgress: (Double) -> Unit) = withContext(ioDispatcher) {
        val current = hoshiSync.store.transaction {
            val metadata = checkNotNull(bookRepository.loadMetadata(entry.root)) { "Book was removed." }
            check(metadata.id == entry.metadata.id && !metadata.epubRemoved) { "The EPUB is unavailable." }
            metadata.takeIf { it.epub == null || hoshiSync.store.state.books[entry.root.name.syncKey()].hasOlderLocalEpub() }
        }
        if (current != null) hoshiSync.downloadBook(current, onProgress)
    }

    override suspend fun openBook(entry: BookEntry): BookEntry = withContext(ioDispatcher) {
        recordLocalOpen(entry)?.let { return@withContext it }
        // The state pass may have learned about a newer EPUB since the shelf card was displayed.
        downloadBook(entry) {}
        checkNotNull(recordLocalOpen(entry)) { "The EPUB is unavailable." }
    }

    private suspend fun recordLocalOpen(entry: BookEntry): BookEntry? =
        hoshiSync.store.transaction {
            val metadata = checkNotNull(bookRepository.loadMetadata(entry.root)) { "Book was removed." }
            check(metadata.id == entry.metadata.id && !metadata.epubRemoved) { "The EPUB is unavailable." }
            if (metadata.epub == null || hoshiSync.store.state.books[entry.root.name.syncKey()].hasOlderLocalEpub()) return@transaction null
            val opened = metadata.copy(lastAccess = bookRepository.currentAppleReferenceDateSeconds())
            bookRepository.saveMetadata(entry.root, opened)
            entry.copy(metadata = opened)
        }

    override suspend fun importBook(uri: Uri, targetShelf: String?): BookEntry = withContext(ioDispatcher) {
        var shelfAvailable = true
        var imported: BookEntry? = null
        val root = bookRepository.importBook(contentResolver, uri) { root, epub ->
            val parsedBook = bookParser.parse(epub)
            val metadata = importedMetadata(root, parsedBook, bookRepository.loadMetadata(root), epub.name)
            shelfAvailable = bookRepository.saveImportedMetadata(root, metadata, targetShelf)
            bookRepository.saveProcessedBookInfo(BookEntry(root, metadata), parsedBook.bookInfo)
            hoshiSync.store.transaction {
                val saved = checkNotNull(bookRepository.loadMetadata(root))
                hoshiSync.store.handleBookImport(saved, root, publishToBookshelf = false)
                imported = BookEntry(root, saved)
            }
        }
        if (imported != null) prewarmBookCover(root)
        check(shelfAvailable) { "Imported EPUB, but the destination shelf no longer exists: $targetShelf" }
        // A duplicate skips the import callback and keeps its existing shelf membership.
        val entry = imported ?: BookEntry(root, checkNotNull(bookRepository.loadMetadata(root)))
        hoshiSync.store.reconcileEpubRemovals(listOf(entry)).single()
    }

    override suspend fun exportBook(entry: BookEntry, uri: Uri): Unit = withContext(ioDispatcher) {
        contentResolver.openOutputStream(uri)?.use { output ->
            bookRepository.exportEpub(entry, output)
        } ?: error("Unable to open EPUB export destination.")
    }

    override suspend fun importRemoteBook(
        entry: RemoteBookEntry,
        syncStats: Boolean,
        syncAudioBook: Boolean,
        onProgress: (Double) -> Unit,
    ): String = withContext(ioDispatcher) {
        val bookDataFile = entry.syncFiles.bookData ?: error("Remote bookdata is missing.")
        val tempRoot = File.createTempFile("remote-bookdata-", ".zip", cacheDir)
        try {
            drive.downloadFileTo(bookDataFile.id, tempRoot) { downloadedBytes, totalBytes ->
                val total = totalBytes?.takeIf { it > 0L }
                if (total != null) {
                    onProgress((downloadedBytes.toDouble() / total.toDouble()).coerceIn(0.0, 1.0))
                }
            }
            val imported = ttuBookDataConverter.importBookData(tempRoot)
            hoshiSync.store.handleBookImport(bookRepository.loadMetadata(imported.root)!!, imported.root)
            importRemoteSidecars(imported, entry, syncStats, syncAudioBook)
            prewarmBookCover(imported.root)
            readerBookId(imported.root)
        } finally {
            tempRoot.delete()
        }
    }

    override suspend fun deleteRemoteBook(entry: RemoteBookEntry) = withContext(ioDispatcher) {
        drive.trashFile(entry.folderId)
    }

    override suspend fun deleteBook(entry: BookEntry) = withContext(ioDispatcher) {
        hoshiSync.store.deleteBook(entry) {
            bookRepository.loadSasayakiPlayback(entry.root)?.audioUri?.let(::releasePersistedSasayakiAudioUri)
        }
    }

    override suspend fun deleteLocalBook(entry: BookEntry) {
        hoshiSync.store.deleteLocalBook(entry)
    }

    override suspend fun removeBookEpub(entry: BookEntry, expected: BookEpubFile) = hoshiSync.store.removeBookEpub(entry, expected)

    override suspend fun bookEpubFiles(entries: List<BookEntry>): Map<String, BookEpubFile> = withContext(ioDispatcher) {
        bookRepository.storageLock.withLock {
            buildMap {
                for (entry in entries) {
                    if (entry.metadata.epub == null || entry.metadata.epubRemoved) continue
                    val current = bookRepository.loadMetadata(entry.root) ?: continue
                    if (current.id != entry.metadata.id || current.epub != entry.metadata.epub) continue
                    val file = bookRepository.epubFile(entry.root, current)?.readBookEpubFile() ?: continue
                    put(current.id, file)
                }
            }
        }
    }

    override suspend fun deleteBooks(entries: Collection<BookEntry>) = withContext(ioDispatcher) {
        entries.forEach { deleteBook(it) }
    }

    override suspend fun moveBooks(entries: List<BookEntry>, shelfName: String?) =
        bookRepository.moveBooksToShelf(entries, shelfName)

    override suspend fun loadShelfOrdering(): SyncShelves = hoshiSync.store.loadShelves()

    override suspend fun createShelf(name: String) = withContext(ioDispatcher) {
        val trimmed = name.trim().syncKey()
        if (trimmed.isEmpty()) return@withContext null
        bookRepository.updateShelves { shelves ->
            if (shelves.any { it.name.syncKey() == trimmed }) null
            else shelves + BookShelf(trimmed, emptyList())
        }
    }

    override suspend fun createShelfAndMoveBooks(
        name: String,
        bookIds: Set<String>,
    ): SavedShelfEdit? = withContext(ioDispatcher) {
        bookRepository.updateShelves { shelves -> createShelfAndMoveBooksList(shelves, name, bookIds) }
    }

    override suspend fun deleteShelf(name: String) = withContext(ioDispatcher) {
        val targetName = name.syncKey()
        bookRepository.updateShelves { shelves -> shelves.filterNot { it.name.syncKey() == targetName }.takeUnless { it == shelves } }
    }

    override suspend fun renameShelf(oldName: String, newName: String) = withContext(ioDispatcher) {
        bookRepository.updateShelves { shelves ->
            renameShelfList(shelves, oldName, newName).takeUnless { it == shelves }
        }
    }

    override suspend fun reorderShelves(expectedOrder: List<String>, newOrder: List<String>): Boolean =
        withContext(ioDispatcher) { bookRepository.reorderShelves(expectedOrder, newOrder) }

    override suspend fun setShelfBookOrder(shelf: BookShelf, folders: List<String>?): Boolean =
        withContext(ioDispatcher) { bookRepository.setShelfBookOrder(shelf, folders) }

    override suspend fun markRead(entry: BookEntry, completedDate: Long) = bookRepository.markRead(entry.root, completedDate, entry.metadata.id)

    override suspend fun updateCompletionDate(entry: BookEntry, date: Long) = bookRepository.updateCompletionDate(entry, date)

    override suspend fun markUnread(entry: BookEntry) = bookRepository.markUnread(entry.root, entry.metadata.id)

    override suspend fun updateSeriesLibrary(transform: (SeriesLibrary) -> SeriesLibrary) = bookRepository.updateSeriesLibrary(transform)

    override suspend fun setSeriesVolume(entry: BookEntry, volume: String?) =
        bookRepository.setSeriesVolume(entry, volume)

    override suspend fun renameBook(entry: BookEntry, title: String?) = withContext(ioDispatcher) {
        bookRepository.storageLock.withLock {
            val metadata = bookRepository.loadMetadata(entry.root)?.takeIf { it.id == entry.metadata.id } ?: return@withLock
            bookRepository.saveMetadata(entry.root, metadata.copy(renamedTitle = title, modified = System.currentTimeMillis()))
        }
    }

    override suspend fun setBookProfile(entry: BookEntry, profileId: String?) = withContext(ioDispatcher) {
        bookRepository.storageLock.withLock {
            val metadata = bookRepository.loadMetadata(entry.root)?.takeIf { it.id == entry.metadata.id } ?: return@withLock
            bookRepository.saveMetadata(entry.root, metadata.copy(profileId = profileId))
        }
    }

    override suspend fun updateViewSettings(transform: (BookshelfSettings) -> BookshelfSettings) =
        settingsRepository.update(transform)

    override suspend fun syncBook(
        entry: BookEntry,
        direction: SyncDirection?,
        syncStats: Boolean,
        statsSyncMode: StatisticsSyncMode,
        syncAudioBook: Boolean,
    ): SyncResult = withContext(ioDispatcher) {
        syncManager.syncBook(
            entry = entry,
            direction = direction,
            syncStats = syncStats,
            statsSyncMode = statsSyncMode,
            syncAudioBook = syncAudioBook,
            syncBookData = syncSettingsRepository.settings.first().uploadBooks,
        )
    }

    private suspend fun importedMetadata(root: File, parsedBook: EpubBook, previous: BookMetadata?, epub: String) =
        BookMetadata(
            id = previous?.id?.takeIf { it.isUuidString() } ?: UUID.randomUUID().toString(),
            title = parsedBook.title,
            cover = if (previous?.epubRemoved == true) bookRepository.restoreImportedCover(root, parsedBook, previous)
                else bookRepository.metadataCoverPath(root, parsedBook),
            folder = root.name,
            lastAccess = bookRepository.currentAppleReferenceDateSeconds(),
            renamedTitle = previous?.renamedTitle,
            seriesMembershipId = previous?.seriesMembershipKey,
            seriesVolumeOverride = previous?.seriesVolumeOverride,
            completed = previous?.completed,
            epub = epub,
            profileId = previous?.profileId,
            bookLanguage = previous?.bookLanguage ?: parsedBook.language,
            author = parsedBook.author?.trim(),
            epubAuthorChecked = true,
        )

    private suspend fun prewarmBookCover(root: File) {
        try {
            val metadata = bookRepository.loadMetadata(root) ?: return
            val cover = bookRepository.coverFile(BookEntry(root, metadata)) ?: return
            bookCoverThumbnailStore.thumbnail(cover.toBookCoverSource(), requestedMaxDimensionPx = 768)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Cover prewarming is opportunistic and must not make a successful import fail.
        }
    }

    private suspend fun loadRemoteBookEntries(localEntries: List<BookEntry>): List<RemoteBookEntry> {
        val syncSettings = syncSettingsRepository.settings.first()
        val authStatus = driveAuthorizer.status()
        if (!shouldLoadRemoteBooks(syncSettings, authStatus)) return emptyList()
        val localDriveNames = localEntries
            .filterNot { bookRepository.isIncompleteTtuImportDestination(it) }
            .mapTo(mutableSetOf()) { entry -> TtuSyncRules.sanitizeTtuFilename(entry.metadata.title ?: entry.displayTitle) }
        return runCatching { loadRemoteBooksOnce(drive, localDriveNames) }
            .recoverCatching { error ->
                if (error !is GoogleDriveApiException || !error.isStaleCacheError) throw error
                drive.clearCache()
                loadRemoteBooksOnce(drive, localDriveNames)
            }
            .getOrThrow()
    }

    private suspend fun importRemoteSidecars(
        entry: BookEntry,
        remote: RemoteBookEntry,
        syncStats: Boolean,
        syncAudioBook: Boolean,
    ) {
        remote.syncFiles.progress?.let { file ->
            val progress = remoteJson.decodeFromString(TtuProgress.serializer(), drive.downloadFile(file.id).decodeToString())
            val bookInfo = bookRepository.loadBookInfo(entry.root) ?: return@let
            val resolved = bookInfo.resolveTtuCharacterPosition(progress.exploredCharCount)
            bookRepository.saveBookmark(
                entry.root,
                Bookmark(
                    chapterIndex = resolved?.spineIndex ?: 0,
                    progress = resolved?.progress ?: 0.0,
                    characterCount = progress.exploredCharCount,
                    lastModified = TtuSyncRules.unixMillisToAppleReferenceSeconds(progress.lastBookmarkModified),
                ),
            )
        }
        if (syncStats) {
            remote.syncFiles.statistics?.let { file ->
                val stats = remoteJson.decodeFromString(ListSerializer(moe.antimony.hoshi.epub.ReadingStatistics.serializer()), drive.downloadFile(file.id).decodeToString())
                bookRepository.statisticsStore.importHistory(entry.root, stats)
            }
        }
        if (syncAudioBook) {
            remote.syncFiles.audioBook?.let { file ->
                val audioBook = remoteJson.decodeFromString(TtuAudioBook.serializer(), drive.downloadFile(file.id).decodeToString())
                val existing = bookRepository.loadSasayakiPlayback(entry.root) ?: moe.antimony.hoshi.epub.SasayakiPlaybackData(lastPosition = 0.0)
                bookRepository.saveSasayakiPlayback(entry.root, existing.copy(lastPosition = audioBook.playbackPosition))
            }
        }
    }

    private suspend fun readerBookId(root: File): String =
        bookRepository.loadMetadata(root)?.id ?: root.name

    private fun releasePersistedSasayakiAudioUri(uriString: String) {
        contentResolver.releasePersistableUriPermission(
            Uri.parse(uriString),
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}

internal fun renameShelfList(
    shelves: List<BookShelf>,
    oldName: String,
    newName: String,
): List<BookShelf> {
    val trimmedName = newName.trim().syncKey()
    val currentName = oldName.syncKey()
    if (trimmedName.isEmpty() || trimmedName == currentName) {
        return shelves
    }
    if (shelves.none { it.name.syncKey() == currentName }) {
        return shelves
    }
    if (shelves.any { it.name.syncKey() == trimmedName }) {
        return shelves
    }
    return shelves.map { shelf ->
        if (shelf.name.syncKey() == currentName) {
            shelf.copy(name = trimmedName)
        } else {
            shelf
        }
    }
}

internal fun createShelfAndMoveBooksList(
    shelves: List<BookShelf>,
    name: String,
    bookIds: Set<String>,
): List<BookShelf>? {
    val trimmedName = name.trim().syncKey()
    if (trimmedName.isEmpty() || bookIds.isEmpty() || shelves.any { it.name.syncKey() == trimmedName }) {
        return null
    }
    val updatedShelves = shelves.map { shelf ->
        shelf.copy(bookIds = shelf.bookIds.filterNot { it in bookIds })
    }
    return updatedShelves + BookShelf(name = trimmedName, bookIds = bookIds.toList())
}

private val remoteJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun shouldLoadRemoteBooks(syncSettings: moe.antimony.hoshi.features.sync.SyncSettings, authStatus: DriveAuthStatus): Boolean =
    syncSettings.enabled && syncSettings.provider == SyncProvider.Ttu && authStatus is DriveAuthStatus.Connected

internal suspend fun loadRemoteBooksOnce(
    drive: DriveSyncDataSource,
    localDriveNames: Set<String>,
): List<RemoteBookEntry> {
    val rootFolderId = drive.findRootFolder()
    val folders = drive.listBooks(rootFolderId)
        .filterNot { folder -> folder.name in localDriveNames }
    val syncFilesByFolder = drive.listSyncFiles(folders.map { it.id })
    return folders.mapNotNull { folder ->
        val syncFiles = syncFilesByFolder[folder.id] ?: return@mapNotNull null
        if (syncFiles.bookData == null) return@mapNotNull null
        RemoteBookEntry(
            id = folder.id,
            folderId = folder.id,
            folderName = folder.name,
            title = TtuSyncRules.desanitizeTtuFilename(folder.name),
            syncFiles = syncFiles,
        )
    }.sortedWith(compareByIosLikeTitle { it.title })
}

internal fun List<RemoteBookEntry>.sortedRemoteBooks(sortOption: BookSortOption, sortReversed: Boolean): List<RemoteBookEntry> {
    val order = when (sortOption) {
        BookSortOption.Recent -> compareByDescending<RemoteBookEntry> { it.lastAccessMillis ?: Long.MIN_VALUE }
        BookSortOption.Title -> compareByIosLikeTitle<RemoteBookEntry> { it.title }
    }
    return sortedWith(if (sortReversed) order.reversed() else order)
}

private fun <T> compareByIosLikeTitle(selector: (T) -> String): Comparator<T> {
    val collator = Collator.getInstance(Locale.getDefault()).apply {
        strength = Collator.PRIMARY
        decomposition = Collator.CANONICAL_DECOMPOSITION
    }
    return Comparator { left, right ->
        val leftTitle = selector(left)
        val rightTitle = selector(right)
        compareIosLikeTitle(leftTitle, rightTitle, collator).takeIf { it != 0 }
            ?: String.CASE_INSENSITIVE_ORDER.compare(leftTitle, rightTitle)
    }
}

private fun compareIosLikeTitle(left: String, right: String, collator: Collator): Int {
    var leftIndex = 0
    var rightIndex = 0
    while (leftIndex < left.length && rightIndex < right.length) {
        val leftDigit = left[leftIndex].isDigit()
        val rightDigit = right[rightIndex].isDigit()
        if (leftDigit && rightDigit) {
            val leftEnd = left.nextDigitRunEnd(leftIndex)
            val rightEnd = right.nextDigitRunEnd(rightIndex)
            val leftNumber = left.substring(leftIndex, leftEnd).trimStart('0').ifEmpty { "0" }
            val rightNumber = right.substring(rightIndex, rightEnd).trimStart('0').ifEmpty { "0" }
            leftNumber.length.compareTo(rightNumber.length).takeIf { it != 0 }?.let { return it }
            leftNumber.compareTo(rightNumber).takeIf { it != 0 }?.let { return it }
            leftIndex = leftEnd
            rightIndex = rightEnd
        } else {
            val leftEnd = if (leftDigit) left.nextDigitRunEnd(leftIndex) else left.nextTextRunEnd(leftIndex)
            val rightEnd = if (rightDigit) right.nextDigitRunEnd(rightIndex) else right.nextTextRunEnd(rightIndex)
            collator.compare(left.substring(leftIndex, leftEnd), right.substring(rightIndex, rightEnd))
                .takeIf { it != 0 }
                ?.let { return it }
            leftIndex = leftEnd
            rightIndex = rightEnd
        }
    }
    return (left.length - leftIndex).compareTo(right.length - rightIndex)
}

private fun String.nextDigitRunEnd(start: Int): Int {
    var index = start
    while (index < length && this[index].isDigit()) index += 1
    return index
}

private fun String.nextTextRunEnd(start: Int): Int {
    var index = start
    while (index < length && !this[index].isDigit()) index += 1
    return index
}

internal suspend fun loadRemoteCoverSources(
    remoteEntries: List<RemoteBookEntry>,
    cacheDir: File,
    downloadCoverTo: suspend (
        cover: moe.antimony.hoshi.features.sync.DriveFile,
        destination: File,
        progress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    ) -> Unit,
): Map<String, BookCoverSource> = coroutineScope {
    val coverCache = googleDriveCoverCacheDirectory(cacheDir).also { it.mkdirs() }
    remoteEntries.map { entry ->
        async {
            val cover = entry.syncFiles.cover ?: return@async null
            val extension = cover.name.substringAfterLast('.', "jpg").ifBlank { "jpg" }
            val cached = coverCache.resolve("${cover.id}.$extension")
            runCatching {
                if (!cached.isFile) {
                    val temp = coverCache.resolve(".${cover.id}-${UUID.randomUUID()}.tmp")
                    try {
                        downloadCoverTo(cover.withIosThumbnailSize(), temp) { _, _ -> }
                        if (!temp.renameTo(cached)) {
                            temp.copyTo(cached, overwrite = true)
                            temp.delete()
                        }
                    } catch (error: Throwable) {
                        temp.delete()
                        cached.delete()
                        throw error
                    }
                }
                entry.id to cached.toBookCoverSource()
            }.getOrNull()
        }
    }.awaitAll().filterNotNull().toMap()
}

private fun moe.antimony.hoshi.features.sync.DriveFile.withIosThumbnailSize(): moe.antimony.hoshi.features.sync.DriveFile =
    copy(thumbnailLink = thumbnailLink?.replace(Regex("""=s\d+$"""), "=s768"))

internal suspend fun loadBookshelfBookSnapshot(
    entry: BookEntry,
    bookRepository: BookRepository,
    canDeleteLocalCopy: (BookEntry) -> Boolean = { false },
): BookshelfBookSnapshot? {
    bookRepository.awaitReaderSaves(entry.root)
    return bookRepository.storageLock.withLock {
        val metadata = bookRepository.loadMetadata(entry.root) ?: return@withLock null
        if (metadata.id != entry.metadata.id) return@withLock null
        val current = entry.copy(metadata = metadata)
        BookshelfBookSnapshot(
            current,
            bookRepository.readingStateWithLockedMetadata(entry.root, metadata),
            bookRepository.coverFile(current)?.toBookCoverSource(),
            canDeleteLocalCopy(current),
        )
    }
}

internal suspend fun loadBookCoverSourcesById(
    entries: List<BookEntry>,
    bookRepository: BookRepository,
): Map<String, BookCoverSource> =
    entries.mapNotNull { entry ->
        bookRepository.coverFile(entry)?.toBookCoverSource()?.let { source ->
            entry.metadata.id to source
        }
    }.toMap()

internal fun File.toBookCoverSource(): BookCoverSource =
    BookCoverSource(
        path = absolutePath,
        cacheKey = "$absolutePath:${lastModified()}:${length()}",
    )

internal suspend fun loadBookReadingStatesById(
    entries: List<BookEntry>,
    bookRepository: BookRepository,
    counts: BookInfoCountCache? = null,
): Map<String, BookReadingState> = entries.associate { entry ->
    entry.metadata.id to bookRepository.loadReadingState(entry.root, counts)
}
