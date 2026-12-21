package moe.antimony.hoshi.features.anki

import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.antimony.hoshi.dictionary.DictionaryCategory

@Serializable
data class AnkiDeck(
    val id: Long,
    val name: String,
)

@Serializable
data class AnkiNoteType(
    val id: Long,
    val name: String,
    val fields: List<String>,
)

@Serializable
enum class AnkiBackendKind {
    AnkiDroid,
    AnkiConnect,
}

@Serializable
enum class AnkiDuplicateScope {
    Collection,
    Deck,
    DeckRoot,
}

const val AnkiSettingsSchemaVersion = 2

@Serializable(with = AnkiFormatIconSerializer::class)
enum class AnkiFormatIcon {
    Square,
    SquareSmall,
    Circle,
    CircleSmall,
    Diamond,
    DiamondSmall,
}

object AnkiFormatIconSerializer : KSerializer<AnkiFormatIcon> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("AnkiFormatIcon", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: AnkiFormatIcon) {
        encoder.encodeString(value.storageValue)
    }

    override fun deserialize(decoder: Decoder): AnkiFormatIcon {
        val raw = decoder.decodeString()
        return AnkiFormatIcon.entries.firstOrNull { it.name == raw || it.storageValue == raw }
            ?: AnkiFormatIcon.Square
    }
}

private val AnkiFormatIcon.storageValue: String
    get() = when (this) {
        AnkiFormatIcon.Square -> "plus.square"
        AnkiFormatIcon.SquareSmall -> "plus.square.small"
        AnkiFormatIcon.Circle -> "plus.circle"
        AnkiFormatIcon.CircleSmall -> "plus.circle.small"
        AnkiFormatIcon.Diamond -> "plus.diamond"
        AnkiFormatIcon.DiamondSmall -> "plus.diamond.small"
    }

@Serializable
data class AnkiCardFormat(
    val id: String,
    val name: String,
    val icon: AnkiFormatIcon = AnkiFormatIcon.Square,
    val selectedDeckId: Long? = null,
    val selectedDeckName: String? = null,
    val selectedNoteTypeId: Long? = null,
    val selectedNoteTypeName: String? = null,
    val fieldMappings: Map<String, String> = emptyMap(),
    val tags: String = "",
)

@Serializable
data class AnkiSettings(
    val schemaVersion: Int = AnkiSettingsSchemaVersion,
    val cardFormats: List<AnkiCardFormat> = emptyList(),
    val backendKind: AnkiBackendKind = AnkiBackendKind.AnkiDroid,
    val ankiDroidClient: AnkiDroidClient = AnkiDroidClient.AnkiDroid,
    val ankiDroidClientRevision: Long = 0,
    val availableDecks: List<AnkiDeck> = emptyList(),
    val availableNoteTypes: List<AnkiNoteType> = emptyList(),
    val allowDupes: Boolean = false,
    val preventAccidentalDuplicates: Boolean = false,
    val checkDuplicatesAcrossAllModels: Boolean = false,
    val duplicateScope: AnkiDuplicateScope = AnkiDuplicateScope.Collection,
    val compactGlossaries: Boolean = false,
    val disableShowNotes: Boolean = false,
    val selectedGlossaryFallback: String = "",
    val popupSelectionTextFallback: String = "",
    val ankiDroidForceSync: Boolean = false,
    val ankiConnectUrl: String = "",
    val ankiConnectApiKey: String = "",
    val ankiConnectForceSync: Boolean = false,
)

const val MaxAnkiCardFormats = 3
internal const val DefaultAnkiTag = "hoshi"

internal fun AnkiSettings.addCardFormat(format: AnkiCardFormat): AnkiSettings =
    if (cardFormats.size >= MaxAnkiCardFormats || cardFormats.any { it.id == format.id }) {
        this
    } else {
        copy(cardFormats = cardFormats + format)
    }

internal fun AnkiSettings.duplicateCardFormat(
    sourceFormatId: String,
    newFormatId: String,
    newName: String,
): AnkiSettings {
    val source = cardFormats.firstOrNull { it.id == sourceFormatId } ?: return this
    return addCardFormat(source.copy(id = newFormatId, name = newName))
}

