package moe.antimony.hoshi.features.anki

import androidx.annotation.StringRes
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.diagnosticMessage

interface AnkiNoteMedia {
    fun addMediaFromUri(uriString: String, preferredName: String, mimeType: String): String?
    fun addMediaFromBytes(bytes: ByteArray, preferredName: String, mimeType: String): String? = null
    suspend fun addCoverFromBytes(bytes: ByteArray, preferredName: String, mimeType: String): String? =
        addMediaFromBytes(bytes, preferredName, mimeType)
}

interface AnkiBackend : AnkiNoteMedia {
    fun checkAvailability(): Boolean = isAvailable()
    fun isAvailable(): Boolean
    fun fetchDecks(): List<AnkiDeck>
    fun fetchNoteTypes(): List<AnkiNoteType>
    fun isDuplicate(
        deck: AnkiDeck,
        noteType: AnkiNoteType,
        key: String,
        duplicateScope: AnkiDuplicateScope,
        checkDuplicatesAcrossAllModels: Boolean,
    ): Boolean
    fun addNote(
        deck: AnkiDeck,
        noteType: AnkiNoteType,
        fieldsByName: Map<String, String>,
        tags: Set<String>,
        allowDupes: Boolean,
        duplicateScope: AnkiDuplicateScope,
        checkDuplicatesAcrossAllModels: Boolean,
    ): Boolean
    fun openNotes(
        deck: AnkiDeck,
        noteType: AnkiNoteType,
        key: String,
        duplicateScope: AnkiDuplicateScope,
        checkDuplicatesAcrossAllModels: Boolean,
    ): Boolean = false
    fun sync(): Boolean = false
}

enum class AnkiFetchFailure(
    @param:StringRes val userMessageRes: Int,
    val userMessage: String,
) {
    ApiUnavailable(
        R.string.anki_fetch_api_unavailable,
        "AnkiDroid is unavailable. Install AnkiDroid, then try again.",
    ),
    PermissionDenied(
        R.string.anki_fetch_permission_denied,
        "AnkiDroid database access was denied. Grant the permission to fetch decks and note types.",
    ),
    DeckListUnavailable(
        R.string.anki_fetch_deck_list_unavailable,
        "Unable to read AnkiDroid decks. Open AnkiDroid and try again.",
    ),
    ModelListUnavailable(
        R.string.anki_fetch_model_list_unavailable,
        "Unable to read AnkiDroid note types. Open AnkiDroid and try again.",
    ),
    ModelFieldsUnavailable(
        R.string.anki_fetch_model_fields_unavailable,
        "Unable to read fields for one or more AnkiDroid note types.",
    ),
    ProviderFailure(
        R.string.anki_fetch_provider_failure,
        "AnkiDroid did not respond while fetching decks and note types. Open AnkiDroid and try again.",
    ),
}

class AnkiFetchException(
    val failure: AnkiFetchFailure,
    override val message: String = failure.userMessage,
    override val cause: Throwable? = null,
) : RuntimeException(message, cause)

interface AnkiContentApi {
    fun deckList(): Map<Long, String>
    fun modelList(): Map<Long, String>
    fun fieldList(modelId: Long): List<String>
    fun findDuplicateNotes(
        deck: AnkiDeck,
        modelId: Long,
        key: String,
        duplicateScope: AnkiDuplicateScope,
        checkAllModels: Boolean,
    ): Boolean
    fun addNote(modelId: Long, deckId: Long, fields: Array<String>, tags: Set<String>): Long?
    fun addMediaFromUri(uriString: String, preferredName: String, mimeType: String): String? = null
    fun openNotes(query: String): Boolean = false
    fun sync(): Boolean = false
    fun isAvailable(): Boolean = true
}

