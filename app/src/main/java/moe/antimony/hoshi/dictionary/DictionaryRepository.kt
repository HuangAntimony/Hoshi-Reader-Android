package moe.antimony.hoshi.dictionary

import moe.antimony.hoshi.ui.diagnosticMessage
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.UiText

import android.content.ContentResolver
import android.net.Uri
import de.manhhao.hoshi.LookupOptions
import de.manhhao.hoshi.LookupResult
import de.manhhao.hoshi.KanjiResult
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import moe.antimony.hoshi.profiles.HoshiProfile

internal abstract class DictionaryLookup(
    protected val lookupQueryService: DictionaryLookupQueryService,
    protected val lookupQueryLock: Any,
) {
    abstract fun ensureLookupQueryReady()

    fun lookup(text: String, maxResults: Int = 16, scanLength: Int = 16, options: LookupOptions = LookupOptions()): List<LookupResult> {
        ensureLookupQueryReady()
        return lookupQueryService.lookup(text, maxResults, scanLength, options)
    }

    fun lookupKanji(kanji: String): KanjiResult {
        ensureLookupQueryReady()
        return lookupQueryService.queryKanji(kanji)
    }

    fun dictionaryStyles(): Map<String, String> {
        ensureLookupQueryReady()
        return lookupQueryService.getStyles()
    }

    fun dictionaryMedia(dictionary: String, path: String): ByteArray? =
        synchronized(lookupQueryLock) {
            ensureLookupQueryReady()
            lookupQueryService.getMediaFile(dictionary, path)
        }
}