internal fun AnkiSettings.updateCardFormat(
    formatId: String,
    transform: (AnkiCardFormat) -> AnkiCardFormat,
): AnkiSettings {
    if (cardFormats.none { it.id == formatId }) return this
    return copy(cardFormats = cardFormats.map { format ->
        if (format.id == formatId) transform(format).copy(id = format.id) else format
    })
}

// Tags use the same template syntax but are independent of a note type's fields.
internal fun AnkiCardFormat.templateFor(field: String?): String =
    if (field == null) tags else fieldMappings[field].orEmpty()

internal fun AnkiSettings.withTemplate(
    target: AnkiCardFormat,
    field: String?,
    value: String,
): AnkiSettings {
    val current = cardFormat(target.id) ?: return this
    if (current.selectedNoteTypeId != target.selectedNoteTypeId ||
        current.selectedNoteTypeName != target.selectedNoteTypeName
    ) return this
    return updateCardFormat(target.id) { format ->
        when {
            field == null -> format.copy(tags = value)
            value.isBlank() -> format.copy(fieldMappings = format.fieldMappings - field)
            else -> format.copy(fieldMappings = format.fieldMappings + (field to value))
        }
    }
}

internal fun AnkiSettings.removeCardFormat(formatId: String): AnkiSettings =
    if (cardFormats.size <= 1 || cardFormats.none { it.id == formatId }) {
        this
    } else {
        copy(cardFormats = cardFormats.filterNot { it.id == formatId })
    }

internal fun AnkiSettings.cardFormat(id: String): AnkiCardFormat? = cardFormats.firstOrNull { it.id == id }

internal fun AnkiCardFormat.deckIn(decks: List<AnkiDeck>): AnkiDeck? =
    decks.firstOrNull { it.id == selectedDeckId } ?: decks.firstOrNull { it.name == selectedDeckName }

internal fun AnkiCardFormat.noteTypeIn(noteTypes: List<AnkiNoteType>): AnkiNoteType? =
    noteTypes.firstOrNull { it.id == selectedNoteTypeId } ?: noteTypes.firstOrNull { it.name == selectedNoteTypeName }

internal fun AnkiSettings.normalizedFormats(newFormatId: () -> String): AnkiSettings {
    val ids = mutableSetOf<String>()
    val formats = cardFormats.take(MaxAnkiCardFormats).map { format ->
        val id = format.id.takeIf { it.isNotBlank() && ids.add(it) } ?: newFormatId().also(ids::add)
        format.copy(id = id, name = format.name.ifBlank { "Default" })
    }.ifEmpty { listOf(defaultAnkiCardFormat(newFormatId())) }
    return copy(schemaVersion = AnkiSettingsSchemaVersion, cardFormats = formats)
}

internal fun defaultAnkiCardFormat(id: String): AnkiCardFormat =
    AnkiCardFormat(
        id = id,
        name = "Default",
        tags = DefaultAnkiTag,
    )

data class AnkiPopupFormat(
    val id: String,
    val icon: AnkiFormatIcon,
    val isValid: Boolean,
    val needsAudio: Boolean = false,
    val selectionFallbackNeedsAudio: Boolean = false,
    val glossaryFallbackNeedsAudio: Boolean = false,
)

@Serializable
internal data class AnkiDuplicateState(val isDuplicate: Boolean, val hasRemoteNote: Boolean)

data class AnkiPopupSettings(
    val formats: List<AnkiPopupFormat> = emptyList(),
    val isBackendAvailable: Boolean = false,
    val useAnkiConnect: Boolean = false,
    val selectionPreview: AnkiPreviewInput = AnkiPreviewInput.None,
    val glossaryPreview: AnkiPreviewInput = AnkiPreviewInput.None,
    val usesSelectedGlossary: Boolean = false,
    val allowDupes: Boolean = false,
    val preventAccidentalDuplicates: Boolean = false,
    val compactGlossaries: Boolean = false,
    val disableShowNotes: Boolean = false,
    val excludedDictionaries: List<String> = emptyList(),
)

