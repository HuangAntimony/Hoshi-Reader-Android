package moe.antimony.hoshi.epub

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import moe.antimony.hoshi.di.FilesDir
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.features.reader.ReaderSettingsRepository
import moe.antimony.hoshi.features.sync.SyncBook
import moe.antimony.hoshi.features.sync.StatisticsSyncMode
import moe.antimony.hoshi.features.sync.Timestamped
import moe.antimony.hoshi.features.sync.TtuStatistics

internal const val STATISTICS_ARCHIVE_DIRECTORY = "statistics_archive"

internal data class StoredBookStatistics(
    val folder: String,
    val metadata: BookMetadata,
    val isArchived: Boolean,
    val coverPath: String?,
    val sessions: ReadingSessions,
    val days: List<StatisticsDay>,
)

internal data class StoredStatisticsSnapshot(
    val books: List<StoredBookStatistics>,
    val corruptBookIds: Set<String>,
    val readErrors: Map<String, Throwable> = emptyMap(),
)

internal data class StatisticsArchiveSummary(
    val bookCount: Int,
    val readErrors: Map<String, Throwable> = emptyMap(),
) {
    val hasArchivedData: Boolean get() = bookCount > 0 || readErrors.isNotEmpty()
    val totalBookCount: Int get() = bookCount + readErrors.size
}

