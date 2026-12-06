package moe.antimony.hoshi.features.anki

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.text.Normalizer
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class AnkiQueueDestination(val profileId: String, val endpointHash: String)

internal fun AnkiSettings.ankiConnectEndpoint(): String? =
    if (backendKind == AnkiBackendKind.AnkiConnect) {
        runCatching {
            val uri = AnkiConnectUrlValidator.requireValidEndpoint(ankiConnectUrl)
            val scheme = uri.scheme.lowercase()
            val defaultPort = if (scheme == "https") 443 else 80
            buildString {
                append(scheme).append("://")
                uri.rawUserInfo?.let { append(it).append('@') }
                append(uri.host.lowercase())
                if (uri.port >= 0 && uri.port != defaultPort) append(':').append(uri.port)
                append(uri.rawPath.ifEmpty { "/" })
                uri.rawQuery?.let { append('?').append(it) }
            }
        }.getOrNull()
    } else {
        null
    }

internal fun ankiQueueDestination(profileId: String, endpoint: String): AnkiQueueDestination {
    val hash = MessageDigest.getInstance("SHA-256").digest(endpoint.toByteArray()).toHexString()
    return AnkiQueueDestination(profileId, hash)
}

@Serializable
internal data class AnkiQueuedMedia(val filename: String, val mimeType: String)

@Serializable
internal data class AnkiQueuedNote(
    val id: String,
    val destination: AnkiQueueDestination,
    val addedAtMillis: Long,
    val word: String,
    val deck: AnkiDeck,
    val noteType: AnkiNoteType,
    val fields: Map<String, String>,
    val tags: Set<String>,
    val media: List<AnkiQueuedMedia>,
    val error: String? = null,
    val addStarted: Boolean = false,
) {
    fun matches(
        destination: AnkiQueueDestination,
        deck: AnkiDeck,
        noteType: AnkiNoteType,
        word: String,
        settings: AnkiSettings,
    ): Boolean {
        if (this.destination != destination || word.isBlank()) return false
        val firstField = this.noteType.fields.firstOrNull()?.let(fields::get) ?: return false
        if (!settings.checkDuplicatesAcrossAllModels && !this.noteType.name.equals(noteType.name, ignoreCase = true)) return false
        val deckMatches = when (settings.duplicateScope) {
            AnkiDuplicateScope.Collection -> true
            AnkiDuplicateScope.Deck -> this.deck.name.equals(deck.name, ignoreCase = true)
            AnkiDuplicateScope.DeckRoot -> this.deck.name.substringBefore("::").equals(deck.name.substringBefore("::"), ignoreCase = true)
        }
        return deckMatches && Normalizer.normalize(firstField, Normalizer.Form.NFC) == Normalizer.normalize(word, Normalizer.Form.NFC)
    }
}

