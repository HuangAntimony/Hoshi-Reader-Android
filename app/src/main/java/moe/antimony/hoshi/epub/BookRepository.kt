package moe.antimony.hoshi.epub

import android.content.ContentResolver
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import moe.antimony.hoshi.features.sync.Timestamped
import moe.antimony.hoshi.features.sync.SyncFormat
import moe.antimony.hoshi.features.sync.appleDateMilliseconds
import moe.antimony.hoshi.features.sync.appleDateSeconds
import moe.antimony.hoshi.features.sync.resolveTtuCharacterPosition
import moe.antimony.hoshi.features.sync.syncKey
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.di.FilesDir
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.importing.ImportFileType
import moe.antimony.hoshi.importing.validateImportFile
import moe.antimony.hoshi.features.sync.SyncFileType
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.UiText
import uniffi.hoshiepub.EpubException

@Singleton
class BookRepository private constructor(
    private val filesDir: File,
    private val ioDispatcher: CoroutineDispatcher,
    private val fileDataSource: BookFileDataSource,
    internal val sidecarDataSource: BookSidecarDataSource,
    private val clock: BookClock,
    internal val statisticsStore: BookStatisticsStore,
    internal val workRegistry: BookWorkRegistry,
    parser: EpubBookParser,
) : ReaderRouteBookRepository, SasayakiSidecarRepository {
    @Inject
    constructor(
        @FilesDir filesDir: File,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        statisticsStore: BookStatisticsStore,
        workRegistry: BookWorkRegistry,
        parser: EpubBookParser = EpubBookParser(),
    ) : this(
        filesDir = filesDir,
        ioDispatcher = ioDispatcher,
        fileDataSource = BookFileDataSource(filesDir, ioDispatcher),
        sidecarDataSource = BookSidecarDataSource(ioDispatcher, statisticsStore.storageLock),
        clock = SystemBookClock,
        statisticsStore = statisticsStore,
        workRegistry = workRegistry,
        parser = parser,
    )

    constructor(
        filesDir: File,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        workRegistry: BookWorkRegistry = BookWorkRegistry(),
    ) : this(filesDir, ioDispatcher, BookStatisticsStore(filesDir, ioDispatcher), workRegistry)

    private val importDataSource = BookImportDataSource(filesDir, fileDataSource, parser, ioDispatcher = ioDispatcher, sidecarDataSource = sidecarDataSource)
    private val pendingReaderSaves = mutableMapOf<File, MutableSet<Job>>()
    // Only discovered or imported roots, never metadata. A restore or sync can reuse the same path.
    // Protected by storageLock and rebuilt on every full discovery.
    private val knownBookRoots = mutableMapOf<String, File>()

    internal val storageLock get() = statisticsStore.storageLock
    var onBookChange: (suspend (String, moe.antimony.hoshi.features.sync.SyncFileType?) -> Unit)? = null
    internal var onShelvesChange: (suspend (ShelfChange) -> Unit)? = null

    internal suspend fun migrateCacheGroups(cacheDirectory: File, completionMarker: File) = withContext(ioDispatcher) {
        try {
            storageLock.withLock {
                withReservedBookMigrationLock {
                    migrateBookCacheGroups(fileDataSource.booksDirectory, cacheDirectory, completionMarker)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.book_storage_migration_failed), error)
        }
    }

    suspend fun loadAllBooks(): List<File> = fileDataSource.loadAllBooks()

    suspend fun loadBookEntries(): List<BookEntry> {
        val entries = discoverBookEntries()
        return withContext(ioDispatcher) { entries.sortedBooks(BookSortOption.Recent, sortReversed = false) }
    }

    // The shelf applies its confirmed sort and direction once, when it publishes this snapshot.
    internal suspend fun discoverBookEntries(): List<BookEntry> {
        val roots = discoverRoots()
        return withContext(ioDispatcher) {
            val entries = roots.mapNotNull { root -> discoverEntry(root) }
            storageLock.withLock {
                knownBookRoots.clear()
                entries.forEach { knownBookRoots.putIfAbsent(it.metadata.id, it.root) }
            }
            entries
        }
    }

    override suspend fun loadBookEntry(bookId: String): BookEntry? {
        val known = storageLock.withLock { knownBookRoots[bookId] }
        if (known != null) {
            withContext(ioDispatcher) { discoverEntry(known, bookId) }?.let { return it }
            storageLock.withLock { knownBookRoots.remove(bookId, known) }
        }
        val roots = discoverRoots()
        return withContext(ioDispatcher) {
            val entry = roots.firstNotNullOfOrNull { discoverEntry(it, bookId) } ?: return@withContext null
            storageLock.withLock { knownBookRoots[bookId] = entry.root }
            entry
        }
    }

    private suspend fun discoverRoots(): List<File> {
        discoverShelfList()
        return loadAllBooks()
    }

    // A sync or restore can replace a directory after enumeration. Only published metadata identifies a book.
    private suspend fun discoverEntry(root: File, bookId: String? = null): BookEntry? = storageLock.withLock {
        if (!root.isDirectory) return@withLock null
        val metadata = discoverBook { loadMetadata(root) } ?: return@withLock null
        if (bookId != null && metadata.id != bookId) return@withLock null
        BookEntry(root, resolveMissingAuthor(root, metadata))
    }

    suspend fun createBookDirectory(folder: String = UUID.randomUUID().toString()): File =
        fileDataSource.createBookDirectory(folder)

    suspend fun createBookDirectoryForImportedTitle(title: String): File =
        fileDataSource.createBookDirectoryForImportedTitle(title)

    internal suspend fun resolveTtuImportDestination(title: String): File = withContext(ioDispatcher) {
        fileDataSource.resolveBookDirectoryForImportedTitle(title).also { root ->
            require(root.parentFile == fileDataSource.booksDirectory.canonicalFile) { "Unsafe TTU book directory: ${root.path}" }
        }
    }

    internal suspend fun findExistingTtuImport(root: File): BookEntry? =
        loadMetadata(root)?.let { BookEntry(root, it) }?.takeUnless { isIncompleteTtuImportDestination(it) }

    internal suspend fun isIncompleteTtuImportDestination(entry: BookEntry): Boolean = withContext(ioDispatcher) {
        val (root, metadata) = entry
        // A TTU retry may encounter a placeholder left by an interrupted import.
        val fallback = BookMetadata(
            id = metadata.id,
            folder = root.name,
            lastAccess = metadata.lastAccess,
            epubAuthorChecked = metadata.epubAuthorChecked,
        )
        if (metadata != fallback || root.resolve("META-INF/container.xml").isFile) return@withContext false

        // Only TTU recovery probes the staged filename, to avoid replacing a readable archive.
        val stagedEpub = root.resolve("${root.name}.epub")
        if (Files.isSymbolicLink(stagedEpub.toPath())) return@withContext false
        if (!stagedEpub.isFile) return@withContext true
        try {
            readPackedEpubAuthor(stagedEpub)
            false
        } catch (_: EpubException) {
            true
        }
    }

    internal suspend fun publishTtuImport(staged: BookEntry): BookEntry = withContext(ioDispatcher) {
        storageLock.withLock {
            val root = resolveTtuImportDestination(requireNotNull(staged.metadata.title))
            findExistingTtuImport(root)?.let { return@withLock it }
            check(root.name == staged.metadata.folder) { "TTU book directory changed during import." }

            val backup = filesDir.resolve(".ttu-import-backup-${UUID.randomUUID()}")
            if (root.exists()) {
                check(root.isDirectory) { "TTU book destination is not a directory: ${root.path}" }
                Files.move(root.toPath(), backup.toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
            try {
                Files.move(staged.root.toPath(), root.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (error: Exception) {
                if (backup.exists()) {
                    try {
                        Files.move(backup.toPath(), root.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    } catch (rollbackError: Exception) {
                        error.addSuppressed(rollbackError)
                    }
                }
                throw error
            }
            backup.deleteRecursively()
            BookEntry(root, staged.metadata)
        }
    }

    suspend fun loadMetadata(bookRoot: File): BookMetadata? =
        sidecarDataSource.loadMetadata(bookRoot)

    suspend fun saveMetadata(bookRoot: File, metadata: BookMetadata) = storageLock.withLock {
        val old = loadMetadata(bookRoot)
        val completed = Timestamped.newest(old?.completed, metadata.completed)
        val checkedWhileEditing = old?.takeIf { it.id == metadata.id && it.epubAuthorChecked && !metadata.epubAuthorChecked }
        val updated = metadata.preservingLocalSeries(old).copy(
            completed = completed,
            author = if (metadata.author.isNullOrBlank() && checkedWhileEditing != null) checkedWhileEditing.author else metadata.author,
            epubAuthorChecked = metadata.epubAuthorChecked || checkedWhileEditing != null,
        )
        val changed = old != null && (old.displayTitle != updated.displayTitle || old.author != updated.author)
        sidecarDataSource.saveMetadata(bookRoot, updated)
        if (old?.id != updated.id || old.displayTitle != updated.displayTitle ||
            old.cover != updated.cover || old.epubRemoved != updated.epubRemoved
        ) {
            statisticsStore.invalidateSnapshot()
        }
        if (changed || old?.completed != completed || old?.shelves != metadata.shelves || old?.characterCount != metadata.characterCount) onBookChange?.invoke(bookRoot.name.syncKey(), null)
    }

    suspend fun setSeriesVolume(entry: BookEntry, volume: String?): BookMetadata? = withContext(ioDispatcher) {
        storageLock.withLock {
            val current = loadMetadata(entry.root) ?: return@withLock null
            if (current.id != entry.metadata.id) return@withLock null
            val updated = current.copy(seriesVolumeOverride = volume?.trim())
            if (updated != current) sidecarDataSource.saveMetadata(entry.root, updated)
            updated
        }
    }

    suspend fun updateCompletionDate(entry: BookEntry, date: Long) = withContext(ioDispatcher) {
        storageLock.withLock {
            val metadata = loadMetadata(entry.root) ?: return@withLock
            if (metadata.id == entry.metadata.id && metadata.completed?.value != null) saveMetadata(entry.root, metadata.withCompletionDate(date))
        }
    }

    suspend fun coverFile(entry: BookEntry): File? = fileDataSource.coverFile(entry)

    suspend fun epubFile(entry: BookEntry): File? = fileDataSource.epubFile(entry.root, entry.metadata)

    suspend fun epubFile(bookRoot: File): File? =
        epubFile(bookRoot, loadMetadata(bookRoot))

    suspend fun epubFile(bookRoot: File, metadata: BookMetadata?): File? =
        fileDataSource.epubFile(bookRoot, metadata)

    suspend fun exportEpub(entry: BookEntry, output: java.io.OutputStream) = withContext(ioDispatcher) {
        val epub = epubFile(entry) ?: error("Book does not have a packed EPUB.")
        epub.inputStream().use { input -> input.copyTo(output) }
    }

    suspend fun metadataCoverPath(bookRoot: File, parsedBook: EpubBook): String? =
        fileDataSource.writeCoverResource(bookRoot, parsedBook)

    override suspend fun updateOpenedMetadata(entry: BookEntry, parsedBook: EpubBook): BookEntry = storageLock.withLock {
        entry.requireCurrentEpub(loadMetadata(entry.root))
        restoreCoverIfNeeded(entry.root, parsedBook)
        val current = checkNotNull(loadMetadata(entry.root))
        val opened = current.copy(
            title = current.title ?: parsedBook.title,
            author = current.author?.takeUnless(String::isBlank) ?: parsedBook.author,
            folder = entry.root.name,
            lastAccess = currentAppleReferenceDateSeconds(),
            bookLanguage = current.bookLanguage ?: parsedBook.language,
        )
        saveMetadata(entry.root, opened)
        entry.copy(metadata = opened)
    }

    private suspend fun restoreCoverIfNeeded(bookRoot: File, parsedBook: EpubBook) = withContext(ioDispatcher) {
        try {
            storageLock.withLock {
                val metadata = loadMetadata(bookRoot) ?: return@withLock
                if (metadata.epubRemoved) return@withLock
                val current = fileDataSource.coverFile(BookEntry(bookRoot, metadata))
                if (current != null && !current.isSvgCover()) return@withLock
                val href = parsedBook.coverHref ?: return@withLock
                val mediaType = parsedBook.mediaType(href)
                if (mediaType !in setOf("image/jpeg", "image/png", "image/gif", "image/webp")) return@withLock
                // Publish the file, metadata and sync source together even if opening is cancelled.
                // A separate name keeps the previous cover intact until this succeeds.
                withContext(NonCancellable) publish@{
                    val cover = fileDataSource.writeCoverResource(bookRoot, parsedBook, "cover-restored-${UUID.randomUUID()}.${mediaType.coverExtension()}")
                        ?: return@publish
                    try {
                        sidecarDataSource.saveMetadata(bookRoot, metadata.copy(cover = cover))
                        onBookChange?.invoke(bookRoot.name.syncKey(), SyncFileType.cover)
                        statisticsStore.invalidateSnapshot()
                    } catch (error: Exception) {
                        try {
                            sidecarDataSource.saveMetadata(bookRoot, metadata)
                        } catch (rollbackError: Exception) {
                            error.addSuppressed(rollbackError)
                        }
                        // A missing file also makes the next opening retry if metadata rollback failed.
                        bookRoot.resolve(File(cover).name).delete()
                        throw error
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.reader_cover_restore_failed), error)
        }
    }

    suspend fun deleteBook(
        bookRoot: File,
        releasePersistedSasayakiAudioUri: (String) -> Unit = {},
    ): Unit = workRegistry.delete(bookRoot) {
        statisticsStore.archiveAndDelete(bookRoot) {
            loadSasayakiPlayback(bookRoot)?.audioUri?.let { uri ->
                runCatching { releasePersistedSasayakiAudioUri(uri) }
            }
            fileDataSource.deleteBook(bookRoot)
            knownBookRoots.values.remove(bookRoot)
        }
    }

    // Readable books can be listed while an incomplete shelf conversion waits for repair.
    private suspend fun discoverShelfList(): Map<String, Timestamped<Int?>> =
        sidecarDataSource.loadShelfList(fileDataSource.booksDirectory, allowPartialMigration = true)

    suspend fun loadShelfList(): Map<String, Timestamped<Int?>> =
        sidecarDataSource.loadShelfList(fileDataSource.booksDirectory)

    suspend fun saveShelfList(shelves: Map<String, Timestamped<Int?>>) =
        sidecarDataSource.saveShelfList(fileDataSource.booksDirectory, shelves)

    internal suspend fun loadSeriesLibrary(): SeriesLibrary =
        sidecarDataSource.loadSeriesLibrary(filesDir)

    internal suspend fun updateSeriesLibrary(transform: (SeriesLibrary) -> SeriesLibrary) =
        sidecarDataSource.updateSeriesLibrary(filesDir, transform)

    internal suspend fun loadShelfOrders(): Map<String, Timestamped<List<String>?>> =
        sidecarDataSource.loadShelfOrders(fileDataSource.booksDirectory)

    /** Reuse the readable membership snapshot from [loadBookEntries]. */
    suspend fun loadShelves(entries: List<BookEntry>): List<BookShelf> =
        resolveShelves(discoverShelfList(), entries.map { it.metadata })

    suspend fun loadShelves(): List<BookShelf> {
        val list = discoverShelfList()
        val books = loadAllBooks().mapNotNull { root -> discoverBook { loadMetadata(root) } }
        return resolveShelves(list, books)
    }

    private suspend fun resolveShelves(list: Map<String, Timestamped<Int?>>, books: List<BookMetadata>): List<BookShelf> {
        val orders = loadShelfOrders()
        return orderedShelfNames(list).map { name ->
            BookShelf(name, books.filter { it.shelves?.get(name)?.value == true }.map { it.id }, orders[name])
        }
    }

    private fun orderedShelfNames(shelves: Map<String, Timestamped<Int?>>): List<String> =
        shelves.entries.filter { it.value.value != null }
            .sortedWith(compareBy({ it.value.value }, { it.key }))
            .map { it.key }

    internal suspend fun updateShelves(transform: (List<BookShelf>) -> List<BookShelf>?): SavedShelfEdit? =
        storageLock.withLock {
            val list = loadShelfList() // Legacy shelf migration must precede the membership snapshot.
            val entries = loadShelfMemberEntries()
            val previous = resolveShelves(list, entries.map { it.metadata })
            val updated = transform(previous) ?: return@withLock null
            writeShelves(updated, entries, previous)
        }

    /** A missing destination leaves a valid import in the library and is reported by the caller. */
    internal suspend fun saveImportedMetadata(
        root: File,
        metadata: BookMetadata,
        targetShelf: String?,
        finishImport: suspend (BookMetadata) -> Unit = {},
    ): Boolean = storageLock.withLock {
        val target = targetShelf?.syncKey()
        val storedName = target?.let { key ->
            loadShelfList().entries.firstOrNull { it.value.value != null && it.key.syncKey() == key }?.key
        }
        val memberships = loadMetadata(root)?.shelves
        val updated = storedName?.let { name ->
            val now = System.currentTimeMillis()
            val result = memberships.orEmpty().toMutableMap()
            for ((other, membership) in memberships.orEmpty()) {
                if (other != name && membership.value) result[other] = Timestamped(now, false)
            }
            if (result[name]?.value != true) result[name] = Timestamped(now, true)
            result
        } ?: memberships
        val saved = metadata.copy(shelves = updated)
        saveMetadata(root, saved)
        finishImport(saved)
        // Only publish a hint once book info and sync registration have succeeded.
        knownBookRoots[metadata.id] = root
        targetShelf == null || storedName != null
    }

    internal suspend fun moveBooksToShelf(entries: List<BookEntry>, shelfName: String?): Boolean = withContext(ioDispatcher) {
        storageLock.withLock {
            val names = orderedShelfNames(loadShelfList())
            val target = shelfName?.let { name ->
                names.singleOrNull { it.syncKey() == name.syncKey() } ?: return@withLock false
            }
            // Check every identity before writing. A sync may have replaced a book in the same folder.
            val current = entries.map { entry ->
                val book = loadMetadata(entry.root)?.takeIf { it.id == entry.metadata.id } ?: return@withLock false
                entry.copy(metadata = book)
            }
            val now = System.currentTimeMillis()
            for ((root, book) in current) {
                val memberships = book.shelves.orEmpty().toMutableMap()
                for (name in names) {
                    val was = memberships[name]
                    val member = name == target
                    if ((was?.value ?: false) != member) {
                        memberships[name] = Timestamped(maxOf(now, (was?.modified ?: 0L).coerceAtMost(Long.MAX_VALUE - 1) + 1), member)
                    }
                }
                if (memberships != book.shelves.orEmpty()) saveMetadata(root, book.copy(shelves = memberships))
            }
            true
        }
    }

    internal suspend fun reorderShelves(expectedOrder: List<String>, newOrder: List<String>): Boolean = storageLock.withLock {
        val old = loadShelfList()
        val storedOrder = orderedShelfNames(old)
        val currentOrder = storedOrder.map(String::syncKey)
        if (currentOrder != expectedOrder.map(String::syncKey)) return@withLock false
        val storedNamesByKey = storedOrder.associateBy(String::syncKey)
        if (storedNamesByKey.size != currentOrder.size) return@withLock false
        val names = newOrder.map(String::syncKey)
        if (names.size != currentOrder.size || names.toSet() != storedNamesByKey.keys) return@withLock false
        if (names == currentOrder) return@withLock true

        val updated = old.toMutableMap()
        updateShelfIndexes(updated, names.map(storedNamesByKey::getValue), System.currentTimeMillis())
        saveShelfList(updated)
        onShelvesChange?.invoke(ShelfChange.Order)
        true
    }

    internal suspend fun setShelfBookOrder(shelf: BookShelf, folders: List<String>?): Boolean = storageLock.withLock {
        val name = orderedShelfNames(loadShelfList()).singleOrNull { it.syncKey() == shelf.name.syncKey() }
            ?: return@withLock false
        val orders = loadShelfOrders().toMutableMap()
        if (orders[name] != shelf.bookOrder) return@withLock false
        val order = folders?.map(String::syncKey)
        if (order != null) {
            val members = loadAllBooks().mapNotNull { root ->
                val metadata = loadMetadata(root) ?: return@mapNotNull null
                if (metadata.shelves?.get(name)?.value == true) root.name.syncKey() to metadata.id else null
            }
            if (order.size != members.size || order.toSet() != members.map { it.first }.toSet() ||
                shelf.bookIds.toSet() != members.map { it.second }.toSet()
            ) return@withLock false
        }
        if (orders[name]?.value == order) return@withLock true
        orders.updateBookOrder(name, order, System.currentTimeMillis())
        sidecarDataSource.saveShelfOrders(fileDataSource.booksDirectory, orders)
        onShelvesChange?.invoke(ShelfChange.Order)
        true
    }

    private suspend fun loadShelfMemberEntries(): List<BookEntry> =
        loadAllBooks().mapNotNull { root -> loadMetadata(root)?.let { BookEntry(root, it) } }

    suspend fun saveShelves(shelves: List<BookShelf>) = storageLock.withLock {
        writeShelves(shelves)
        Unit
    }

    private suspend fun writeShelves(
        shelves: List<BookShelf>,
        entries: List<BookEntry>? = null,
        previous: List<BookShelf>? = null,
    ): SavedShelfEdit? {
        val normalized = shelves.map { it.copy(name = it.name.syncKey()) }
        val order = normalized.map { it.name }
        val names = order.toSet()
        require(names.size == normalized.size) { "Shelf names must be unique after Unicode normalization" }
        val old = loadShelfList()
        val list = old.toMutableMap()
        val now = System.currentTimeMillis()
        val oldNames = orderedShelfNames(old)
        val orders = loadShelfOrders()
        val updatedOrders = orders.toMutableMap()
        for (removed in oldNames - names) {
            if (orders[removed]?.value != null) updatedOrders.updateBookOrder(removed, null, now)
        }
        for (added in normalized.filterNot { it.name in oldNames }) {
            added.bookOrder?.value?.let { folders -> updatedOrders.updateBookOrder(added.name, folders, now) }
        }
        old.filterValues { it.value != null }.keys.filterNot { it in names }.forEach { list[it] = Timestamped(now, null) }
        if (oldNames != order) updateShelfIndexes(list, order, now)
        val membersByShelf = normalized.associate { it.name to it.bookIds.toHashSet() }
        val affectedNames = oldNames.toSet() + names
        val changedBooks = mutableMapOf<String, BookEntry>()
        for ((root, metadata) in entries ?: loadShelfMemberEntries()) {
            val memberships = metadata.shelves.orEmpty().toMutableMap()
            for (name in affectedNames) {
                val member = membersByShelf[name]?.contains(metadata.id) == true
                if ((memberships[name]?.value ?: false) != member) memberships[name] = Timestamped(now, member)
            }
            if (memberships != metadata.shelves.orEmpty()) {
                val updated = metadata.copy(shelves = memberships)
                saveMetadata(root, updated)
                changedBooks[metadata.id] = BookEntry(root, updated)
            }
        }
        if (orders != updatedOrders) sidecarDataSource.saveShelfOrders(fileDataSource.booksDirectory, updatedOrders)
        saveShelfList(list)
        if (old == list && orders == updatedOrders && changedBooks.isEmpty()) return null
        onShelvesChange?.invoke(if (previous == null) ShelfChange.Library else ShelfChange.LocalEdit)
        return previous?.let {
            SavedShelfEdit(it, normalized.map { shelf -> shelf.copy(bookOrder = updatedOrders[shelf.name]) }, changedBooks)
        }
    }

    private fun updateShelfIndexes(shelves: MutableMap<String, Timestamped<Int?>>, order: List<String>, now: Long) {
        order.forEachIndexed { index, name ->
            if (shelves[name]?.value != index) shelves[name] = Timestamped(now, index)
        }
    }

    private fun MutableMap<String, Timestamped<List<String>?>>.updateBookOrder(name: String, order: List<String>?, now: Long) {
        val previous = this[name]?.modified ?: 0L
        this[name] = Timestamped(maxOf(now, previous.coerceAtMost(Long.MAX_VALUE - 1) + 1), order)
    }

    override suspend fun loadBookmark(bookRoot: File): Bookmark? =
        sidecarDataSource.loadBookmark(bookRoot)

    override suspend fun saveBookmark(bookRoot: File, bookmark: Bookmark) = storageLock.withLock {
        val old = loadBookmark(bookRoot)
        sidecarDataSource.saveBookmark(bookRoot, bookmark)
        if (old?.characterCount != bookmark.characterCount || old.lastModified != bookmark.lastModified) onBookChange?.invoke(bookRoot.name.syncKey(), null)
        Unit
    }

    suspend fun loadStatistics(bookRoot: File): List<ReadingStatistics> =
        statisticsStore.load(bookRoot).orEmpty()

    suspend fun saveStatistics(bookRoot: File, statistics: List<ReadingStatistics>) {
        statisticsStore.save(bookRoot, statistics)
    }

    override suspend fun loadSessions(bookRoot: File): ReadingSessions = statisticsStore.loadSessions(bookRoot)

    override suspend fun saveTrackedSessions(bookRoot: File, sessions: ReadingSessions) {
        for ((id, change) in sessions) statisticsStore.saveTrackedSession(bookRoot, id, change.value!!)
    }

    suspend fun updateStatistics(bookRoot: File, transform: (List<ReadingStatistics>) -> List<ReadingStatistics>) {
        statisticsStore.update(bookRoot, transform)
    }

    suspend fun restoreArchivedStatistics(folder: String) {
        statisticsStore.restore(folder)
    }

    suspend fun loadHighlightRecords(bookRoot: File): Map<String, Timestamped<ReaderHighlight?>> =
        sidecarDataSource.loadHighlightRecords(bookRoot)

    suspend fun saveHighlightRecords(bookRoot: File, records: Map<String, Timestamped<ReaderHighlight?>>) =
        sidecarDataSource.saveHighlightRecords(bookRoot, records)

    suspend fun loadHighlights(bookRoot: File): List<ReaderHighlight> =
        sidecarDataSource.loadHighlights(bookRoot).orEmpty()

    suspend fun saveHighlights(bookRoot: File, highlights: List<ReaderHighlight>) = storageLock.withLock {
        sidecarDataSource.saveHighlights(bookRoot, highlights)
        onBookChange?.invoke(bookRoot.name.syncKey(), null)
        Unit
    }

    suspend fun loadBookInfo(bookRoot: File): BookInfo? =
        sidecarDataSource.loadBookInfo(bookRoot)

    override suspend fun loadReaderBookInfo(bookRoot: File): BookInfo? =
        loadBookInfo(bookRoot)

    suspend fun saveBookInfo(bookRoot: File, bookInfo: BookInfo) = storageLock.withLock {
        sidecarDataSource.saveBookInfo(bookRoot, bookInfo)
        onBookChange?.invoke(bookRoot.name.syncKey(), null)
        Unit
    }

    override suspend fun saveProcessedBookInfo(entry: BookEntry, info: BookInfo) = storageLock.withLock {
        entry.requireCurrentEpub(loadMetadata(entry.root))
        sidecarDataSource.saveProcessedBookInfo(entry.root, info)
        onBookChange?.invoke(entry.root.name.syncKey(), null)
        Unit
    }

    override suspend fun loadSasayakiMatch(bookRoot: File): SasayakiMatchData? =
        sidecarDataSource.loadSasayakiMatch(bookRoot)

    override suspend fun saveSasayakiMatch(bookRoot: File, match: SasayakiMatchData) = storageLock.withLock {
        sidecarDataSource.saveSasayakiMatch(bookRoot, match)
        onBookChange?.invoke(bookRoot.name.syncKey(), moe.antimony.hoshi.features.sync.SyncFileType.sasayaki)
        Unit
    }

    override suspend fun loadSasayakiPlayback(bookRoot: File): SasayakiPlaybackData? =
        sidecarDataSource.loadSasayakiPlayback(bookRoot)

    override suspend fun saveSasayakiPlayback(bookRoot: File, playback: SasayakiPlaybackData) = storageLock.withLock {
        val stored = loadSasayakiPlayback(bookRoot)
        val changed = stored?.lastPosition != playback.lastPosition || stored.delay != playback.delay || stored.rate != playback.rate
        sidecarDataSource.saveSasayakiPlayback(
            bookRoot,
            playback.copy(
                modified = if (changed) System.currentTimeMillis() else stored.modified,
                // Progress snapshots can predate an independently saved volume change.
                volumeGainDb = stored?.volumeGainDb ?: 0,
            ),
        )
        if (changed) onBookChange?.invoke(bookRoot.name.syncKey(), null)
        Unit
    }

    internal suspend fun saveSasayakiVolumeGain(bookRoot: File, gainDb: Int) =
        sidecarDataSource.saveSasayakiVolumeGain(bookRoot, gainDb)

    suspend fun applySasayakiPlayback(bookRoot: File, playback: SasayakiPlaybackData) =
        sidecarDataSource.saveSasayakiPlayback(bookRoot, playback)

    suspend fun loadReadingState(bookRoot: File): BookReadingState = loadReadingState(bookRoot, null)

    internal suspend fun loadReadingState(bookRoot: File, counts: BookInfoCountCache?): BookReadingState = withContext(ioDispatcher) {
        storageLock.withLock {
            val metadata = loadMetadata(bookRoot) ?: return@withLock BookReadingState()
            readingStateWithLockedMetadata(bookRoot, metadata, counts)
        }
    }

    /** The caller holds storageLock and has read this metadata within the same transaction. */
    internal suspend fun readingStateWithLockedMetadata(
        bookRoot: File, metadata: BookMetadata, counts: BookInfoCountCache? = null,
    ): BookReadingState {
        val infoCount = if (counts == null) loadBookInfo(bookRoot)?.characterCount
            else sidecarDataSource.loadBookInfoCount(bookRoot, counts)
        val bookmark = loadBookmark(bookRoot)
        val total = infoCount ?: metadata.characterCount
        val canMarkUnread = !metadata.epubRemoved && (metadata.completed?.value != null || bookmark?.hasReadingProgress == true || try {
            statisticsStore.hasLiveSessions(bookRoot.name)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.statistics_operation_failed), error)
            false
        })
        return BookReadingState(
            progress = if (total != null && total > 0) (bookmark?.characterCount ?: 0).toDouble().div(total).coerceIn(0.0, 1.0) else 0.0,
            canMarkRead = !metadata.epubRemoved && metadata.completed?.value == null && (infoCount != null || (total ?: 0) > 0),
            canMarkUnread = canMarkUnread,
            totalCharacters = total,
        )
    }

    internal fun trackReaderSave(bookRoot: File, job: Job) {
        val key = bookRoot.canonicalFile
        synchronized(pendingReaderSaves) {
            pendingReaderSaves.getOrPut(key) { mutableSetOf() }.add(job)
        }
        job.invokeOnCompletion {
            synchronized(pendingReaderSaves) {
                pendingReaderSaves[key]?.let { jobs ->
                    jobs.remove(job)
                    if (jobs.isEmpty()) pendingReaderSaves.remove(key)
                }
            }
        }
    }

    internal suspend fun awaitReaderSaves(bookRoot: File? = null) {
        val key = bookRoot?.canonicalFile
        while (true) {
            val jobs = synchronized(pendingReaderSaves) {
                if (key == null) pendingReaderSaves.values.flatten()
                else pendingReaderSaves[key]?.toList().orEmpty()
            }
            if (jobs.isEmpty()) return
            jobs.joinAll()
        }
    }

    suspend fun markRead(bookRoot: File, completedDate: Long = System.currentTimeMillis(), expectedBookId: String? = null) = withContext(ioDispatcher) {
        // Reader disposal queues saves in app scope; drain them before taking their storage lock.
        awaitReaderSaves(bookRoot)
        storageLock.withLock {
            val metadata = loadMetadata(bookRoot) ?: return@withLock
            if (expectedBookId != null && metadata.id != expectedBookId) return@withLock
            if (metadata.epubRemoved || metadata.completed?.value != null) return@withLock
            val info = loadBookInfo(bookRoot)
            val count = info?.characterCount ?: metadata.characterCount?.takeIf { it > 0 } ?: return@withLock
            val lastChapter = info?.chapterInfo?.values?.mapNotNull { it.spineIndex }?.maxOrNull() ?: 0
            withContext(NonCancellable) {
                saveReadingStatus(bookRoot, metadata, completedDate, Bookmark(lastChapter, 1.0, count))
            }
        }
    }

    suspend fun markUnread(bookRoot: File, expectedBookId: String? = null) = withContext(ioDispatcher) {
        awaitReaderSaves(bookRoot)
        storageLock.withLock {
            val metadata = loadMetadata(bookRoot) ?: return@withLock
            if (expectedBookId != null && metadata.id != expectedBookId) return@withLock
            if (metadata.epubRemoved) return@withLock
            if (metadata.completed?.value == null && loadBookmark(bookRoot)?.hasReadingProgress != true && !statisticsStore.hasLiveSessions(bookRoot.name)) return@withLock
            withContext(NonCancellable) {
                statisticsStore.deleteAll(bookRoot.name)
                // Coalescing archived statistics can also restore a newer completion record.
                saveReadingStatus(bookRoot, checkNotNull(loadMetadata(bookRoot)), null, Bookmark(0, 0.0, 0))
            }
        }
    }

    private suspend fun saveReadingStatus(bookRoot: File, metadata: BookMetadata, completedDate: Long?, bookmark: Bookmark) {
        val previous = loadBookmark(bookRoot)?.lastModified?.appleDateMilliseconds() ?: 0L
        val modified = maxOf(currentAppleReferenceDateSeconds().appleDateMilliseconds(), previous.coerceAtMost(Long.MAX_VALUE - 1) + 1)
        sidecarDataSource.saveMetadata(bookRoot, metadata.withCompletionDate(completedDate))
        try {
            sidecarDataSource.saveBookmark(bookRoot, bookmark.copy(lastModified = modified.appleDateSeconds()))
        } catch (error: Exception) {
            try {
                sidecarDataSource.saveMetadata(bookRoot, metadata)
            } catch (rollbackError: Exception) {
                error.addSuppressed(rollbackError)
            }
            throw error
        }
        onBookChange?.invoke(bookRoot.name.syncKey(), null)
    }

    override fun currentAppleReferenceDateSeconds(): Double = clock.currentAppleReferenceDateSeconds()

    suspend fun importBook(contentResolver: ContentResolver, uri: Uri, onImported: suspend (File, File, EpubBook) -> Unit): File =
        importDataSource.importBook(contentResolver, uri, onImported)

    private suspend fun resolveMissingAuthor(root: File, metadata: BookMetadata): BookMetadata {
        if (metadata.epubAuthorChecked || !metadata.author.isNullOrBlank()) return metadata
        val epub = epubFile(root, metadata) ?: return metadata
        val author = try {
            readPackedEpubAuthor(epub)
        } catch (error: EpubException) {
            ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.bookshelf_open_failed), error)
            null
        }
        val updated = metadata.copy(author = author, epubAuthorChecked = true)
        sidecarDataSource.saveMetadata(root, updated)
        return updated
    }
}

interface ReaderRouteBookRepository {
    suspend fun loadBookEntry(bookId: String): BookEntry?
    suspend fun updateOpenedMetadata(entry: BookEntry, parsedBook: EpubBook): BookEntry
    suspend fun loadBookmark(bookRoot: File): Bookmark?
    suspend fun saveBookmark(bookRoot: File, bookmark: Bookmark)
    suspend fun loadSessions(bookRoot: File): ReadingSessions
    suspend fun saveTrackedSessions(bookRoot: File, sessions: ReadingSessions)
    suspend fun loadReaderBookInfo(bookRoot: File): BookInfo?
    suspend fun saveProcessedBookInfo(entry: BookEntry, info: BookInfo)
    fun currentAppleReferenceDateSeconds(): Double
}

internal fun BookEntry.requireCurrentEpub(current: BookMetadata?) {
    check(current != null && current.id == metadata.id && current.epub == metadata.epub && !current.epubRemoved) {
        "Book changed while processing its EPUB"
    }
}

interface SasayakiSidecarRepository {
    suspend fun loadSasayakiMatch(bookRoot: File): SasayakiMatchData?
    suspend fun saveSasayakiMatch(bookRoot: File, match: SasayakiMatchData)
    suspend fun loadSasayakiPlayback(bookRoot: File): SasayakiPlaybackData?
    suspend fun saveSasayakiPlayback(bookRoot: File, playback: SasayakiPlaybackData)
}

internal fun sortBookDirectories(directories: List<File>): List<File> =
    directories.map { it to it.lastModified() }
        .sortedByDescending { it.second }
        .map { it.first }

class BookFileDataSource(
    filesDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val booksDirectory: File = File(filesDir, "Books")

    suspend fun loadAllBooks(): List<File> = withContext(ioDispatcher) {
        migrateReservedStatisticsBook(booksDirectory)
        booksDirectory
            .listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") && it.name != STATISTICS_ARCHIVE_DIRECTORY }
            ?.let(::sortBookDirectories)
            .orEmpty()
    }

    suspend fun createBookDirectory(folder: String = UUID.randomUUID().toString()): File = withContext(ioDispatcher) {
        resolveBookDirectory(folder).apply { mkdirs() }
    }

    private fun resolveBookDirectory(folder: String): File {
        booksDirectory.mkdirs()
        migrateReservedStatisticsBook(booksDirectory)
        val storageFolder = if (folder == STATISTICS_ARCHIVE_DIRECTORY) folder.toImportedBookStorageName() else folder
        val requestedRoot = booksDirectory.resolve(storageFolder).canonicalFile
        val root = requestedRoot.takeIf { it.exists() }
            ?: booksDirectory.listFiles().orEmpty().firstOrNull {
                it.isDirectory && it.name.normalizedBookFolder() == storageFolder.normalizedBookFolder()
            }?.canonicalFile
            ?: requestedRoot
        val booksRoot = booksDirectory.canonicalFile
        require(root.path == booksRoot.path || root.path.startsWith(booksRoot.path + File.separator)) {
            "Unsafe book folder: $folder"
        }
        return root
    }

    suspend fun createBookDirectoryForImportedTitle(title: String): File = withContext(ioDispatcher) {
        resolveBookDirectoryForImportedTitle(title).apply { mkdirs() }
    }

    internal fun resolveBookDirectoryForImportedTitle(title: String): File {
        val safeTitle = title.toImportedBookStorageName()
        require(safeTitle.isNotBlank()) { "EPUB title is empty" }
        return resolveBookDirectory(safeTitle)
    }

    suspend fun coverFile(entry: BookEntry): File? = withContext(ioDispatcher) {
        resolveBookCover(entry.root, entry.metadata.cover)
    }

    suspend fun epubFile(bookRoot: File, metadata: BookMetadata?): File? = withContext(ioDispatcher) {
        resolveBookEpub(bookRoot, metadata)
    }

    suspend fun writeCoverResource(bookRoot: File, parsedBook: EpubBook, destinationName: String? = null): String? = withContext(ioDispatcher) {
        val coverHref = parsedBook.coverHref?.takeIf { it.isNotBlank() } ?: return@withContext null
        val bytes = parsedBook.readResource(coverHref) ?: return@withContext null
        val root = bookRoot.canonicalFile
        val fileName = parsedBook.coverFileName(destinationName) ?: return@withContext null
        val destination = root.resolve(fileName).canonicalFile
        if (destination.path != root.path && !destination.path.startsWith(root.path + File.separator)) {
            return@withContext null
        }
        destination.parentFile?.mkdirs()
        val temporary = File.createTempFile(".cover-", ".tmp", root)
        try {
            temporary.outputStream().use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
        "Books/${root.name}/${destination.name}"
    }

    suspend fun deleteBook(bookRoot: File) = withContext(ioDispatcher) {
        val root = bookRoot.canonicalFile
        val booksRoot = booksDirectory.canonicalFile
        require(root.path != booksRoot.path && root.path.startsWith(booksRoot.path + File.separator)) {
            "Unsafe book directory: ${bookRoot.path}"
        }
        if (root.exists()) {
            root.deleteRecursively()
        }
    }
}

class BookImportDataSource(
    private val filesDir: File,
    private val fileDataSource: BookFileDataSource,
    private val parser: EpubBookParser = EpubBookParser(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val sidecarDataSource: BookSidecarDataSource = BookSidecarDataSource(ioDispatcher),
) {
    suspend fun importBook(contentResolver: ContentResolver, uri: Uri, onImported: suspend (File, File, EpubBook) -> Unit): File = withContext(ioDispatcher) {
        val displayName = contentResolver.validateImportFile(uri, ImportFileType.Epub)
        contentResolver.openInputStream(uri).use { input ->
            importBook(
                displayName = displayName,
                input = requireNotNull(input) { "Unable to open selected EPUB" },
                onImported = onImported,
            )
        }
    }

    internal suspend fun importBook(displayName: String, input: InputStream, onImported: suspend (File, File, EpubBook) -> Unit): File = withContext(ioDispatcher) {
        val fallbackTitle = displayName
            .substringBeforeLast('.', missingDelimiterValue = displayName)
            .takeIf { it.isNotBlank() }
        val importRoot = File(filesDir, "ImportTemp/${UUID.randomUUID()}").canonicalFile
        val archiveFile = importRoot.resolve("source.epub").canonicalFile
        try {
            importRoot.mkdirs()
            archiveFile.outputStream().use { output -> input.copyTo(output) }
            val parsedBook = parser.parsePacked(archiveFile, cacheRoot = importRoot, fallbackTitle = fallbackTitle)
            sidecarDataSource.storageLock.withLock {
                val targetRoot = fileDataSource.createBookDirectoryForImportedTitle(parsedBook.title)
                val previous = sidecarDataSource.loadMetadata(targetRoot)
                if (resolveBookEpub(targetRoot, previous) != null) return@withLock targetRoot
                val packedEpub = targetRoot.resolve(File(displayName).name)
                // Publication can rewrite the cloud placeholder's bookmark and cover before
                // sync registration. Keep byte-for-byte copies of just the files we replace.
                val destinations = listOfNotNull(
                    packedEpub,
                    parsedBook.coverFileName()?.let(targetRoot::resolve),
                    targetRoot.resolve(BOOKINFO_FILE_NAME),
                    targetRoot.resolve(BOOKMARK_FILE_NAME),
                    targetRoot.resolve(METADATA_FILE_NAME),
                ).distinct()
                val backups = destinations.mapIndexed { index, file ->
                    require(file.canonicalFile.parentFile == targetRoot && !Files.isSymbolicLink(file.toPath()))
                    val backup = importRoot.resolve("previous-$index")
                    if (file.exists()) {
                        require(file.isFile)
                        Files.copy(file.toPath(), backup.toPath())
                    }
                    file to backup
                }
                Files.move(archiveFile.toPath(), packedEpub.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                try {
                    onImported(targetRoot, packedEpub, parsedBook)
                } catch (error: Exception) {
                    // File operations are synchronous and must also run on cancellation.
                    for ((file, backup) in backups) {
                        try {
                            if (backup.exists()) {
                                Files.move(backup.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                            } else {
                                Files.deleteIfExists(file.toPath())
                            }
                        } catch (rollbackError: Exception) {
                            error.addSuppressed(rollbackError)
                        }
                    }
                    throw error
                }
                // File-backed resources must stay in staging until the cover and book info are saved.
                parser.cacheImportedExtraction(packedEpub, parsedBook)
                if (previous?.epubRemoved == true) {
                    val old = fileDataSource.coverFile(BookEntry(targetRoot, previous))
                    val current = sidecarDataSource.loadMetadata(targetRoot)
                    if (old?.name == "cover_archived.jpg" && current != null && old != fileDataSource.coverFile(BookEntry(targetRoot, current))) old.delete()
                }
                targetRoot
            }
        } finally {
            importRoot.deleteRecursively()
        }
    }
}

class EpubArchiveExtractor {
    fun extract(epubFile: File, destinationRoot: File) {
        val root = destinationRoot.canonicalFile
        root.mkdirs()
        ZipFile(epubFile).use { archive ->
            val entries = archive.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val output = root.resolve(entry.name).canonicalFile
                require(output.path == root.path || output.path.startsWith(root.path + File.separator)) {
                    "Unsafe EPUB entry: ${entry.name}"
                }
                if (entry.isDirectory) {
                    output.mkdirs()
                } else {
                    output.parentFile?.mkdirs()
                    archive.getInputStream(entry).use { input ->
                        output.outputStream().use { outputStream -> input.copyTo(outputStream) }
                    }
                }
            }
        }
    }
}

class BookSidecarDataSource(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    internal val storageLock: BookStorageLock = BookStorageLock(),
) {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        prettyPrint = true
        prettyPrintIndent = "    "
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    suspend fun loadMetadata(bookRoot: File): BookMetadata? = locked { json.readBookMetadata(bookRoot) }

    suspend fun saveMetadata(bookRoot: File, metadata: BookMetadata) {
        saveJson(bookRoot, METADATA_FILE_NAME, BookMetadata.serializer(), metadata)
    }

    suspend fun loadBookmark(bookRoot: File): Bookmark? =
        loadJson(Bookmark.serializer(), bookRoot.resolve(BOOKMARK_FILE_NAME))

    suspend fun saveBookmark(bookRoot: File, bookmark: Bookmark) {
        saveJson(bookRoot, BOOKMARK_FILE_NAME, Bookmark.serializer(), bookmark)
    }

    private val highlightSerializer = MapSerializer(String.serializer(), Timestamped.serializer(ReaderHighlight.serializer().nullable))
    private val shelfSerializer = MapSerializer(String.serializer(), Timestamped.serializer(Int.serializer().nullable))

    suspend fun loadHighlightRecords(bookRoot: File): Map<String, Timestamped<ReaderHighlight?>> = locked {
        val file = bookRoot.resolve(HIGHLIGHTS_FILE_NAME)
        if (!file.isFile) return@locked emptyMap()
        val element = json.parseToJsonElement(file.readText())
        if (element is JsonArray) {
            json.decodeFromJsonElement(ListSerializer(ReaderHighlight.serializer()), element).associate { highlight ->
                val id = highlight.id.uppercase()
                id to Timestamped(highlight.createdAt.appleDateMilliseconds(), highlight.copy(id = id))
            }
        } else {
            SyncFormat.json.decodeFromJsonElement(highlightSerializer, element)
        }
    }

    suspend fun loadHighlights(bookRoot: File): List<ReaderHighlight> =
        loadHighlightRecords(bookRoot).values.mapNotNull { it.value }.sortedBy { it.createdAt }

    suspend fun saveHighlightRecords(bookRoot: File, records: Map<String, Timestamped<ReaderHighlight?>>) = locked {
        writeBookJson(bookRoot.resolve(HIGHLIGHTS_FILE_NAME), SyncFormat.json.encodeToString(highlightSerializer, records))
    }

    suspend fun saveHighlights(bookRoot: File, highlights: List<ReaderHighlight>) = locked {
        val records = loadHighlightRecords(bookRoot).toMutableMap()
        val now = System.currentTimeMillis()
        val ids = highlights.map { it.id.uppercase() }.toSet()
        records.toMap().forEach { (id, record) ->
            if (record.value != null && id !in ids) records[id] = Timestamped(now, null)
        }
        highlights.forEach { value ->
            val id = value.id.uppercase()
            val highlight = value.copy(id = id)
            val existing = records[id]
            if (existing == null || (existing.value != null && existing.value != highlight)) {
                records[id] = Timestamped(now, highlight)
            }
        }
        saveHighlightRecords(bookRoot, records)
    }

    suspend fun loadBookInfo(bookRoot: File): BookInfo? =
        loadJson(BookInfo.serializer(), bookRoot.resolve(BOOKINFO_FILE_NAME))

    internal suspend fun loadBookInfoCount(bookRoot: File, counts: BookInfoCountCache): Int? = locked {
        val file = bookRoot.resolve(BOOKINFO_FILE_NAME)
        if (!file.isFile) return@locked null
        runCatching {
            val bytes = file.readBytes()
            counts.read(bookRoot.name, bytes) { json.decodeFromString(BookInfo.serializer(), bytes.decodeToString()) }
        }.getOrNull()
    }

    suspend fun saveBookInfo(bookRoot: File, bookInfo: BookInfo) {
        saveJson(bookRoot, BOOKINFO_FILE_NAME, BookInfo.serializer(), bookInfo)
    }

    internal suspend fun saveProcessedBookInfo(bookRoot: File, info: BookInfo) = locked {
        loadBookmark(bookRoot)?.let { bookmark ->
            val position = info.resolveTtuCharacterPosition(bookmark.characterCount)
            val resolved = bookmark.copy(chapterIndex = position?.spineIndex ?: 0, progress = position?.progress ?: 0.0)
            if (bookmark != resolved) saveBookmark(bookRoot, resolved)
        }
        // The next open should retry the resolution if publishing the new facts fails.
        saveBookInfo(bookRoot, info)
    }

    suspend fun loadSasayakiMatch(bookRoot: File): SasayakiMatchData? =
        loadJson(SasayakiMatchData.serializer(), bookRoot.resolve(SASAYAKI_MATCH_FILE_NAME))

    suspend fun saveSasayakiMatch(bookRoot: File, match: SasayakiMatchData) = withContext(ioDispatcher) {
        bookRoot.mkdirs()
        val temporary = File.createTempFile(".sasayaki-match-", ".tmp", bookRoot)
        try {
            FileOutputStream(temporary).use { output ->
                output.write(json.encodeToString(SasayakiMatchData.serializer(), match).toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            Files.move(temporary.toPath(), bookRoot.resolve(SASAYAKI_MATCH_FILE_NAME).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            Unit
        } finally { temporary.delete() }
    }

    suspend fun loadSasayakiPlayback(bookRoot: File): SasayakiPlaybackData? =
        loadJson(SasayakiPlaybackData.serializer(), bookRoot.resolve(SASAYAKI_PLAYBACK_FILE_NAME))

    suspend fun saveSasayakiPlayback(bookRoot: File, playback: SasayakiPlaybackData) {
        saveJson(bookRoot, SASAYAKI_PLAYBACK_FILE_NAME, SasayakiPlaybackData.serializer(), playback)
    }

    // Take the lock before dispatching I/O so completed slider gestures save in order.
    suspend fun saveSasayakiVolumeGain(bookRoot: File, gainDb: Int) = storageLock.withLock {
        withContext(ioDispatcher) {
            check(bookRoot.isDirectory) { "Audiobook book directory is unavailable" }
            val file = bookRoot.resolve(SASAYAKI_PLAYBACK_FILE_NAME)
            val contents = if (file.exists()) {
                json.parseToJsonElement(file.readText()).jsonObject
            } else {
                JsonObject(mapOf("lastPosition" to JsonPrimitive(0.0)))
            }
            val gain = JsonPrimitive(gainDb)
            if (gain != contents["volumeGainDb"]) {
                val updated = JsonObject(contents + ("volumeGainDb" to gain))
                writeBookJson(file, json.encodeToString(JsonObject.serializer(), updated))
            }
        }
    }

    suspend fun loadShelfList(
        booksRoot: File,
        allowPartialMigration: Boolean = false,
    ): Map<String, Timestamped<Int?>> = locked {
        val file = booksRoot.resolve(SHELVES_FILE_NAME)
        if (!file.isFile) return@locked emptyMap()
        val element = json.parseToJsonElement(file.readText())
        if (element !is JsonArray) return@locked SyncFormat.json.decodeFromJsonElement(shelfSerializer, element)
        val legacy = json.decodeFromJsonElement(ListSerializer(BookShelf.serializer()), element)
        val roots = checkNotNull(booksRoot.listFiles()) { "Cannot enumerate books for shelf migration" }
        var complete = true
        val books = roots.filter { it.isDirectory && !it.name.startsWith('.') }.mapNotNull { root ->
            val book = try {
                loadMetadata(root)
            } catch (error: BookMetadataReadException) {
                if (!allowPartialMigration) throw error
                error.recordDuringDiscovery()
                complete = false
                return@mapNotNull null
            } ?: return@mapNotNull null
            root to book
        }
        val shelves = legacy.mapIndexed { index, shelf -> shelf.name.syncKey() to Timestamped<Int?>(0, index) }.toMap()
        books.forEach { (root, book) ->
            val memberships = book.shelves.orEmpty().toMutableMap()
            legacy.filter { book.id in it.bookIds }.forEach { memberships.putIfAbsent(it.name.syncKey(), Timestamped(0, true)) }
            if (memberships != book.shelves.orEmpty()) saveMetadata(root, book.copy(shelves = memberships))
        }
        // Keep the only copy of missed memberships until every book can participate.
        // Only discovery may observe a partial result. Edits and sync require the complete index.
        if (complete) saveShelfList(booksRoot, shelves)
        shelves
    }

    suspend fun saveShelfList(booksRoot: File, shelves: Map<String, Timestamped<Int?>>) = locked {
        booksRoot.mkdirs()
        writeBookJson(booksRoot.resolve(SHELVES_FILE_NAME), SyncFormat.json.encodeToString(shelfSerializer, shelves))
    }

    internal suspend fun loadSeriesLibrary(filesDir: File): SeriesLibrary =
        locked { readSeriesLibrary(filesDir, json) }

    internal suspend fun updateSeriesLibrary(filesDir: File, transform: (SeriesLibrary) -> SeriesLibrary) = locked {
        val current = readSeriesLibrary(filesDir, json)
        val updated = transform(current)
        val file = filesDir.resolve(SERIES_LIBRARY_PATH)
        if (updated != current || !file.exists()) writeBookJson(file, json.encodeToString(updated))
        updated
    }

    suspend fun loadShelfOrders(booksRoot: File): Map<String, Timestamped<List<String>?>> = locked {
        val file = booksRoot.resolve(SHELF_ORDERS_FILE_NAME)
        if (!file.isFile) return@locked emptyMap()
        SyncFormat.json.decodeFromString(file.readText())
    }

    suspend fun saveShelfOrders(booksRoot: File, orders: Map<String, Timestamped<List<String>?>>) = locked {
        booksRoot.mkdirs()
        writeBookJson(booksRoot.resolve(SHELF_ORDERS_FILE_NAME), SyncFormat.json.encodeToString(orders))
    }

    private suspend fun <T> loadJson(serializer: KSerializer<T>, file: File): T? = locked {
        if (!file.isFile) return@locked null
        runCatching { json.decodeFromString(serializer, file.readText()) }.getOrNull()
    }

    private suspend fun <T> saveJson(bookRoot: File, fileName: String, serializer: KSerializer<T>, value: T) = locked {
        bookRoot.mkdirs()
        writeBookJson(bookRoot.resolve(fileName), json.encodeToString(serializer, value))
    }
    private suspend fun <T> locked(action: suspend () -> T): T = withContext(ioDispatcher) {
        storageLock.withLock(action)
    }
}

interface BookClock {
    fun currentAppleReferenceDateSeconds(): Double
}

object SystemBookClock : BookClock {
    override fun currentAppleReferenceDateSeconds(): Double {
        val now = Instant.now()
        return now.epochSecond.toDouble() + (now.nano.toDouble() / 1_000_000_000.0) - APPLE_REFERENCE_EPOCH_SECONDS
    }
}

private const val BOOKMARK_FILE_NAME = "bookmark.json"
private const val HIGHLIGHTS_FILE_NAME = "highlights.json"
private const val BOOKINFO_FILE_NAME = "bookinfo.json"
private const val SHELVES_FILE_NAME = "shelves.json"
private const val SERIES_NAMES_FILE_NAME = "series_names.json"
internal const val BOOKSHELF_DIRECTORY = "Bookshelf"
internal const val SERIES_LIBRARY_PATH = "$BOOKSHELF_DIRECTORY/series.json"
private const val SHELF_ORDERS_FILE_NAME = "shelf_orders.json"
private const val SASAYAKI_MATCH_FILE_NAME = "sasayaki_match.json"
private const val SASAYAKI_PLAYBACK_FILE_NAME = "sasayaki_playback.json"
private const val APPLE_REFERENCE_EPOCH_SECONDS = 978_307_200.0

private fun EpubBook.coverFileName(destinationName: String? = null): String? {
    val href = coverHref?.takeIf { it.isNotBlank() } ?: return null
    val name = (destinationName ?: File(href).name).sanitizeRootFileName()
    return name.takeUnless { it.isBlank() || it == "." || it == ".." }
        ?: "cover.${mediaType(href).coverExtension()}"
}

private fun String.sanitizeRootFileName(): String =
    split(Regex("[\\\\/:*?\"<>|\\n\\r\\u0000-\\u001F]"))
        .joinToString("_")
        .trim()

private fun String.coverExtension(): String = when (lowercase()) {
    "image/png" -> "png"
    "image/gif" -> "gif"
    "image/svg+xml" -> "svg"
    "image/webp" -> "webp"
    else -> "jpg"
}

private fun File.isSvgCover(): Boolean {
    if (extension.equals("svg", ignoreCase = true)) return true
    // Some remote covers contain SVG bytes despite a .jpeg filename.
    val prefix = inputStream().use { input ->
        val buffer = ByteArray(4096)
        String(buffer, 0, input.read(buffer).coerceAtLeast(0), Charsets.UTF_8)
    }.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    return prefix.startsWith("<") && Regex("<(?:[\\w.-]+:)?svg(?:\\s|>)", RegexOption.IGNORE_CASE).containsMatchIn(prefix)
}

/** Caller holds the book storage lock. Legacy display aliases remain readable until the first update. */
internal fun readSeriesLibrary(filesDir: File, json: Json): SeriesLibrary {
    val file = filesDir.resolve(SERIES_LIBRARY_PATH)
    if (file.exists()) return json.decodeFromString<SeriesLibrary>(file.readText())
    val legacy = filesDir.resolve("Books").resolve(SERIES_NAMES_FILE_NAME)
    return if (legacy.isFile) SeriesLibrary(names = json.decodeFromString(legacy.readText())) else SeriesLibrary()
}

internal fun writeBookJson(file: File, contents: String) {
    file.parentFile!!.mkdirs()
    val temporary = File.createTempFile(".${file.name}-", ".tmp", file.parentFile)
    try {
        temporary.outputStream().use { stream ->
            stream.write(contents.toByteArray())
            stream.fd.sync()
        }
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        temporary.delete()
    }
}