@Singleton
class BookStatisticsStore private constructor(
    private val filesDir: File,
    private val ioDispatcher: CoroutineDispatcher,
    val resetMinutes: suspend () -> Int,
    internal val storageLock: BookStorageLock,
) {
    @Inject constructor(
        @FilesDir filesDir: File,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        settings: ReaderSettingsRepository,
        storageLock: BookStorageLock,
    ) : this(filesDir, ioDispatcher, { settings.statisticsResetMinutes.first() }, storageLock)

    constructor(filesDir: File, ioDispatcher: CoroutineDispatcher) : this(filesDir, ioDispatcher, { 0 }, BookStorageLock())

    private var resetTime = 0
    private val booksDirectory get() = filesDir.resolve("Books")
    private val archiveDirectory get() = booksDirectory.resolve(STATISTICS_ARCHIVE_DIRECTORY)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val serializer = MapSerializer(String.serializer(), Timestamped.serializer(ReadingSession.serializer().nullable))
    private val revision = MutableStateFlow(0)
    val changes = revision.asStateFlow()
    var onSave: (suspend (String, ReadingSessions) -> Unit)? = null

    suspend fun loadSessions(bookRoot: File): ReadingSessions = locked { readSessions(bookRoot) }

    /** Queue projection checks the supplied book directory without migrating its sidecars. */
    internal suspend fun hasStoredSessions(bookRoot: File): Boolean = withContext(ioDispatcher) {
        storageLock.withLock {
            readSessions(bookRoot, reset = resetMinutes(), migrateLegacy = false).values.any { it.value != null }
        }
    }

    internal suspend fun hasLiveSessions(folder: String): Boolean = withContext(ioDispatcher) {
        storageLock.withLock {
            migrateReservedStatisticsBook(booksDirectory)
            val active = activeRoot(folder)
            val archived = archiveRoot(folder)
            if (!active.resolve("statistics.json").exists() && !archived.resolve("statistics.json").exists()) return@withLock false
            val reset = resetMinutes()
            SyncBook.mergeRecords(readSessions(active, reset), readSessions(archived, reset)).values.any { it.value != null }
        }
    }

    internal suspend fun deleteAll(folder: String) = mutate(folder) { sessions ->
        val now = System.currentTimeMillis()
        sessions.mapValues { (_, record) -> if (record.value == null) record else Timestamped(now, null) }
    }

    suspend fun applySessions(bookRoot: File, sessions: ReadingSessions) = locked {
        if (readSessions(bookRoot) != sessions) writeSessions(bookRoot, sessions)
    }

    suspend fun saveSessions(bookRoot: File, sessions: ReadingSessions) {
        locked { writeSessions(bookRoot, sessions) }
        onSave?.invoke(bookRoot.name, sessions)
    }

    suspend fun saveTrackedSession(bookRoot: File, id: String, session: ReadingSession): ReadingSessions {
        var changed = false
        val sessions = locked {
            val root = activeRoot(bookRoot.name).takeIf { it.isDirectory } ?: archiveRoot(bookRoot.name)
            val stored = readSessions(root)
            if (stored[id]?.let { it.value == null } == true || !session.hasActivity || stored[id]?.value == session) {
                stored
            } else {
                (stored + (id to Timestamped<ReadingSession?>(System.currentTimeMillis(), session))).also { writeSessions(root, it); changed = true }
            }
        }
        if (changed) onSave?.invoke(bookRoot.name, sessions)
        return sessions
    }

    suspend fun load(bookRoot: File): List<ReadingStatistics> = locked {
        TtuStatistics.export(readSessions(bookRoot), readMetadata(bookRoot).displayTitle, resetTime)
    }

    suspend fun save(bookRoot: File, statistics: List<ReadingStatistics>) = importHistory(bookRoot, statistics, StatisticsSyncMode.Replace)

    suspend fun importHistory(bookRoot: File, statistics: List<ReadingStatistics>, mode: StatisticsSyncMode = StatisticsSyncMode.Merge) {
        var changed = false
        val sessions = locked {
            val stored = readSessions(bookRoot)
            TtuStatistics.importHistory(statistics, stored, bookRoot.name, resetTime, mode).also {
                if (it != stored) { writeSessions(bookRoot, it); changed = true }
            }
        }
        if (changed) onSave?.invoke(bookRoot.name, sessions)
    }

    suspend fun update(bookRoot: File, transform: (List<ReadingStatistics>) -> List<ReadingStatistics>) {
        val sessions = locked {
            val stored = readSessions(bookRoot)
            val daily = TtuStatistics.export(stored, readMetadata(bookRoot).displayTitle, resetTime)
            TtuStatistics.importHistory(transform(daily), stored, bookRoot.name, resetTime).also {
                if (it != stored) writeSessions(bookRoot, it)
            }
        }
        onSave?.invoke(bookRoot.name, sessions)
    }

    internal suspend fun archiveAndDelete(bookRoot: File, delete: suspend () -> Unit) = locked {
        archive(bookRoot)
        delete()
    }

    suspend fun archiveBook(bookRoot: File) = locked { archive(bookRoot) }

    private fun archive(bookRoot: File) {
        val metadata = readMetadata(bookRoot)
        val destination = archiveRoot(bookRoot.name)
        val merged = SyncBook.mergeRecords(readSessions(bookRoot), readSessions(destination))
        val cover = if (merged.values.any { it.value != null }) runCatching { writeArchivedCover(bookRoot, metadata, destination) }.getOrNull() else null
        val archivedMetadata = BookMetadata(
            id = UUID.randomUUID().toString().uppercase(), title = metadata.displayTitle,
            seriesMembershipId = metadata.seriesMembershipKey, seriesVolumeOverride = metadata.seriesVolumeOverride,
            author = metadata.author, folder = destination.name, cover = cover,
            lastAccess = metadata.lastAccess, modified = metadata.modified,
            completed = Timestamped.newest(metadata.completed, readMetadata(destination).completed),
            characterCount = metadata.characterCount ?: runCatching { json.decodeFromString(BookInfo.serializer(), bookRoot.resolve("bookinfo.json").readText()).characterCount }.getOrNull(),
        )
        writeBookJson(destination.resolve("metadata.json"), json.encodeToString(BookMetadata.serializer(), archivedMetadata))
        writeSessions(destination, merged)
    }

    suspend fun restore(folder: String) = locked {
        val active = activeRoot(folder)
        val archived = archiveRoot(folder)
        if (!active.isDirectory || !archived.isDirectory) return@locked
        writeSessions(active, SyncBook.mergeRecords(readSessions(active), readSessions(archived)))
        restoreArchivedMetadata(active, archived)
        removeArchive(archived)
    }

    private fun restoreArchivedMetadata(active: File, archived: File) {
        val metadata = readMetadata(active)
        val previous = readMetadata(archived)
        // A new import has a fresh local UUID. An existing active book may already have
        // its own explicit assignment (including None), which takes priority on restore.
        val archivedKey = previous.seriesMembershipKey
        val membershipId = if (metadata.seriesMembershipId == null && archivedKey != metadata.id && archived.resolve("metadata.json").isFile) {
            val assignments = readSeriesLibrary(filesDir, json).assignments
            archivedKey.takeIf { metadata.id !in assignments && (previous.seriesMembershipId != null || it in assignments) }
        } else metadata.seriesMembershipId
        val restored = metadata.copy(
            completed = Timestamped.newest(metadata.completed, previous.completed),
            seriesMembershipId = membershipId,
            seriesVolumeOverride = metadata.seriesVolumeOverride ?: previous.seriesVolumeOverride,
        )
        if (metadata != restored) {
            writeBookJson(active.resolve("metadata.json"), json.encodeToString(BookMetadata.serializer(), restored))
        }
    }

    internal suspend fun loadSnapshot(): StoredStatisticsSnapshot = locked {
        val corrupt = linkedSetOf<String>()
        val readErrors = linkedMapOf<String, Throwable>()
        val activeRoots = booksDirectory.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith('.') && it.name != STATISTICS_ARCHIVE_DIRECTORY }
            .associateBy { it.name.normalizedBookFolder() }
        val archiveRoots = archiveDirectory.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith('.') }.associateBy { it.name.normalizedBookFolder() }
        val books = (activeRoots.keys + archiveRoots.keys).sorted().mapNotNull { folder ->
            val root = activeRoots[folder] ?: archiveRoots.getValue(folder)
            var id = folder
            try {
                val metadata = readMetadata(root)
                id = metadata.id
                storedBook(folder, root, metadata, folder !in activeRoots)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                corrupt += id
                readErrors[id] = error
                null
            }
        }
        StoredStatisticsSnapshot(books, corrupt, readErrors)
    }

    internal suspend fun loadBook(folder: String): StoredBookStatistics? = locked {
        val active = activeRoot(folder)
        val archived = archiveRoot(folder)
        val root = active.takeIf { it.isDirectory } ?: archived.takeIf { it.isDirectory } ?: return@locked null
        storedBook(folder, root, readMetadata(root), root == archived)
    }

    private fun storedBook(folder: String, root: File, metadata: BookMetadata, archived: Boolean): StoredBookStatistics {
        val sessions = readCoalesced(folder)
        return StoredBookStatistics(folder, metadata, archived, resolveCover(root, metadata.cover)?.absolutePath,
            sessions, StatisticsDay.grouped(sessions, resetTime).filter { it.total.charactersRead > 0 || it.total.readingTime > 0 })
    }

    suspend fun edit(id: String, folder: String, characters: Int?, readingTime: Double?) = mutate(folder) { sessions ->
        val stored = sessions[id]?.value ?: return@mutate sessions
        val changed = stored.copy(charactersRead = characters ?: stored.charactersRead, readingTime = readingTime ?: stored.readingTime)
        if (changed == stored) sessions else sessions + (id to Timestamped(System.currentTimeMillis(), changed))
    }

    suspend fun delete(ids: Collection<String>, folder: String) = mutate(folder) { sessions ->
        sessions.toMutableMap().apply {
            ids.filter { this[it]?.value != null }.forEach { this[it] = Timestamped(System.currentTimeMillis(), null) }
        }
    }

    internal suspend fun loadArchiveSummary(): StatisticsArchiveSummary = locked {
        var bookCount = 0
        val readErrors = linkedMapOf<String, Throwable>()
        archiveDirectory.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith('.') }
            .forEach { root ->
                try {
                    readMetadata(root)
                    if (readSessions(root).values.any { it.value != null }) bookCount++
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    readErrors[root.name] = error
                }
            }
        StatisticsArchiveSummary(bookCount, readErrors)
    }

    suspend fun clearArchive() {
        val folders = locked { archiveDirectory.listFiles().orEmpty().filter { it.isDirectory }.map { it.name } }
        for (folder in folders) {
            val ids = locked {
                val root = archiveRoot(folder)
                runCatching { readSessions(root).keys }.getOrElse { removeArchive(root); null }
            } ?: continue
            delete(ids, folder)
        }
    }

    private suspend fun mutate(folder: String, transform: (ReadingSessions) -> ReadingSessions) {
        val records = locked {
            val active = activeRoot(folder)
            val archived = archiveRoot(folder)
            val root = active.takeIf { it.isDirectory } ?: archived
            val stored = readSessions(root)
            val coalesced = if (root == active) SyncBook.mergeRecords(stored, readSessions(archived)) else stored
            transform(coalesced).also { records ->
                if (records != stored) writeSessions(root, records)
                if (root == active && archived.exists()) {
                    restoreArchivedMetadata(active, archived)
                    removeArchive(archived)
                }
            }
        }
        onSave?.invoke(folder, records)
    }

    private fun readCoalesced(folder: String): ReadingSessions =
        SyncBook.mergeRecords(readSessions(activeRoot(folder)), readSessions(archiveRoot(folder)))

    private fun readSessions(root: File, reset: Int = resetTime, migrateLegacy: Boolean = true): ReadingSessions {
        val file = root.resolve("statistics.json")
        if (!file.exists()) return emptyMap()
        val element = json.parseToJsonElement(file.readText())
        if (element !is JsonArray) return json.decodeFromJsonElement(serializer, element)
        val daily = json.decodeFromJsonElement(ListSerializer(ReadingStatistics.serializer()), element)
        return TtuStatistics.legacySessions(daily, root.name, reset).also {
            if (migrateLegacy) writeSessions(root, it)
        }
    }

    private fun readMetadata(root: File): BookMetadata {
        val file = root.resolve("metadata.json")
        return if (file.exists()) json.decodeFromString(BookMetadata.serializer(), file.readText()) else
            BookMetadata(root.name, root.name, null, root.name, 0.0)
    }

    private fun writeSessions(root: File, sessions: ReadingSessions) {
        writeBookJson(root.resolve("statistics.json"), json.encodeToString(serializer, sessions))
        if (root.parentFile == archiveDirectory && sessions.values.all { it.value == null }) root.resolve("cover.jpg").delete()
        invalidateSnapshot()
    }

    // Called under the shared book storage lock for session, archive and display metadata writes.
    internal fun invalidateSnapshot() {
        revision.value += 1
    }


    private fun activeRoot(folder: String): File = safeChild(booksDirectory, folder)
    private fun archiveRoot(folder: String): File = safeChild(archiveDirectory, folder)
    private fun safeChild(parent: File, folder: String): File {
        require(folder.isNotBlank() && folder != "." && folder != ".." && folder != STATISTICS_ARCHIVE_DIRECTORY && '/' !in folder && '\\' !in folder) { "Invalid statistics book folder." }
        val identity = folder.normalizedBookFolder()
        val root = parent.resolve(identity).takeIf { it.exists() }
            ?: parent.listFiles().orEmpty().firstOrNull { it.name.normalizedBookFolder() == identity }
            ?: parent.resolve(identity)
        return root.also { require(it.canonicalFile.parentFile == parent.canonicalFile) { "Unsafe statistics book folder." } }
    }

    private fun removeArchive(root: File) {
        check(root.deleteRecursively()) { "Unable to remove the statistics archive." }
        invalidateSnapshot()
    }

    private fun resolveCover(root: File, path: String?): File? {
        if (path.isNullOrBlank()) return null
        return listOf(root.resolve(path), filesDir.resolve(path)).map { it.canonicalFile }
            .firstOrNull { it.isFile && it.path.startsWith(root.canonicalPath + File.separator) }
    }

    private fun writeArchivedCover(root: File, metadata: BookMetadata, destination: File): String? {
        val source = resolveCover(root, metadata.cover) ?: return null
        if (!writeBookCoverThumbnail(source, destination.resolve("cover.jpg"), 240)) return null
        return "Books/$STATISTICS_ARCHIVE_DIRECTORY/${destination.name}/cover.jpg"
    }

    private suspend fun <T> locked(block: suspend () -> T): T = withContext(ioDispatcher) {
        storageLock.withLock {
            migrateReservedStatisticsBook(booksDirectory)
            resetTime = resetMinutes()
            block()
        }
    }
}

internal fun writeBookCoverThumbnail(source: File, destination: File, maximumDimension: Int): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(source.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (inSampleSize * 2) >= maximumDimension) inSampleSize *= 2
    }
    val original = BitmapFactory.decodeFile(source.path, options) ?: return false
    var scaled: Bitmap? = null
    try {
        val scale = minOf(1.0, maximumDimension.toDouble() / maxOf(original.width, original.height))
        val thumbnail = Bitmap.createScaledBitmap(original, maxOf(1, (original.width * scale).toInt()), maxOf(1, (original.height * scale).toInt()), true)
        scaled = thumbnail
        val directory = destination.parentFile!!
        check(directory.isDirectory || directory.mkdirs())
        val temporary = File.createTempFile(".cover-", ".jpg", directory)
        try {
            temporary.outputStream().use { if (!thumbnail.compress(Bitmap.CompressFormat.JPEG, 90, it)) return false }
            Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temporary.delete() }
        return true
    } finally {
        if (scaled !== original) scaled?.recycle()
        original.recycle()
    }
}
