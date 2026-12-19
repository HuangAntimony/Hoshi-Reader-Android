package moe.antimony.hoshi.features.tts

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import moe.antimony.hoshi.content.ContentLanguageProfile

@Serializable
data class TtsSourceSettings(
    val routing: TtsVoiceRouting = TtsVoiceRouting(),
    val rate: Float = 1f,
    val pitch: Float = 0f,
    val playbackRate: Float = 1f,
    val prefetchSentences: Int = 5,
    val sentencePauseMs: Long = 0,
    val options: TtsSynthesisOptions = TtsSynthesisOptions(),
) {
    internal fun normalized(id: String, custom: TtsCustomSource?): TtsSourceSettings {
        val online = TtsOnlineSource.from(id)
        val speed = custom?.normalizeRate(rate, routing.narration) ?: online?.normalizeRate(rate)
            ?: rate.takeIf { it.isFinite() }?.coerceIn(.5f, 3f) ?: 1f
        val range = if (custom == null) ttsPitchRange(online, routing.narration.ifBlank { "automatic" }) else null
        return copy(
            rate = speed,
            pitch = if (range != null && pitch.isFinite()) pitch.coerceIn(range) else 0f,
            playbackRate = normalizeTtsPlaybackRate(playbackRate),
            prefetchSentences = prefetchSentences.coerceIn(ttsPrefetchRange),
            sentencePauseMs = sentencePauseMs.coerceIn(0, ttsSentencePauseMaxMs),
            options = options.normalized(online),
        )
    }

    internal fun withRouting(value: TtsVoiceRouting) = copy(routing =
        if (value.enabled && !value.initialized) value.copy(dialogue = value.narration, initialized = true) else value)
}

@Serializable
data class TtsLanguageSettings(
    val engine: String = "",
    val sources: Map<String, TtsSourceSettings> = emptyMap(),
)

@Serializable
data class TtsSettings(
    val enabled: Boolean = false,
    val customSources: List<TtsCustomSource> = emptyList(),
    val online: Map<String, TtsOnlineConfig> = emptyMap(),
    val useRubyReadings: Boolean = true,
    val splitAtClausePunctuation: Boolean = false,
    // An empty map also marks an upgraded store, even before the first source is selected.
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault val languages: Map<String, TtsLanguageSettings> = emptyMap(),
    @Transient val languageId: String = ContentLanguageProfile.JapaneseLanguageId,
) {
    @Transient private val language = languages[languageId] ?: TtsLanguageSettings()
    @Transient private val active = source(language.engine)
    val engine get() = language.engine
    val voice get() = active.routing.narration
    val rate get() = active.rate
    val pitch get() = active.pitch
    val playbackRate get() = normalizeTtsPlaybackRate(active.playbackRate)
    val prefetchSentences get() = active.prefetchSentences.coerceIn(ttsPrefetchRange)
    val sentencePauseMs get() = active.sentencePauseMs.coerceIn(0, ttsSentencePauseMaxMs)

    internal fun source(id: String) = language.sources[id] ?: TtsSourceSettings()

    private fun withLanguage(value: TtsLanguageSettings) = copy(languages = languages + (languageId to value))

    internal fun selectSource(id: String) = if (engine == id) this else withLanguage(language.copy(engine = id))

    internal fun updateSource(id: String = engine, update: TtsSourceSettingsUpdate): TtsSettings {
        val value = update(source(id)).normalized(id, customSource(id))
        return withLanguage(language.copy(sources = language.sources + (id to value)))
    }

    /** Capture the displayed source before dispatch. A delayed edit must never reselect it. */
    internal fun sourceEdit(update: TtsSourceSettingsUpdate): TtsSettingsUpdate {
        val id = engine
        val protocol = customSource()?.protocol
        return { current ->
            if (current.customSource(id)?.protocol != protocol) current
            else current.updateSource(id, update)
        }
    }

    internal fun withRate(value: Float) = updateSource { it.copy(rate = value) }
    internal fun withOptions(value: TtsSynthesisOptions) = updateSource { it.copy(options = value) }
    internal fun options() = active.options.normalized(TtsOnlineSource.from(engine))
    internal fun routing(id: String = engine) = if (id == engine) active.routing else source(id).routing
    internal fun withRouting(value: TtsVoiceRouting) = updateSource { it.withRouting(value) }
    internal fun withVoice(value: String) = withRouting(routing().copy(narration = value))
}

typealias TtsSettingsUpdate = (TtsSettings) -> TtsSettings
internal typealias TtsSourceSettingsUpdate = (TtsSourceSettings) -> TtsSourceSettings