@Singleton
internal class DictionaryRepository @Inject constructor(
    private val storage: DictionaryStorageDataSource,
    private val importDataSource: DictionaryImportDataSource,
    lookupQueryService: DictionaryLookupQueryService,
    private val remoteDataSource: DictionaryRemoteDataSource = UrlDictionaryRemoteDataSource(),
) : DictionaryLookup(lookupQueryService, Any()) {
    private var dictionaryRevision = 0L

    @Volatile
    private var lookupQueryProfile: HoshiProfile? = null

    fun loadDictionaries(type: DictionaryType): List<DictionaryInfo> =
        storage.loadDictionaries(type)

    fun loadDictionaries(): Map<DictionaryType, List<DictionaryInfo>> =
        storage.loadDictionaries()

    fun updatableDictionaries(): List<DictionaryUpdateCandidate> =
        DictionaryManager.updatableDictionaries(loadDictionaries())

    fun importDictionary(
        contentResolver: ContentResolver,
        uri: Uri,
        lowRamImport: Boolean = false,
        onDictionariesChanged: () -> Unit = {},
    ): Int = importManualDictionary(onDictionariesChanged) { publish ->
        importDataSource.importDictionaryByDetectedTypes(
            contentResolver = contentResolver,
            uri = uri,
            importRootDirectory = storage.importRootDirectory(),
            lowRamImport = lowRamImport,
            resolveTarget = storage::manualImportTarget,
            publish = publish,
        )
    }

    fun importDictionary(input: InputStream, lowRamImport: Boolean = false): Int = importManualDictionary({}) { publish ->
        importDataSource.importDictionaryByDetectedTypes(
            input = input,
            importRootDirectory = storage.importRootDirectory(),
            lowRamImport = lowRamImport,
            resolveTarget = storage::manualImportTarget,
            publish = publish,
        )
    }

    private fun importManualDictionary(
        onDictionariesChanged: () -> Unit,
        performImport: (publish: (commit: () -> Boolean) -> Unit) -> Unit,
    ): Int {
        var imported = 0
        var addedDictionary = false
        val importResult = runCatching {
            performImport { commit ->
                synchronized(lookupQueryLock) {
                    if (commit()) addedDictionary = true
                    invalidateQueriesLocked()
                    imported++
                }
            }
        }
        if (imported > 0) {
            val refreshResult = runCatching {
                synchronized(lookupQueryLock) {
                    if (addedDictionary) storage.saveConfigFromStorage()
                    rebuildLookupQueryLocked(storage.effectiveProfile)
                }
            }
            onDictionariesChanged()
            refreshResult.exceptionOrNull()?.let { refreshFailure ->
                val importFailure = importResult.exceptionOrNull() ?: throw refreshFailure
                importFailure.addSuppressed(refreshFailure)
            }
        }
        importResult.getOrThrow()
        return imported
    }

    fun setDictionaryEnabled(type: DictionaryType, fileName: String, enabled: Boolean) {
        val config = storage.configWithDictionaryEnabled(type, fileName, enabled)
        storage.saveConfig(config)
        rebuildLookupQuery()
    }

    fun setDictionaryCategory(fileName: String, category: DictionaryCategory) {
        synchronized(lookupQueryLock) {
            storage.saveConfig(storage.configWithDictionaryCategory(fileName, category))
        }
    }

    fun deleteDictionary(type: DictionaryType, fileName: String) {
        storage.deleteDictionary(type, fileName)
        storage.saveConfig(storage.currentConfig())
        rebuildLookupQuery()
    }

    fun moveDictionary(type: DictionaryType, fromIndex: Int, toIndex: Int) {
        val config = storage.configWithDictionaryMoved(type, fromIndex, toIndex)
        storage.saveConfig(config)
        rebuildLookupQuery()
    }

    fun updateDictionaries(
        lowRamImport: Boolean = false,
        onDictionariesChanged: (DictionaryRename?) -> Unit = {},
        onProgress: (DictionaryUpdateProgress) -> Unit = {},
    ): DictionaryUpdateSummary {
        val candidates = updatableDictionaries()
        var successfulCount = 0
        var updatedCount = 0
        val failures = mutableListOf<DictionaryUpdateFailure>()
        candidates.forEach { candidate ->
            val installed = candidate.dictionary
            val installedIndex = installed.index
            try {
                onProgress(DictionaryUpdateProgress(DictionaryUpdateStage.Checking, installedIndex.title))
                val remoteIndex = remoteDataSource.fetchIndex(installedIndex.indexUrl)
                if (remoteIndex.revision == installedIndex.revision) {
                    successfulCount += 1
                    return@forEach
                }

                onProgress(DictionaryUpdateProgress(DictionaryUpdateStage.Downloading, remoteIndex.title))
                val imported = remoteDataSource.downloadArchive(remoteIndex.downloadUrl).use { input ->
                    onProgress(DictionaryUpdateProgress(DictionaryUpdateStage.Importing, remoteIndex.title))
                    importDataSource.importDictionaryWithResult(
                        input = input,
                        typeDirectory = storage.typeDirectory(candidate.type),
                        lowRamImport = lowRamImport,
                    )
                }
                val replacement = imported.firstOrNull()
                if (replacement == null) {
                    failures += DictionaryUpdateFailure(installedIndex.title, "Import failed")
                    return@forEach
                }
                var rename: DictionaryRename? = null
                // The import has committed files. A later config write or cancelled
                // download must not leave an apparently current native session.
                try {
                    synchronized(lookupQueryLock) {
                        invalidateQueriesLocked()
                        if (replacement.fileName != installed.path.name) {
                            storage.deleteDictionary(candidate.type, installed.path.name)
                        }
                        storage.saveConfigsWithUpdatedDictionaryReplacement(
                            type = candidate.type,
                            oldFileName = installed.path.name,
                            replacementFileName = replacement.fileName,
                        )
                        if (replacement.index.title != installedIndex.title) {
                            rename = DictionaryRename(installedIndex.title, replacement.index.title, candidate.type)
                        }
                    }
                } finally {
                    onDictionariesChanged(rename)
                }
                successfulCount += 1
                updatedCount += 1
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.dictionary_update_failed), error)
                failures += DictionaryUpdateFailure(
                    title = installedIndex.title,
                    message = error.diagnosticMessage(),
                )
            }
        }
        if (updatedCount > 0) ensureLookupQueryReady()
        return DictionaryUpdateSummary(
            checkedCount = candidates.size,
            successfulCount = successfulCount,
            updatedCount = updatedCount,
            failures = failures,
        )
    }

    fun importRecommendedDictionaries(
        dictionaries: List<RecommendedDictionary>,
        lowRamImport: Boolean = false,
        onDictionariesChanged: () -> Unit = {},
        onProgress: (DictionaryUpdateProgress) -> Unit = {},
    ): Int {
        var importedCount = 0
        dictionaries.forEach { dictionary ->
            val remoteIndex = if (dictionary.downloadUrl.isBlank()) {
                onProgress(DictionaryUpdateProgress(DictionaryUpdateStage.Fetching, dictionary.name))
                remoteDataSource.fetchIndex(dictionary.indexUrl)
            } else {
                DictionaryIndex(
                    title = dictionary.name,
                    format = 3,
                    revision = "",
                    downloadUrl = dictionary.downloadUrl,
                )
            }
            onProgress(DictionaryUpdateProgress(DictionaryUpdateStage.Downloading, remoteIndex.title))
            val imported = remoteDataSource.downloadArchive(remoteIndex.downloadUrl).use { input ->
                onProgress(DictionaryUpdateProgress(DictionaryUpdateStage.Importing, remoteIndex.title))
                importDataSource.importDictionaryWithResult(
                    input = input,
                    typeDirectory = storage.typeDirectory(dictionary.type),
                    lowRamImport = lowRamImport,
                    shouldSkip = { index -> storage.hasDictionaryWithIndex(dictionary.type, index) },
                )
            }
            importedCount += imported.size
            if (imported.isNotEmpty()) {
                try {
                    synchronized(lookupQueryLock) {
                        // The files are committed even if a later config write or download fails.
                        invalidateQueriesLocked()
                        storage.saveConfigFromStorage()
                    }
                } finally {
                    onDictionariesChanged()
                }
            }
        }
        if (importedCount > 0) ensureLookupQueryReady()
        return importedCount
    }

    fun rebuildLookupQuery() {
        synchronized(lookupQueryLock) {
            invalidateQueriesLocked()
            rebuildLookupQueryLocked(storage.effectiveProfile)
        }
    }

    override fun ensureLookupQueryReady() {
        if (lookupQueryMatches(storage.effectiveProfile)) return
        synchronized(lookupQueryLock) {
            while (true) {
                val profile = storage.effectiveProfile
                if (lookupQueryMatches(profile)) return
                rebuildLookupQueryLocked(profile)
            }
        }
    }

    private fun lookupQueryMatches(profile: HoshiProfile): Boolean {
        val loaded = lookupQueryProfile
        return loaded?.id == profile.id && loaded.dictionaryLanguageId == profile.dictionaryLanguageId
    }

    private fun invalidateQueriesLocked() {
        lookupQueryProfile = null
        dictionaryRevision++
    }

    private fun rebuildLookupQueryLocked(profile: HoshiProfile) {
        lookupQueryProfile = null
        lookupQueryService.loadProfile(profile)
        lookupQueryProfile = profile
    }

    private fun DictionaryLookupQueryService.loadProfile(profile: HoshiProfile) {
        val paths = storage.enabledDictionaryPaths(profile.id)
        rebuild(
            termDictionaries = paths.getValue(DictionaryType.Term),
            frequencyDictionaries = paths.getValue(DictionaryType.Frequency),
            pitchDictionaries = paths.getValue(DictionaryType.Pitch),
            kanjiDictionaries = paths.getValue(DictionaryType.Kanji),
            dictionaryLanguageId = profile.dictionaryLanguageId,
        )
    }

    // A link may target a different language or dictionary set while the reader is still open.
    // Keep its native handle private, but serialize file access with installs and replacements.
    inner class ProfileLookup(private val profile: HoshiProfile) :
        DictionaryLookup(lookupQueryService.independentSession(), lookupQueryLock), AutoCloseable {
        private var revision = -1L
        private var closed = false

        override fun ensureLookupQueryReady() = synchronized(lookupQueryLock) {
            if (!closed && revision != dictionaryRevision) {
                check(storage.profileById(profile.id)?.dictionaryLanguageId == profile.dictionaryLanguageId)
                lookupQueryService.loadProfile(profile)
                revision = dictionaryRevision
            }
        }

        override fun close() {
            synchronized(lookupQueryLock) {
                closed = true
                lookupQueryService.release()
            }
        }
    }
}
