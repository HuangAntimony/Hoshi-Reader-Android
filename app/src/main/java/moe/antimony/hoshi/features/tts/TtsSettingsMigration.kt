package moe.antimony.hoshi.features.tts

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import moe.antimony.hoshi.content.ContentLanguageProfile

/** Read only the fields that moved. Shared credentials, service definitions and words decode normally. */
@Serializable
private data class LegacyCustomSettings(val id: String, val rate: Float = 1f, val format: TtsAudioFormat = TtsAudioFormat.Mp3)

@Serializable
private data class LegacyTtsSettings(
    val engine: String = "",
    val rate: Float = 1f,
    val pitch: Float = 0f,
    val playbackRate: Float = 1f,
    val prefetchSentences: Int = 5,
    val sentencePauseMs: Long = 0,
    val customSources: List<LegacyCustomSettings> = emptyList(),
    val parameters: Map<String, TtsSynthesisOptions> = emptyMap(),
    val routingByLanguageAndSource: Map<String, Map<String, TtsVoiceRouting>> = emptyMap(),
    val routingBySource: Map<String, TtsVoiceRouting> = emptyMap(),
) {
    fun migrate(settings: TtsSettings): TtsSettings {
        val custom = customSources.associateBy { it.id }
        val definitions = settings.customSources.associateBy { it.id }
        val shared = parameters.keys + settings.online.keys + custom.keys + engine
        return settings.copy(languages = ContentLanguageProfile.Supported.associate { profile ->
            val saved = routingByLanguageAndSource[profile.id].orEmpty()
            val routes = if (profile == ContentLanguageProfile.Japanese) routingBySource + saved else saved
            val sources = (shared + routes.keys).associateWith { id ->
                val service = custom[id]
                TtsSourceSettings(
                    routing = routes[id] ?: TtsVoiceRouting(),
                    rate = service?.rate ?: rate,
                    pitch = if (id == engine) pitch else 0f,
                    playbackRate = playbackRate,
                    prefetchSentences = prefetchSentences,
                    sentencePauseMs = sentencePauseMs,
                    options = service?.let { TtsSynthesisOptions(format = it.format) } ?: parameters[id] ?: TtsSynthesisOptions(),
                ).normalized(id, definitions[id])
            }
            profile.id to TtsLanguageSettings(engine, sources)
        })
    }
}

internal fun Json.decodeTtsPreferences(value: String?): TtsPreferences {
    if (value == null) return TtsPreferences()
    val root = parseToJsonElement(value).jsonObject
    val current = decodeFromJsonElement<TtsPreferences>(root)
    val settings = root["settings"]?.jsonObject ?: return current
    if ("languages" in settings) return current
    val legacy = decodeFromJsonElement<LegacyTtsSettings>(settings)
    return current.copy(settings = legacy.migrate(current.settings))
}