internal class AnkiConnectQueue(
    private val root: File,
    private val io: CoroutineDispatcher,
    private val onEnqueued: () -> Unit = {},
) {
    private val lock = Mutex()
    private var loaded = false
    private val mutableNotes = MutableStateFlow<List<AnkiQueuedNote>>(emptyList())
    val notes = mutableNotes.asStateFlow()

    suspend fun load() = withContext(io) {
        lock.withLock { loadLocked() }
    }

    suspend fun enqueue(
        existingMatch: (AnkiQueuedNote, AnkiQueuedNote) -> Boolean = { _, _ -> false },
        prepare: suspend (String, File) -> AnkiQueuedNote?,
    ): AnkiQueuedNote? = withContext(io) {
        lock.withLock {
            loadLocked()
            val id = UUID.randomUUID().toString()
            val staged = root.resolve(".staged-$id")
            if (!staged.mkdirs()) throw IOException("Unable to stage Anki card")
            try {
                val prepared = prepare(id, staged) ?: return@withLock null
                val existing = mutableNotes.value.firstOrNull { existingMatch(it, prepared) }
                if (existing != null) return@withLock existing
                val note = prepared.copy(addedAtMillis = maxOf(
                    prepared.addedAtMillis, (mutableNotes.value.lastOrNull()?.addedAtMillis ?: 0) + 1,
                ))
                writeNote(staged, note)
                move(staged, root.resolve(id))
                mutableNotes.value += note
                onEnqueued()
                note
            } finally {
                staged.deleteRecursively()
            }
        }
    }

    suspend fun update(note: AnkiQueuedNote) = withContext(io) {
        lock.withLock {
            loadLocked()
            if (mutableNotes.value.none { it.id == note.id }) return@withLock
            writeNote(root.resolve(note.id), note)
            mutableNotes.value = mutableNotes.value.map { if (it.id == note.id) note else it }
        }
    }

    suspend fun remove(id: String) = withContext(io) {
        lock.withLock {
            loadLocked()
            removeLocked(id)
        }
    }

    suspend fun removeDeletedProfiles(existingProfiles: () -> Set<String>?) = withContext(io) {
        lock.withLock {
            loadLocked()
            val profiles = existingProfiles() ?: return@withLock
            mutableNotes.value.filter { it.destination.profileId !in profiles }.forEach { removeLocked(it.id) }
        }
    }

    private fun removeLocked(id: String) {
        if (mutableNotes.value.none { it.id == id }) return
        val removed = root.resolve(".removed-$id")
        move(root.resolve(id), removed)
        mutableNotes.value = mutableNotes.value.filterNot { it.id == id }
        removed.deleteRecursively()
    }

    fun mediaFile(note: AnkiQueuedNote, media: AnkiQueuedMedia): File {
        require(media.filename.isNotEmpty() && File(media.filename).name == media.filename &&
            media.filename != "." && media.filename != ".." && media.filename != Manifest)
        return root.resolve(note.id).resolve(media.filename)
    }

    private fun loadLocked() {
        if (loaded) return
        check(root.isDirectory || root.mkdirs()) { "Unable to open Anki queue" }
        val entries = root.listFiles() ?: throw IOException("Unable to list Anki queue")
        mutableNotes.value = entries.mapNotNull { file ->
            if (file.name.startsWith(".staged-") || file.name.startsWith(".removed-")) {
                file.deleteRecursively()
                return@mapNotNull null
            }
            if (runCatching { UUID.fromString(file.name) }.isFailure) return@mapNotNull null
            json.decodeFromString<AnkiQueuedNote>(file.resolve(Manifest).readText()).also { check(it.id == file.name) }
        }.sortedWith(compareBy(AnkiQueuedNote::addedAtMillis, AnkiQueuedNote::id))
        loaded = true
    }

    private fun writeNote(directory: File, note: AnkiQueuedNote) {
        val temporary = directory.resolve(".note.tmp")
        temporary.outputStream().use {
            it.write(json.encodeToString(note).toByteArray())
            it.fd.sync()
        }
        move(temporary, directory.resolve(Manifest))
    }

    private fun move(source: File, destination: File) {
        Files.move(source.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private companion object {
        const val Manifest = "note.json"
        val json = Json { ignoreUnknownKeys = true }
    }
}

internal class AnkiQueueMediaWriteException(cause: IOException) : IOException("Unable to save Anki media", cause)

internal class AnkiQueueMediaWriter(private val directory: File) : AnkiNoteMedia {
    private val stagedFiles = mutableMapOf<String, AnkiQueuedMedia>()
    val files: Collection<AnkiQueuedMedia> get() = stagedFiles.values

    override fun addMediaFromUri(uriString: String, preferredName: String, mimeType: String): String? = null

    override fun addMediaFromBytes(bytes: ByteArray, preferredName: String, mimeType: String): String {
        val filename = ankiConnectMediaFilename(preferredName)
        stagedFiles.getOrPut(filename) {
            try {
                directory.resolve(filename).outputStream().use { output ->
                    output.write(bytes)
                    output.fd.sync()
                }
            } catch (error: IOException) {
                throw AnkiQueueMediaWriteException(error)
            }
            AnkiQueuedMedia(filename, mimeType)
        }
        return ankiConnectMediaReference(filename, mimeType)
    }
}

internal data class AnkiQueueTarget(
    val destination: AnkiQueueDestination,
    val endpoint: String,
    val apiKey: String,
)

internal val AnkiProfileSettings.connectionTarget: AnkiQueueTarget?
    get() = settings.ankiConnectEndpoint()?.let { endpoint ->
        AnkiQueueTarget(ankiQueueDestination(profileId, endpoint), endpoint, settings.ankiConnectApiKey)
    }

internal data class AnkiQueueConnection(val target: AnkiQueueTarget, val reachable: Boolean)

internal data class AnkiMiningTarget(val profileId: String, val identity: AnkiConnectionIdentity)

internal val AnkiProfileSettings.miningTarget: AnkiMiningTarget
    get() = AnkiMiningTarget(profileId, settings.connectionIdentity)
