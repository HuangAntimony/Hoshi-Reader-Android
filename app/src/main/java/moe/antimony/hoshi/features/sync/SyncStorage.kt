package moe.antimony.hoshi.features.sync

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import moe.antimony.hoshi.di.FilesDir
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.epub.discoverBook
import moe.antimony.hoshi.epub.preservingLocalSeries
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookEpubFile
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.EpubBookParser
import moe.antimony.hoshi.epub.Bookmark
import moe.antimony.hoshi.epub.ReadingSessions
import moe.antimony.hoshi.epub.ShelfChange
import moe.antimony.hoshi.epub.readBookEpubFile
import moe.antimony.hoshi.epub.SasayakiPlaybackData
import moe.antimony.hoshi.epub.writeBookJson
import moe.antimony.hoshi.epub.writeBookCoverThumbnail
import moe.antimony.hoshi.features.sasayaki.SasayakiTranscriptStore

@Singleton
class SyncStorage @Inject constructor(
    @param:FilesDir private val filesDir: File,
    private val books: BookRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val epubParser: EpubBookParser = EpubBookParser(),
) {
    private val mutableRecords = MutableStateFlow(SyncState())
    val records = mutableRecords.asStateFlow()
    var state: SyncState
        get() = mutableRecords.value
        private set(value) { mutableRecords.value = value }
    private var loaded = false
    private val sidecars get() = books.sidecarDataSource
    private val statistics get() = books.statisticsStore
    private val booksDirectory get() = filesDir.resolve("Books")
    private val revision = MutableStateFlow(0)
    val booksChanged = revision.asStateFlow()
    private val libraryRevision = MutableStateFlow(0)
    internal val bookshelfChanged = libraryRevision.asStateFlow()
    private val downloadedBookChanges = MutableSharedFlow<BookEntry>(extraBufferCapacity = 32)
    internal val downloadedBooks = downloadedBookChanges.asSharedFlow()
    private val deletedSessions = MutableSharedFlow<String>(extraBufferCapacity = 32)
    internal val deletedSessionFolders = deletedSessions.asSharedFlow()
    private val localOrderChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val shelfOrderChanged = localOrderChanges.asSharedFlow()
    var onChange: (() -> Unit)? = null
    var syncEnabled: (suspend () -> Boolean)? = null
    var applyReaderState: (suspend (key: String, book: SyncBook, bookmarkChanged: Boolean, audiobookChanged: Boolean, highlightsChanged: Boolean) -> Unit)? = null

    init {
        statistics.onSave = { folder, sessions -> handleSessionsChange(folder.syncKey(), sessions) }
        books.onBookChange = { key, fileType ->
            transaction {
                handleBookChange(key)
                if (fileType != null) {
                    markFileChanged(key, fileType)
                    saveChanges(false)
                }
            }
        }
        books.onShelvesChange = ::handleShelvesChange
    }

    suspend fun <T> transaction(action: suspend () -> T): T = withContext(ioDispatcher) {
        books.storageLock.withLock {
            if (!loaded) reload()
            action()
        }
    }

    suspend fun reload() = withContext(ioDispatcher) {
        val file = booksDirectory.resolve(".sync.json")
        state = if (file.isFile) runCatching { SyncFormat.json.decodeFromString<SyncState>(file.readText()) }.getOrDefault(SyncState()) else SyncState()
        loaded = true
    }

    suspend fun save() = withContext(ioDispatcher) {
        writeBookJson(booksDirectory.resolve(".sync.json"), SyncFormat.json.encodeToString(state))
    }

    suspend fun saveChanges(booksChanged: Boolean = true) {
        save()
        if (booksChanged) notifyBooksChanged()
        onChange?.invoke()
    }

    fun notifyBooksChanged() {
        revision.update { it + 1 }
        libraryRevision.update { it + 1 }
    }

    internal fun notifySessionsDeleted(folder: String) {
        if (!deletedSessions.tryEmit(folder.syncKey())) libraryRevision.update { it + 1 }
    }

    internal fun notifyBookDownloaded(entry: BookEntry) {
        revision.update { it + 1 }
        if (!downloadedBookChanges.tryEmit(entry)) libraryRevision.update { it + 1 }
    }

    suspend fun updateRecord(key: String, transform: (SyncRecord) -> SyncRecord) = transaction {
        state = state.copy(books = state.books + (key to transform(state.books.getValue(key))))
    }

    suspend fun removeRecord(key: String) = transaction {
        state = state.copy(books = state.books - key)
    }

    suspend fun setShelvesPending(pending: Boolean) = transaction {
        state = state.copy(shelvesPending = pending)
    }

    suspend fun markPending(key: String) = transaction {
        if (!state.books.getValue(key).pending) {
            updateRecord(key) { it.copy(pending = true) }
            save()
        }
        onChange?.invoke()
    }

    suspend fun resetSyncState() = transaction {
        state = state.copy(books = state.books.filterKeys { books.loadMetadata(resolveBookDirectory(it)) != null })
        for ((key, record) in state.books) {
            val root = bookDirectory(key)
            val metadata = books.loadMetadata(root)
            val archived = metadata == null
            val removal = metadata?.let(record::unappliedEpubRemoval)
            if (metadata != null && metadata.epub == null && removal != null) {
                removeEpubPayload(root, metadata)
                sidecars.saveMetadata(root, metadata.copy(epubRemoved = true))
            }
            val files = if (metadata?.epubRemoved == true || removal != null) {
                val modified = maxOf(record.sources[SyncFileType.epub] ?: 0L, record.files[SyncFileType.epub]?.modified ?: 0L)
                mapOf(SyncFileType.epub to Timestamped<String?>(modified, null))
            } else emptyMap()
            updateRecord(key) { record.copy(generation = if (archived) 0 else 1, deleted = archived, files = files, attached = false, pending = true) }
        }
        setShelvesPending(true)
        saveChanges()
    }

    suspend fun hasData(): Boolean = transaction {
        if (books.loadShelfList().values.any { it.value != null }) return@transaction true
        bookDirectoryCandidates().any { root ->
            val metadata = books.loadMetadata(root) ?: return@any false
            if (metadata.completed?.value != null) return@any true
            if (root.parentFile!!.name == "statistics_archive") statistics.loadSessions(root).values.any { it.value != null }
            else metadata.epub != null || metadata.epubRemoved || state.books[root.name.syncKey()]?.unappliedEpubRemoval(metadata) != null
        }
    }

    suspend fun removeDeletionRecords() = transaction {
        val cleared = mutableListOf<File>()
        val retainedBookKeys = mutableSetOf<String>()
        for (root in bookDirectories()) {
            val archived = root.parentFile!!.name == "statistics_archive"
            val sessions = statistics.loadSessions(root)
            val liveSessions = sessions.filterValues { it.value != null }
            if (archived && liveSessions.isEmpty() && books.loadMetadata(root)?.completed?.value == null) {
                cleared += root
                continue
            }
            retainedBookKeys += root.name.syncKey()
            if (liveSessions.size != sessions.size) statistics.applySessions(root, liveSessions)
            if (archived) continue

            val highlights = sidecars.loadHighlightRecords(root)
            val liveHighlights = highlights.filterValues { it.value != null }
            if (liveHighlights.size != highlights.size) sidecars.saveHighlightRecords(root, liveHighlights)
            val metadata = books.loadMetadata(root)
            val shelves = metadata?.shelves
            if (shelves != null && shelves.any { !it.value.value }) {
                sidecars.saveMetadata(root, metadata.copy(shelves = shelves.filterValues { it.value }))
            }
        }
        val shelves = books.loadShelfList()
        val liveShelves = shelves.filterValues { it.value != null }
        if (liveShelves != shelves) books.saveShelfList(liveShelves)
        val orders = books.loadShelfOrders()
        val liveOrders = orders.filterValues { it.value != null }
        if (liveOrders != orders) sidecars.saveShelfOrders(booksDirectory, liveOrders)
        state = state.copy(
            // A previous deletion may have removed the archive but left its sync record.
            books = state.books.filter { (key, record) -> !record.deleted || key in retainedBookKeys },
            shelvesPending = state.shelvesPending || liveShelves.isNotEmpty() || liveOrders.isNotEmpty(),
        )
        save()
        cleared.forEach { it.deleteRecursively() }
    }

    suspend fun prepareLibrary() = transaction {
        val empty = mutableListOf<File>()
        for (root in bookDirectoryCandidates()) {
            val archived = root.parentFile!!.name == "statistics_archive"
            // Existing live records need no preparation; avoid decoding their metadata again.
            val key = root.name.syncKey()
            val record = state.books[key]
            if (!archived && record != null) {
                // Older shelf loaders could recreate a deleted book's directory. Reapply
                // its state on the next sync even when the remote version is unchanged.
                if (record.deleted && root.isDirectory) updateRecord(key) { it.copy(pending = true) }
                continue
            }
            val metadata = discoverBook { books.loadMetadata(root) } ?: continue
            prepareBook(root)
            // Live sessions are read/migrated when syncing the book, not during startup.
            if (archived && metadata.completed == null && statistics.loadSessions(root).isEmpty()) empty += root
        }
        books.loadShelfList()
        save()
        empty.forEach { it.deleteRecursively() }
    }

    suspend fun prepareBook(root: File) = transaction {
        val key = root.name.syncKey()
        if (state.books[key] != null) return@transaction
        val archived = root.parentFile!!.name == "statistics_archive"
        var record = SyncRecord(generation = if (archived) 0 else 1, deleted = archived)
        if (!archived && books.loadMetadata(root)?.epubRemoved == true) {
            val stamp = System.currentTimeMillis()
            record = record.copy(files = mapOf(SyncFileType.epub to Timestamped(stamp, null)), sources = mapOf(SyncFileType.epub to stamp))
        }
        for (type in SyncFileType.entries) {
            if (sourceURL(key, type) != null) record = record.copy(sources = record.sources + (type to System.currentTimeMillis()))
        }
        state = state.copy(books = state.books + (key to record))
    }

    suspend fun loadBook(key: String, remote: SyncBook? = null): SyncBook? = transaction {
        val root = resolveBookDirectory(key)
        val metadata = books.loadMetadata(root)?.let { stored ->
            val pendingStamp = state.books[key]?.unappliedEpubRemoval(stored)
            when {
                stored.epubRemoved && stored.epub != null -> finishEpubRemoval(root, stored, resuming = true)
                stored.epub == null && pendingStamp != null -> applyStoredEpubRemoval(root, stored, pendingStamp)
                else -> stored
            }
        }
        val record = state.books[key] ?: return@transaction null
        if (metadata == null) {
            return@transaction if (remote != null && record.deleted) SyncBook(record.generation, true, remote.metadata, characterCount = remote.characterCount, files = record.files, completed = remote.completed) else null
        }
        var book = SyncBook(
            generation = record.generation,
            deleted = record.deleted,
            metadata = Timestamped(metadata.modified ?: 0, SyncMetadata(metadata.displayTitle, metadata.author)),
            characterCount = maxOf(metadata.characterCount ?: 0, books.loadBookInfo(root)?.characterCount ?: 0),
            files = record.files,
            sessions = statistics.loadSessions(root),
            completed = metadata.completed,
        )
        if (!record.deleted) {
            val bookmark = books.loadBookmark(root)
            val playback = books.loadSasayakiPlayback(root)
            book = book.copy(
                bookmark = bookmark?.let { Timestamped(it.lastModified?.appleDateMilliseconds() ?: DistantPast, SyncBookmark(it.characterCount)) },
                audiobook = playback?.let { Timestamped(it.modified ?: 0, SyncPlayback(it.lastPosition, it.delay, it.rate.toDouble())) },
                highlights = books.loadHighlightRecords(root).mapValues { (_, change) -> change.replacing(change.value?.let(::SyncHighlight)) },
                shelves = metadata.shelves.orEmpty(),
            )
        }
        book
    }

    suspend fun applyBook(key: String, book: SyncBook) = transaction {
        val oldRecord = state.books[key]
        val bookURL = bookDirectory(key)
        val existing = books.loadMetadata(bookURL)
        val folder = existing?.folder ?: bookURL.name
        var changed = existing != null && (book.deleted || oldRecord?.generation != book.generation)
        if (book.deleted && existing != null) {
            statistics.archiveBook(bookURL)
            bookURL.deleteRecursively()
        }
        val root = bookDirectory(folder, book.deleted)
        val stored = book.deleted && book.sessions.isEmpty() && book.completed == null
        val oldMetadata = books.loadMetadata(root)
        val published = book.files[SyncFileType.epub]
        val localSource = oldRecord?.sources?.get(SyncFileType.epub) ?: Long.MIN_VALUE
        val epubRemoved = !book.deleted && when {
            published == null -> oldMetadata?.epubRemoved == true
            published.modified < localSource -> oldMetadata?.epubRemoved == true
            published.modified == localSource && oldMetadata?.epub != null -> false
            else -> published.value == null
        }
        val evictEpub = !book.deleted && oldMetadata?.epub != null && oldRecord?.generation == book.generation &&
            oldRecord.hasSupersededEpubCache(published)
        if (evictEpub) {
            removeCachedEpub(root, oldMetadata)
        } else if (epubRemoved && oldMetadata?.epubRemoved != true) {
            removeEpubPayload(root, oldMetadata)
        }
        val title = oldMetadata?.title ?: book.metadata.value.title
        val sameBook = oldMetadata?.takeIf {
            oldRecord == null || oldRecord.generation == book.generation ||
                (!oldRecord.attached && !oldRecord.deleted && !book.deleted)
        }
        val metadata = BookMetadata(
            id = oldMetadata?.id ?: UUID.randomUUID().toString().uppercase(),
            title = title,
            author = book.metadata.value.author?.takeUnless(String::isBlank) ?: sameBook?.author,
            epubAuthorChecked = !evictEpub && sameBook?.epubAuthorChecked == true,
            epub = oldMetadata?.epub.takeUnless { epubRemoved || evictEpub },
            epubRemoved = epubRemoved,
            cover = oldMetadata?.cover,
            folder = oldMetadata?.folder ?: folder,
            lastAccess = if (!book.deleted && book.bookmark != null) maxOf(oldMetadata?.lastAccess ?: DistantPast.appleDateSeconds(), book.bookmark.modified.appleDateSeconds()) else oldMetadata?.lastAccess ?: DistantPast.appleDateSeconds(),
            renamedTitle = book.metadata.value.title.takeIf { it != title },
            modified = book.metadata.modified,
            characterCount = book.characterCount,
            completed = book.completed,
            shelves = book.shelves.takeUnless { book.deleted },
            profileId = oldMetadata?.profileId,
            bookLanguage = oldMetadata?.bookLanguage,
            seriesMembershipId = oldMetadata?.seriesMembershipId,
            seriesVolumeOverride = oldMetadata?.seriesVolumeOverride,
        )
        if (!stored && metadata != oldMetadata) {
            sidecars.saveMetadata(root, metadata)
            changed = true
        }
        var record = (state.books[key] ?: SyncRecord(book.generation, book.deleted)).copy(
            generation = book.generation, deleted = book.deleted, files = book.files, attached = true,
        )
        if (evictEpub) {
            record = record.copy(sources = record.sources - SyncFileType.epub)
        } else if (epubRemoved && published != null && published.value == null && published.modified > localSource) {
            record = record.copy(sources = record.sources + (SyncFileType.epub to published.modified))
        }
        if (statistics.loadSessions(root) != book.sessions) {
            statistics.applySessions(root, book.sessions)
            changed = true
        }
        if (!book.deleted) {
            statistics.restore(folder)
            var bookmark = books.loadBookmark(root)
            val bookmarkChanged = book.bookmark?.let { bookmark?.characterCount != it.value.characterCount } ?: false
            book.bookmark?.let { change ->
                val modified = bookmark?.lastModified?.appleDateMilliseconds() ?: DistantPast
                if (bookmarkChanged) {
                    changed = true
                    val position = books.loadBookInfo(root)?.resolveTtuCharacterPosition(change.value.characterCount)
                    bookmark = Bookmark(position?.spineIndex ?: 0, position?.progress ?: 0.0, change.value.characterCount)
                }
                if (bookmarkChanged || modified != change.modified) sidecars.saveBookmark(root, bookmark!!.copy(lastModified = change.modified.appleDateSeconds()))
            }
            val storedHighlights = books.loadHighlightRecords(root).mapValues { (_, change) -> change.replacing(change.value?.let(::SyncHighlight)) }
            val highlightsChanged = (storedHighlights.keys + book.highlights.keys).any { storedHighlights[it]?.value != book.highlights[it]?.value }
            if (storedHighlights != book.highlights) {
                sidecars.saveHighlightRecords(root, book.highlights.mapValues { (id, change) -> change.replacing(change.value?.highlight(id)) })
            }
            var audiobookChanged = false
            book.audiobook?.let { change ->
                val playback = books.loadSasayakiPlayback(root) ?: SasayakiPlaybackData(0.0)
                val value = change.value
                // Compare with the persisted snapshot under the storage lock, not the live
                // player, which may have advanced while this local snapshot was reconciled.
                audiobookChanged = playback.lastPosition != value.lastPosition || playback.delay != value.delay || playback.rate != value.rate.toFloat()
                if (playback.modified != change.modified || audiobookChanged) {
                    sidecars.saveSasayakiPlayback(root, playback.copy(lastPosition = value.lastPosition, delay = value.delay, rate = value.rate.toFloat(), modified = change.modified))
                }
            }
            applyReaderState?.invoke(key, book, bookmarkChanged, audiobookChanged, highlightsChanged)
        } else {
            record = record.copy(sources = record.sources - SyncFileType.epub - SyncFileType.sasayaki)
            if (oldRecord?.deleted != true || oldRecord.generation != book.generation) {
                record = record.copy(sources = record.sources - SyncFileType.cover)
            }
        }
        state = state.copy(books = state.books + (key to record))
        clearUnusedCover(key, book.sessions)
        if (state.books[key] != oldRecord) save()
        if (stored) root.deleteRecursively()
        if (changed) notifyBooksChanged()
    }

    suspend fun handleBookImport(book: BookMetadata, root: File, publishToBookshelf: Boolean = true) = transaction {
        val key = book.folder!!.syncKey()
        val archive = bookDirectory(key, true)
        if (books.loadMetadata(archive) != null) prepareBook(archive)
        state.books[key]?.takeIf { it.deleted }?.let { old ->
            updateRecord(key) {
                SyncRecord(maxOf(1, old.generation + 1), false, attached = old.attached || old.generation > 0, cleanup = old.cleanup + old.generation)
            }
        }
        sidecars.saveMetadata(root, book.preservingLocalSeries(books.loadMetadata(root)).copy(modified = System.currentTimeMillis()))
        statistics.restore(book.folder)
        prepareBook(root)
        for (type in SyncFileType.entries) if (sourceURL(key, type) != null) markFileChanged(key, type)
        updateRecord(key) { it.copy(pending = true, cleanup = it.cleanup + it.generation) }
        save()
        notifyLocalFileEdit(publishToBookshelf)
        onChange?.invoke()
    }

    internal suspend fun removeBookEpub(entry: BookEntry, expected: BookEpubFile? = null): Boolean = books.workRegistry.delete(entry.root) {
        transaction {
            val root = entry.root
            val metadata = books.loadMetadata(root) ?: return@transaction false
            if (metadata.id != entry.metadata.id || metadata.epub == null) return@transaction false
            if (!metadata.epubRemoved && (metadata.completed?.value == null || metadata.epub != entry.metadata.epub)) return@transaction false
            if (expected != null && !metadata.epubRemoved && books.epubFile(root, metadata)?.readBookEpubFile() != expected) return@transaction false
            prepareBook(root)
            // Keep the exact payload path until cleanup completes. On interruption, a shelf
            // load or sync resumes this intent before publishing the book again.
            val removing = metadata.copy(epubRemoved = true)
            if (!metadata.epubRemoved) sidecars.saveMetadata(root, removing)
            finishEpubRemoval(root, removing, resuming = metadata.epubRemoved, publishToBookshelf = false)
            true
        }
    }

    /** Also projects file tombstones cached by Android versions predating EPUB removal. */
    suspend fun reconcileEpubRemovals(entries: List<BookEntry>): List<BookEntry> {
        fun needsRecovery(entry: BookEntry) = entry.metadata.epubRemoved && entry.metadata.epub != null ||
            state.books[entry.root.name.syncKey()]?.unappliedEpubRemoval(entry.metadata) != null
        val pending = transaction { entries.filter(::needsRecovery).toSet() }
        if (pending.isEmpty()) return entries
        return entries.mapNotNull { entry ->
            if (entry !in pending) return@mapNotNull entry
            books.workRegistry.delete(entry.root) {
                transaction {
                    val metadata = books.loadMetadata(entry.root) ?: return@transaction null
                    if (metadata.id != entry.metadata.id) return@transaction entry.copy(metadata = metadata)
                    val stamp = state.books[entry.root.name.syncKey()]?.unappliedEpubRemoval(metadata)
                    entry.copy(metadata = when {
                        metadata.epubRemoved && metadata.epub != null -> finishEpubRemoval(entry.root, metadata, resuming = true)
                        stamp != null -> applyStoredEpubRemoval(entry.root, metadata, stamp)
                        else -> metadata
                    })
                }
            }
        }
    }

    private suspend fun applyStoredEpubRemoval(root: File, metadata: BookMetadata, stamp: Long): BookMetadata {
        val key = root.name.syncKey()
        removeEpubPayload(root, metadata)
        val removed = metadata.copy(epub = null, epubRemoved = true)
        sidecars.saveMetadata(root, removed)
        updateRecord(key) { record ->
            record.copy(files = record.files + (SyncFileType.epub to Timestamped(stamp, null)),
                sources = record.sources + (SyncFileType.epub to stamp), pending = true, cleanup = record.cleanup + record.generation)
        }
        saveChanges()
        return removed
    }

    private suspend fun finishEpubRemoval(
        root: File,
        metadata: BookMetadata,
        resuming: Boolean,
        publishToBookshelf: Boolean = true,
    ): BookMetadata {
        val key = root.name.syncKey()
        prepareBook(root)
        val cover = books.coverFile(BookEntry(root, metadata))
        val archivedCover = root.resolve("cover_archived.jpg")
        val coverChanged = cover != null && cover.canonicalFile != archivedCover.canonicalFile &&
            try { writeBookCoverThumbnail(cover, archivedCover, 720) } catch (_: java.io.IOException) { false }
        val recoveredCover = resuming && cover == null && metadata.cover != null && archivedCover.isFile
        markFileChanged(key, SyncFileType.epub)
        if (coverChanged) markFileChanged(key, SyncFileType.cover)
        updateRecord(key) { record ->
            val stamp = record.sources.getValue(SyncFileType.epub)
            record.copy(files = record.files + (SyncFileType.epub to Timestamped(stamp, null)), cleanup = record.cleanup + record.generation)
        }
        save()
        removeEpubPayload(root, metadata)
        if (coverChanged) Files.deleteIfExists(cover.toPath())
        val archived = metadata.copy(epub = null,
            cover = if (coverChanged || recoveredCover) "Books/${root.name}/${archivedCover.name}" else metadata.cover)
        sidecars.saveMetadata(root, archived)
        notifyLocalFileEdit(publishToBookshelf)
        onChange?.invoke()
        return archived
    }

    private suspend fun removeEpubPayload(root: File, metadata: BookMetadata?) {
        Files.deleteIfExists(root.resolve(SasayakiTranscriptStore.FileName).toPath())
        removeCachedEpub(root, metadata)
    }

    private suspend fun removeCachedEpub(root: File, metadata: BookMetadata?) {
        if (metadata?.epub != null) books.epubFile(root, metadata.copy(epubRemoved = false))?.let { epub ->
            epubParser.removePackedExtraction(epub)
            Files.deleteIfExists(epub.toPath())
        }
    }

    suspend fun deleteLocalBook(entry: BookEntry) = books.workRegistry.delete(entry.root) {
        transaction {
            val root = entry.root
            val key = root.name.syncKey()
            val metadata = books.loadMetadata(root) ?: return@transaction
            val record = state.books[key] ?: return@transaction
            if (metadata.id != entry.metadata.id || metadata.epub == null || metadata.epubRemoved ||
                metadata.epub != entry.metadata.epub || !record.hasCurrentRemoteEpub
            ) return@transaction
            withContext(NonCancellable) {
                val epub = books.epubFile(root, metadata)
                // Persist the ability to download before changing the metadata or removing the bytes.
                updateRecord(key) { it.copy(sources = it.sources - SyncFileType.epub) }
                try {
                    save()
                } catch (error: IOException) {
                    updateRecord(key) { record }
                    throw error
                }
                sidecars.saveMetadata(root, metadata.copy(epub = null))
                try {
                    epub?.let { Files.deleteIfExists(it.toPath()) }
                } catch (error: IOException) {
                    try {
                        sidecars.saveMetadata(root, metadata)
                    } catch (restoreError: IOException) {
                        error.addSuppressed(restoreError)
                    }
                    throw error
                } finally {
                    notifyLocalFileEdit(publishToBookshelf = false)
                }
            }
        }
    }

    internal suspend fun deleteBook(entry: BookEntry, beforeDelete: suspend () -> Unit = {}) =
        deleteBook(entry.root.name.syncKey(), expected = entry, beforeDelete = beforeDelete)

    suspend fun deleteBook(key: String) = deleteBook(key, expected = null)

    private suspend fun deleteBook(
        key: String,
        expected: BookEntry?,
        beforeDelete: suspend () -> Unit = {},
    ) = books.workRegistry.delete(bookDirectory(key)) {
        transaction {
            val root = bookDirectory(key)
            if (expected != null) {
                check(root.canonicalFile == expected.root.canonicalFile && books.loadMetadata(root)?.id == expected.metadata.id) {
                    "Book was replaced or removed."
                }
                beforeDelete()
                prepareBook(root)
            }
            statistics.archiveBook(root)
            val archive = bookDirectory(key, true)
            val sessions = statistics.loadSessions(archive)
            val completion = books.loadMetadata(archive)?.completed
            val stored = sessions.isEmpty() && completion == null
            // Only a book that never synced can discard session deletion records here.
            if (!state.books.getValue(key).attached && completion == null &&
                sessions.values.none { it.value != null } && syncEnabled?.invoke() != true
            ) {
                removeRecord(key)
                save()
                archive.deleteRecursively()
                check(root.deleteRecursively()) { "Could not remove the book directory." }
                notifyLocalFileEdit(publishToBookshelf = expected == null)
                return@transaction
            }
            updateRecord(key) { record ->
                record.copy(deleted = true, pending = true, cleanup = record.cleanup + record.generation,
                    files = record.files - SyncFileType.epub - SyncFileType.sasayaki,
                    sources = record.sources - SyncFileType.epub - SyncFileType.sasayaki)
            }
            saveChanges(booksChanged = expected == null)
            check(root.deleteRecursively()) { "Could not remove the book directory." }
            if (stored) archive.deleteRecursively()
            clearUnusedCover(key)
            saveChanges(booksChanged = false)
            notifyLocalFileEdit(publishToBookshelf = expected == null)
        }
    }

    private fun notifyLocalFileEdit(publishToBookshelf: Boolean) {
        // The bookshelf command publishes its affected entries. Other observers still need invalidation.
        if (publishToBookshelf) notifyBooksChanged() else revision.update { it + 1 }
    }

    suspend fun handleBookChange(folder: String) = transaction {
        if (state.books[folder] == null) {
            prepareBook(resolveBookDirectory(folder))
            save()
        }
        markPending(folder)
    }

    suspend fun markFileChanged(key: String, fileType: SyncFileType) = transaction {
        updateRecord(key) { record ->
            val previous = maxOf(record.sources[fileType] ?: Long.MIN_VALUE, record.files[fileType]?.modified ?: Long.MIN_VALUE)
            val stamp = maxOf(System.currentTimeMillis(), previous + 1)
            record.copy(sources = record.sources + (fileType to stamp), pending = true)
        }
    }

    private suspend fun handleShelvesChange(change: ShelfChange) = transaction {
        setShelvesPending(true)
        saveChanges(booksChanged = change == ShelfChange.Library)
        if (change == ShelfChange.Order) localOrderChanges.tryEmit(Unit)
        Unit
    }

    suspend fun loadShelves(): SyncShelves = transaction { SyncShelves(books.loadShelfList(), books.loadShelfOrders()) }

    suspend fun applyShelves(shelves: SyncShelves) = transaction {
        val local = loadShelves()
        if (local.shelves != shelves.shelves) sidecars.saveShelfList(booksDirectory, shelves.shelves)
        if (local.orders != shelves.orders) sidecars.saveShelfOrders(booksDirectory, shelves.orders)
        if (local != shelves) notifyBooksChanged()
    }

    suspend fun sourceURL(key: String, fileType: SyncFileType): File? = transaction {
        val root = resolveBookDirectory(key)
        val metadata = books.loadMetadata(root)
        when (fileType) {
            SyncFileType.epub -> metadata?.takeUnless { it.epubRemoved }?.epub?.let { root.resolve(it) }
            SyncFileType.cover -> metadata?.let { books.coverFile(BookEntry(root, it)) }
            SyncFileType.sasayaki -> root.resolve("sasayaki_match.json").takeIf { it.isFile }
        }
    }

    suspend fun clearUnusedCover(key: String, sessions: ReadingSessions? = null) = transaction {
        val record = state.books.getValue(key)
        if (!record.deleted) return@transaction
        val root = resolveBookDirectory(key)
        if ((sessions ?: statistics.loadSessions(root)).values.all { it.value == null }) {
            val metadata = books.loadMetadata(root)
            if (metadata != null) {
                books.coverFile(BookEntry(root, metadata))?.let { cover ->
                    cover.delete()
                    sidecars.saveMetadata(root, metadata.copy(cover = null))
                }
            }
            val published = record.files[SyncFileType.cover]
            if (published?.value == null && (record.sources[SyncFileType.cover] ?: Long.MIN_VALUE) <= (published?.modified ?: Long.MIN_VALUE)) return@transaction
            val modified = System.currentTimeMillis()
            updateRecord(key) { it.copy(files = it.files + (SyncFileType.cover to Timestamped(modified, null)),
                sources = it.sources + (SyncFileType.cover to modified), cleanup = it.cleanup + it.generation, pending = true) }
        }
    }

    suspend fun removeBookFiles(key: String) = transaction {
        val root = resolveBookDirectory(key)
        books.loadMetadata(root)?.let { metadata ->
            metadata.epub?.let { root.resolve(it).delete() }
            books.coverFile(BookEntry(root, metadata))?.delete()
            listOf("bookinfo.json", "sasayaki_match.json", "sasayaki_transcript.json", "bookmark.json", "highlights.json").forEach { root.resolve(it).delete() }
            books.loadSasayakiPlayback(root)?.let { sidecars.saveSasayakiPlayback(root, it.copy(lastPosition = 0.0, delay = 0.0, rate = 1f, modified = null)) }
            sidecars.saveMetadata(root, metadata.copy(epub = null, epubRemoved = false, cover = null))
        }
        updateRecord(key) { it.copy(sources = emptyMap()) }
    }

    private fun bookDirectoryCandidates(): List<File> =
        listOf(booksDirectory, booksDirectory.resolve("statistics_archive")).flatMap { directory ->
            directory.listFiles().orEmpty().filter { it.isDirectory }
        }

    suspend fun bookDirectories(): List<File> = transaction {
        bookDirectoryCandidates().filter { books.loadMetadata(it) != null }
    }

    suspend fun bookDirectory(folder: String, archived: Boolean = false): File = withContext(ioDispatcher) {
        val directory = if (archived) booksDirectory.resolve("statistics_archive") else booksDirectory
        findSyncBookDirectory(directory, folder)
    }

    suspend fun resolveBookDirectory(folder: String): File = transaction {
        val live = bookDirectory(folder)
        if (books.loadMetadata(live) != null) live else bookDirectory(folder, true)
    }

    private suspend fun handleSessionsChange(folder: String, sessions: ReadingSessions) = transaction {
        if (state.books[folder] == null) {
            prepareBook(resolveBookDirectory(folder))
            save()
        }
        if (state.books.getValue(folder).deleted) {
            clearUnusedCover(folder, sessions)
            updateRecord(folder) { it.copy(pending = true) }
            saveChanges(false)
        } else markPending(folder)
    }

    companion object {
        const val DistantPast = -62_135_769_600_000L
    }
}

internal fun SyncRecord.unappliedEpubRemoval(metadata: BookMetadata): Long? {
    if (deleted || metadata.epubRemoved) return null
    val reference = files[SyncFileType.epub]
    val source = sources[SyncFileType.epub]
    // Desktop records an offline removal by bumping its source stamp after
    // clearing metadata.epub. Its published reference can still name the old file.
    if (metadata.epub == null && source != null && (reference == null || source > reference.modified)) return source
    if (reference == null || reference.value != null) return null
    return reference.modified.takeIf { source == null || it > source || it == source && metadata.epub == null }
}

internal fun findSyncBookDirectory(directory: File, folder: String): File {
    val key = folder.syncKey()
    val exact = directory.resolve(key)
    return exact.takeIf { it.exists() }
        ?: directory.listFiles().orEmpty().firstOrNull { it.name.syncKey() == key }
        ?: exact
}