internal val singleHandlebar = Regex("""\{[^{}]+\}""")
internal const val PopupSelectionToken = "{popup-selection-text}"

enum class AnkiPreviewInput { None, Glossaries, TermDetails }

internal fun String.previewInput(): AnkiPreviewInput = when {
    !AnkiHandlebarRenderer.isFallback(this) -> AnkiPreviewInput.None
    startsWith("{glossary") || startsWith("{single-glossary-") ||
        startsWith("{monolingual-definition") || startsWith("{bilingual-definition") -> AnkiPreviewInput.Glossaries
    startsWith("{pitch-accent-") || this == "{frequencies}" ||
        this == "{frequency-harmonic-rank}" || this == "{phonetic-transcriptions}" -> AnkiPreviewInput.TermDetails
    else -> AnkiPreviewInput.None
}

private val selectedGlossaryTokens = setOf("{selected-glossary}", "{selected-glossary-brief}", "{selected-glossary-no-dictionary}")

internal fun String.referencesSelectedGlossary(): Boolean = selectedGlossaryTokens.any { it in this }

internal data class AnkiHandlebarUsage(
    val direct: Boolean,
    val selectionFallback: Boolean,
    val glossaryFallback: Boolean,
) {
    fun needed(hasPopupSelection: Boolean, hasSelectedGlossary: Boolean): Boolean =
        direct || (!hasPopupSelection && selectionFallback) || (!hasSelectedGlossary && glossaryFallback)
}

internal fun Collection<String>.handlebarUsage(handlebar: String, settings: AnkiSettings) = AnkiHandlebarUsage(
    direct = any { handlebar in it },
    selectionFallback = settings.popupSelectionTextFallback == handlebar && any { PopupSelectionToken in it },
    glossaryFallback = settings.selectedGlossaryFallback == handlebar && any { it.referencesSelectedGlossary() },
)

internal fun Map<String, String>.activeAnkiFieldMappings(noteType: AnkiNoteType): Map<String, String> =
    noteType.fields.mapNotNull { field ->
        this[field]?.let { field to it }
    }.toMap()

@Serializable
data class DictionaryMedia(
    val dictionary: String,
    val path: String,
    val filename: String,
)

@Serializable
data class AnkiMiningPayload(
    val expression: String,
    val reading: String = "",
    val matched: String = "",
    val furigana: String = "",
    val furiganaPlain: String = "",
    val frequenciesHtml: String = "",
    val freqHarmonicRank: String = "",
    val glossary: String = "",
    val glossaryFirst: String = "",
    val singleGlossaries: Map<String, String> = emptyMap(),
    val pitchPositions: String = "",
    val pitchCategories: String = "",
    val pitchAccentGraphs: String = "",
    val phoneticTranscriptions: String = "",
    val popupSelectionText: String = "",
    val audio: String = "",
    val selectedDictionary: String = "",
    val dictionaryMedia: List<DictionaryMedia> = emptyList(),
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(rawJson: String): AnkiMiningPayload {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val singleGlossaries = root.string("singleGlossaries")
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
                .orEmpty()
            val dictionaryMedia = root.string("dictionaryMedia")
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { json.decodeFromString<List<DictionaryMedia>>(it) }.getOrNull() }
                .orEmpty()
            return AnkiMiningPayload(
                expression = root.string("expression"),
                reading = root.string("reading"),
                matched = root.string("matched"),
                furigana = root.string("furigana"),
                furiganaPlain = root.string("furiganaPlain"),
                frequenciesHtml = root.string("frequenciesHtml"),
                freqHarmonicRank = root.string("freqHarmonicRank"),
                glossary = root.string("glossary"),
                glossaryFirst = root.string("glossaryFirst"),
                singleGlossaries = singleGlossaries,
                pitchPositions = root.string("pitchPositions"),
                pitchCategories = root.string("pitchCategories"),
                pitchAccentGraphs = root.string("pitchAccentGraphs"),
                phoneticTranscriptions = root.string("phoneticTranscriptions"),
                popupSelectionText = root.string("popupSelectionText"),
                audio = root.string("audio"),
                selectedDictionary = root.string("selectedDictionary"),
                dictionaryMedia = dictionaryMedia,
            )
        }

        private fun JsonObject.string(key: String): String =
            this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    }
}