class AnkiDroidBackendAdapter(
    private val api: AnkiContentApi,
    private val clientName: String = AnkiDroidClient.AnkiDroid.displayName,
) : AnkiBackend {
    override fun isAvailable(): Boolean = api.isAvailable()

    override fun fetchDecks(): List<AnkiDeck> =
        api.deckList()
            .map { (id, name) -> AnkiDeck(id, name) }
            .sortedAnkiDecks()

    override fun fetchNoteTypes(): List<AnkiNoteType> {
        val unreadableModels = mutableListOf<String>()
        val unreadableCauses = mutableListOf<Throwable>()
        val noteTypes = api.modelList().mapNotNull { (id, name) ->
            val fields = runCatching { api.fieldList(id) }
                .getOrElse { error ->
                    if (error is AnkiFetchException && error.failure == AnkiFetchFailure.ModelFieldsUnavailable) {
                        unreadableModels += name
                        if (error.message != error.failure.userMessage) unreadableCauses += error
                        else if (error.cause != null) unreadableCauses += error.cause!!
                        return@mapNotNull null
                    }
                    throw error
                }
            if (fields.isEmpty()) {
                unreadableModels += name
                null
            } else {
                AnkiNoteType(id = id, name = name, fields = fields)
            }
        }
        if (unreadableModels.isNotEmpty()) {
            val message = if (unreadableModels.size == 1) {
                "Unable to read fields for $clientName note type: ${unreadableModels.single()}."
            } else {
                "Unable to read fields for $clientName note types: ${unreadableModels.joinToString()}."
            }
            val cause = unreadableCauses.takeIf { it.isNotEmpty() }?.let { causes ->
                IllegalStateException(causes.joinToString("\n") { it.diagnosticMessage() }).apply {
                    causes.forEach(::addSuppressed)
                }
            }
            throw AnkiFetchException(AnkiFetchFailure.ModelFieldsUnavailable, message, cause)
        }
        return noteTypes
    }

    override fun isDuplicate(
        deck: AnkiDeck,
        noteType: AnkiNoteType,
        key: String,
        duplicateScope: AnkiDuplicateScope,
        checkDuplicatesAcrossAllModels: Boolean,
    ): Boolean =
        key.isNotBlank() && api.findDuplicateNotes(
            deck = deck,
            modelId = noteType.id,
            key = key,
            duplicateScope = duplicateScope,
            checkAllModels = checkDuplicatesAcrossAllModels,
        )

    override fun addNote(
        deck: AnkiDeck,
        noteType: AnkiNoteType,
        fieldsByName: Map<String, String>,
        tags: Set<String>,
        allowDupes: Boolean,
        duplicateScope: AnkiDuplicateScope,
        checkDuplicatesAcrossAllModels: Boolean,
    ): Boolean {
        val duplicateKey = noteType.fields.firstOrNull()?.let(fieldsByName::get).orEmpty()
        if (
            !allowDupes &&
            isDuplicate(
                deck = deck,
                noteType = noteType,
                key = duplicateKey,
                duplicateScope = duplicateScope,
                checkDuplicatesAcrossAllModels = checkDuplicatesAcrossAllModels,
            )
        ) return false
        val fields = noteType.fields.map { fieldsByName[it].orEmpty() }.toTypedArray()
        return api.addNote(
            modelId = noteType.id,
            deckId = deck.id,
            fields = fields,
            tags = tags,
        ) != null
    }

    override fun addMediaFromUri(uriString: String, preferredName: String, mimeType: String): String? =
        api.addMediaFromUri(uriString, preferredName, mimeType)

    override fun openNotes(
        deck: AnkiDeck,
        noteType: AnkiNoteType,
        key: String,
        duplicateScope: AnkiDuplicateScope,
        checkDuplicatesAcrossAllModels: Boolean,
    ): Boolean = api.openNotes(
        ankiNoteBrowserQuery(
            deck = deck,
            noteType = noteType,
            key = key,
            duplicateScope = duplicateScope,
            checkAllModels = checkDuplicatesAcrossAllModels,
        ),
    )

    override fun sync(): Boolean = api.sync()
}

internal fun List<AnkiDeck>.sortedAnkiDecks(): List<AnkiDeck> =
    sortedWith(
        compareBy<AnkiDeck, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
            .thenBy { it.name }
            .thenBy { it.id },
    )

internal fun ankiNoteBrowserQuery(
    deck: AnkiDeck,
    noteType: AnkiNoteType,
    key: String,
    duplicateScope: AnkiDuplicateScope,
    checkAllModels: Boolean,
): String {
    val firstField = noteType.fields.firstOrNull() ?: return ""
    val escapedKey = key.replace("\"", "")
    if (escapedKey.isBlank()) return ""
    return buildList {
        add("\"$firstField:$escapedKey\"")
        if (!checkAllModels) add("\"note:${noteType.name}\"")
        when (duplicateScope) {
            AnkiDuplicateScope.Collection -> Unit
            AnkiDuplicateScope.Deck -> add("\"deck:${deck.name}\"")
            AnkiDuplicateScope.DeckRoot -> add("\"deck:${deck.name.substringBefore("::")}\"")
        }
    }.joinToString(" ")
}