data class AnkiMiningContext(
    val sentence: String,
    val documentTitle: String? = null,
    val coverPath: String? = null,
    val sasayakiAudioPath: String? = null,
    val sentenceAudioPath: String? = null,
    val sentenceAudioSuppressed: Boolean = false,
    val sentenceOffset: Int? = null,
    val loadDictionaryMedia: ((DictionaryMedia) -> ByteArray?)? = null,
)

internal fun Map<String, String>.withAnkiMiningContext(context: AnkiMiningContext): Map<String, String> =
    this + AnkiHandlebarRenderer.contextValues(get("{sentence}").orEmpty(), context)

internal data class AnkiTermDictionary(
    val name: String,
    val category: DictionaryCategory,
)

internal object AnkiHandlebarRenderer {
    private val handlebarRegex = Regex("\\{[^}]*\\}")
    private val tagValueWhitespaceRegex = Regex("[\\p{Z}\\u0009-\\u000D\\u0085]+")
    private val glossaryHeaderRegex = Regex("""(<li data-dictionary="[^"]*">)<i>[^<]*</i> """)
    private val dictionaryLabelRegex = Regex("""<li data-dictionary="([^"]+)"><i>([^<]*)</i> """)
    private const val SingleGlossaryPrefix = "{single-glossary-"
    private const val BriefSuffix = "-brief"
    private const val NoDictionarySuffix = "-no-dictionary"

    fun contextValues(matched: String, context: AnkiMiningContext): Map<String, String> {
        val parts = clozeParts(matched, context)
        return mapOf(
            "{sentence}" to parts.sentence,
            "{document-title}" to context.documentTitle.orEmpty(),
            "{cloze-prefix}" to parts.prefix,
            "{cloze-body}" to parts.body,
            "{cloze-suffix}" to parts.suffix,
        )
    }

    // Resolve both selections from the same rich payload. Never synthesize an empty
    // media value in a duplicate key when the actual export only happens at mining.
    fun previewValues(
        values: Map<String, String>,
        fallback: String,
        selectedGlossaryFallback: String = "",
        loadTermDictionaries: () -> List<AnkiTermDictionary>,
    ): Map<String, String> {
        val previewGlossary = "{selected-glossary}" in values
        if (!previewGlossary && (!values[PopupSelectionToken].isNullOrEmpty() || !isFallback(fallback))) return values
        val payload = values["selectionDetails"]?.let { runCatching { AnkiMiningPayload.fromJson(it) }.getOrNull() }
        val dictionaries by lazy { loadTermDictionaries() }
        fun resolve(token: String): String? {
            if (!isFallback(token)) return ""
            values[token]?.let { return it }
            if (payload == null || token.previewInput() == AnkiPreviewInput.None) return null
            val order = if (payload.singleGlossaries.isEmpty() || !token.needsDictionaryOrder()) emptyList() else dictionaries
            return directValue(token, payload, AnkiMiningContext(""), order)
        }
        return values.toMutableMap().apply {
            if (values[PopupSelectionToken].isNullOrEmpty() && isFallback(fallback)) {
                val value = resolve(fallback)
                if (value == null) remove(PopupSelectionToken) else put(PopupSelectionToken, value)
            }
            if (previewGlossary) {
                val html = payload?.selectedGlossary() ?: resolve(selectedGlossaryFallback)
                for (token in selectedGlossaryTokens) {
                    if (html == null) remove(token) else put(token, formatSelectedGlossary(token, html))
                }
            }
        }
    }

    private fun String.needsDictionaryOrder(): Boolean =
        startsWith("{glossary-first") || startsWith("{monolingual-definition") || startsWith("{bilingual-definition")

    private fun AnkiMiningPayload.selectedGlossary(): String? = singleGlossaryForDictionaryOrNull(selectedDictionary)

    fun hasSelectedGlossary(payload: AnkiMiningPayload): Boolean = payload.selectedGlossary() != null

    private fun formatSelectedGlossary(token: String, html: String): String = when (token) {
        "{selected-glossary-brief}" -> stripGlossaryHeaders(html)
        "{selected-glossary-no-dictionary}" -> stripDictionaryName(html)
        else -> html
    }

    fun previewKey(template: String, values: Map<String, String>): String {
        if ('{' !in template) return ""
        values[template]?.let { return normalizeAnkiDictionaryHtml(it) }
        // Never query a partial key when a field also references unavailable media.
        val matches = handlebarRegex.findAll(template)
        if (matches.none() || matches.any { it.value !in values }) return ""
        return normalizeAnkiDictionaryHtml(handlebarRegex.replace(template) { match -> values.getValue(match.value) })
    }

    fun isFallback(token: String): Boolean =
        token !in NonFallbackHandlebars && singleHandlebar.matches(token)

    fun render(
        template: String,
        payload: AnkiMiningPayload,
        context: AnkiMiningContext,
        selectedGlossaryFallback: String = "",
        termDictionaries: List<AnkiTermDictionary> = emptyList(),
        popupSelectionTextFallback: String = "",
    ): String = handlebarRegex.replace(template) { match ->
        handlebarToValue(match.value, payload, context, selectedGlossaryFallback, popupSelectionTextFallback, termDictionaries)
    }

    fun renderTags(
        template: String,
        payload: AnkiMiningPayload,
        context: AnkiMiningContext,
        selectedGlossaryFallback: String = "",
        termDictionaries: List<AnkiTermDictionary> = emptyList(),
        popupSelectionTextFallback: String = "",
    ): String = handlebarRegex.replace(template) { match ->
        handlebarToValue(match.value, payload, context, selectedGlossaryFallback, popupSelectionTextFallback, termDictionaries)
            .split(tagValueWhitespaceRegex)
            .filter { it.isNotEmpty() }
            .joinToString("_")
    }

    private fun handlebarToValue(
        handlebar: String,
        payload: AnkiMiningPayload,
        context: AnkiMiningContext,
        selectedGlossaryFallback: String,
        popupSelectionTextFallback: String,
        termDictionaries: List<AnkiTermDictionary>,
    ): String {
        // Resolve exactly one fallback token. Neither selection can delegate to the other or itself.
        fun fallback(token: String): String =
            if (isFallback(token)) directValue(token, payload, context, termDictionaries) else ""

        return when (handlebar) {
            PopupSelectionToken -> payload.popupSelectionText.ifEmpty { fallback(popupSelectionTextFallback) }
            in selectedGlossaryTokens -> formatSelectedGlossary(
                handlebar,
                payload.selectedGlossary() ?: fallback(selectedGlossaryFallback),
            )
            else -> directValue(handlebar, payload, context, termDictionaries)
        }
    }

    private fun directValue(
        handlebar: String,
        payload: AnkiMiningPayload,
        context: AnkiMiningContext,
        termDictionaries: List<AnkiTermDictionary>,
    ): String {
        if (handlebar.startsWith(SingleGlossaryPrefix) && handlebar.endsWith('}')) {
            return payload.singleGlossaryHandlebarValue(handlebar)
        }
        return when (handlebar) {
            "{expression}" -> payload.expression
            "{reading}" -> payload.reading
            "{furigana}" -> payload.furigana
            "{furigana-plain}" -> payload.furiganaPlain
            "{audio}" -> payload.audio
            "{glossary}" -> payload.glossary
            "{glossary-brief}" -> stripGlossaryHeaders(payload.glossary)
            "{glossary-no-dictionary}" -> stripDictionaryName(payload.glossary)
            "{glossary-first}" -> payload.firstGlossary(termDictionaries)
            "{glossary-first-brief}" -> stripGlossaryHeaders(payload.firstGlossary(termDictionaries))
            "{glossary-first-no-dictionary}" -> stripDictionaryName(payload.firstGlossary(termDictionaries))
            "{monolingual-definition}" -> payload.firstGlossary(
                termDictionaries,
                DictionaryCategory.Monolingual,
            )
            "{monolingual-definition-brief}" -> stripGlossaryHeaders(
                payload.firstGlossary(termDictionaries, DictionaryCategory.Monolingual),
            )
            "{monolingual-definition-no-dictionary}" -> stripDictionaryName(
                payload.firstGlossary(termDictionaries, DictionaryCategory.Monolingual),
            )
            "{bilingual-definition}" -> payload.firstGlossary(
                termDictionaries,
                DictionaryCategory.Bilingual,
            )
            "{bilingual-definition-brief}" -> stripGlossaryHeaders(
                payload.firstGlossary(termDictionaries, DictionaryCategory.Bilingual),
            )
            "{bilingual-definition-no-dictionary}" -> stripDictionaryName(
                payload.firstGlossary(termDictionaries, DictionaryCategory.Bilingual),
            )
            "{monolingual-definition-fallback}" -> payload.firstGlossaryWithFallback(
                termDictionaries,
                DictionaryCategory.Monolingual,
                DictionaryCategory.Bilingual,
            )
            "{monolingual-definition-fallback-brief}" -> stripGlossaryHeaders(
                payload.firstGlossaryWithFallback(
                    termDictionaries,
                    DictionaryCategory.Monolingual,
                    DictionaryCategory.Bilingual,
                ),
            )
            "{monolingual-definition-fallback-no-dictionary}" -> stripDictionaryName(
                payload.firstGlossaryWithFallback(
                    termDictionaries,
                    DictionaryCategory.Monolingual,
                    DictionaryCategory.Bilingual,
                ),
            )
            "{bilingual-definition-fallback}" -> payload.firstGlossaryWithFallback(
                termDictionaries,
                DictionaryCategory.Bilingual,
                DictionaryCategory.Monolingual,
            )
            "{bilingual-definition-fallback-brief}" -> stripGlossaryHeaders(
                payload.firstGlossaryWithFallback(
                    termDictionaries,
                    DictionaryCategory.Bilingual,
                    DictionaryCategory.Monolingual,
                ),
            )
            "{bilingual-definition-fallback-no-dictionary}" -> stripDictionaryName(
                payload.firstGlossaryWithFallback(
                    termDictionaries,
                    DictionaryCategory.Bilingual,
                    DictionaryCategory.Monolingual,
                ),
            )
            "{selected-glossary-fallback}" -> payload.selectedGlossaryOrFallback()
            "{selected-glossary-brief-fallback}" -> stripGlossaryHeaders(payload.selectedGlossaryOrFallback())
            "{selected-glossary-no-dictionary-fallback}" -> stripDictionaryName(payload.selectedGlossaryOrFallback())
            "{sentence}" -> clozeParts(payload.matched, context).sentence
            "{cloze-prefix}" -> clozeParts(payload.matched, context).prefix
            "{cloze-body}" -> clozeParts(payload.matched, context).body
            "{cloze-suffix}" -> clozeParts(payload.matched, context).suffix
            "{frequencies}" -> payload.frequenciesHtml
            "{frequency-harmonic-rank}" -> payload.freqHarmonicRank
            "{pitch-accent-positions}" -> payload.pitchPositions
            "{pitch-accent-categories}" -> payload.pitchCategories
            "{pitch-accent-graphs}" -> payload.pitchAccentGraphs
            "{pitch-accent-graphs-first}" -> firstPitchAccentGraph(payload.pitchAccentGraphs)
            "{phonetic-transcriptions}" -> payload.phoneticTranscriptions
            "{document-title}" -> context.documentTitle.orEmpty()
            "{book-cover}" -> context.coverPath.orEmpty()
            "{sasayaki-audio}" -> context.sasayakiAudioPath.orEmpty()
            "{sentence-audio}" -> context.sentenceAudioPath.orEmpty()
            else -> ""
        }
    }

    private fun AnkiMiningPayload.singleGlossaryHandlebarValue(handlebar: String): String {
        val dictionary = handlebar.removePrefix(SingleGlossaryPrefix).removeSuffix("}")
        return when {
            dictionary.endsWith(BriefSuffix) -> {
                val baseDictionary = dictionary.removeSuffix(BriefSuffix)
                stripGlossaryHeaders(singleGlossaryForDictionary(baseDictionary))
            }
            dictionary.endsWith(NoDictionarySuffix) -> {
                val baseDictionary = dictionary.removeSuffix(NoDictionarySuffix)
                stripDictionaryName(singleGlossaryForDictionary(baseDictionary))
            }
            else -> singleGlossaryForDictionary(dictionary)
        }
    }

    private fun AnkiMiningPayload.selectedGlossaryOrFallback(): String =
        singleGlossaryForDictionary(selectedDictionary).ifBlank { glossaryFirst }

    private fun AnkiMiningPayload.firstGlossary(
        termDictionaries: List<AnkiTermDictionary>,
        category: DictionaryCategory? = null,
    ): String {
        if (termDictionaries.isEmpty()) {
            return if (category == null) glossaryFirst else ""
        }
        return termDictionaries.firstNotNullOfOrNull { dictionary ->
            if (
                dictionary.category == DictionaryCategory.Exclude ||
                category != null && dictionary.category != category
            ) {
                null
            } else {
                singleGlossaryForDictionaryOrNull(dictionary.name)
            }
        }.orEmpty()
    }

    private fun AnkiMiningPayload.firstGlossaryWithFallback(
        termDictionaries: List<AnkiTermDictionary>,
        preferredCategory: DictionaryCategory,
        fallbackCategory: DictionaryCategory,
    ): String = firstGlossary(termDictionaries, preferredCategory).ifEmpty {
        firstGlossary(termDictionaries, fallbackCategory)
    }

    private fun AnkiMiningPayload.singleGlossaryForDictionary(dictionary: String): String {
        return singleGlossaryForDictionaryOrNull(dictionary).orEmpty()
    }

    private fun AnkiMiningPayload.singleGlossaryForDictionaryOrNull(dictionary: String): String? {
        if (dictionary.isBlank()) return null
        singleGlossaries[dictionary]?.let { return it }
        val normalizedDictionary = dictionary.normalizedDictionaryName()
        return singleGlossaries.entries.firstOrNull { (name, _) ->
            name.normalizedDictionaryName() == normalizedDictionary
        }?.value
    }

    private fun stripGlossaryHeaders(html: String): String =
        glossaryHeaderRegex.replace(html) { match -> match.groupValues[1] }

    private fun stripDictionaryName(html: String): String =
        dictionaryLabelRegex.replace(html) { match ->
            val dict = match.groupValues[1]
            val label = match.groupValues[2]
            val stripped = label.replace(", $dict)", ")")
            if (stripped == "($dict)") {
                """<li data-dictionary="$dict">"""
            } else {
                """<li data-dictionary="$dict"><i>$stripped</i> """
            }
        }

    private fun String.normalizedDictionaryName(): String =
        trim().replace(Regex("""\s*\[[^]]+]\s*$"""), "")

    private fun clozeParts(matched: String, context: AnkiMiningContext): ClozeParts {
        if (matched.isBlank()) return ClozeParts(context.sentence, "", "")
        val offset = context.sentenceOffset
        val start = if (
            offset != null &&
            offset >= 0 &&
            offset + matched.length <= context.sentence.length &&
            context.sentence.regionMatches(offset, matched, 0, matched.length)
        ) {
            offset
        } else {
            context.sentence.indexOf(matched).takeIf { it >= 0 }
                ?: return ClozeParts(context.sentence, "", "")
        }
        return ClozeParts(
            prefix = context.sentence.substring(0, start),
            body = context.sentence.substring(start, start + matched.length),
            suffix = context.sentence.substring(start + matched.length),
        )
    }

    private fun firstPitchAccentGraph(html: String): String =
        Regex("""<svg\b[\s\S]*?</svg>""").find(html)?.value.orEmpty()

    private data class ClozeParts(
        val prefix: String,
        val body: String,
        val suffix: String,
    ) {
        val sentence: String get() = if (body.isEmpty()) prefix else "${prefix}<b>${body}</b>${suffix}"
    }

    private val NonFallbackHandlebars = selectedGlossaryTokens + setOf(
        PopupSelectionToken,
        "{selected-glossary-fallback}",
        "{selected-glossary-brief-fallback}",
        "{selected-glossary-no-dictionary-fallback}",
    )
}
