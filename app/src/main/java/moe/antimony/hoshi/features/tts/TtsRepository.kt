package moe.antimony.hoshi.features.tts

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.antimony.hoshi.profiles.ProfileRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val ttsPlaybackRateRange = .5f..3f
internal fun normalizeTtsPlaybackRate(rate: Float): Float = if (rate.isFinite()) rate.coerceIn(ttsPlaybackRateRange) else 1f
internal val ttsPrefetchRange = 1..20
@Serializable
data class TtsPreferences(val settings: TtsSettings = TtsSettings(), val words: List<TtsWord> = emptyList())
private val Context.ttsStore by preferencesDataStore("japanese_tts")

@Singleton
class TtsRepository internal constructor(
    private val store: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>,
    private val language: Flow<String> = flowOf("ja"),
) {
    @Inject constructor(@ApplicationContext context: Context, profiles: ProfileRepository) : this(context.ttsStore,
        profiles.state.map { it.effectiveContentLanguageProfile.id }.distinctUntilChanged())
    private val key = stringPreferencesKey("preferences")
    private val json = Json { ignoreUnknownKeys = true }
    val preferences = combine(store.data, language) { data, languageId ->
        decode(data[key]).let { it.copy(settings = it.settings.copy(languageId = languageId)) }
    }.distinctUntilChanged()
    private val reloadRequests = MutableStateFlow(0)
    internal val preferencesReloads = reloadRequests.asStateFlow()

    /** A settings retry also recovers readers and other retained routes whose read flow failed. */
    fun retryPreferences() { reloadRequests.update { it + 1 } }

    suspend fun enabled(enabled: Boolean) {
        store.edit {
            val current = decode(it[key])
            it[key] = json.encodeToString(current.copy(settings = current.settings.copy(enabled = enabled)))
        }
        retryPreferences()
    }

    /** Disabled is a deliberate no-op; real storage/synthesis failures and caller cancellation propagate. */
    internal suspend fun <T> whileEnabled(action: suspend (TtsPreferences) -> T): T? = try {
        coroutineScope {
            val current = preferences.first()
            if (!current.settings.enabled) return@coroutineScope null
            val work = async { action(current) }
            val watcher = launch {
                preferences.first { !it.settings.enabled || it.settings.languageId != current.settings.languageId }
                work.cancel(TtsDisabledCancellation())
            }
            try { work.await() } finally { watcher.cancel() }
        }
    } catch (_: TtsDisabledCancellation) { null }
    private fun decode(value: String?) = json.decodeTtsPreferences(value)

    suspend fun settings(update: TtsSettingsUpdate) = settings(language.first(), update)

    /** The caller captures the displayed language before launching its write coroutine. */
    suspend fun settings(languageId: String, update: TtsSettingsUpdate) {
        store.edit {
            val current = decode(it[key])
            val next = update(current.settings.copy(languageId = languageId))
            it[key] = json.encodeToString(current.copy(settings = next))
        }
    }

    suspend fun useRubyReadings(enabled: Boolean) {
        store.edit {
            val current = decode(it[key])
            it[key] = json.encodeToString(current.copy(settings = current.settings.copy(useRubyReadings = enabled)))
        }
    }
    suspend fun configure(source: TtsOnlineSource, config: TtsOnlineConfig) {
        store.edit {
            val old = decode(it[key])
            it[key] = json.encodeToString(old.copy(settings = old.settings.copy(online = old.settings.online + (source.id to config))))
        }
    }
    suspend fun removeOnlineKey(source: TtsOnlineSource) {
        store.edit {
            val current = decode(it[key])
            val config = current.settings.online[source.id] ?: return@edit
            it[key] = json.encodeToString(current.copy(settings = current.settings.copy(
                online = current.settings.online + (source.id to config.copy(encryptedKey = "")))))
        }
    }
    suspend fun saveSource(source: TtsCustomSource) = saveSource(source, language.first())

    suspend fun saveSource(source: TtsCustomSource, languageId: String) {
        val value = source.validate()
        settings(languageId) { it.withCustomSource(value) }
    }

    suspend fun deleteSource(id: String) {
        store.edit {
            val current = decode(it[key])
            val next = current.settings.copy(
                customSources = current.settings.customSources.filterNot { source -> source.id == id },
                languages = current.settings.languages.mapValues { (_, language) ->
                    language.copy(engine = if (language.engine == id) "" else language.engine, sources = language.sources - id)
                },
            )
            it[key] = json.encodeToString(current.copy(settings = next))
        }
    }
    suspend fun save(word: TtsWord): TtsWordError? {
        var error: TtsWordError? = null
        store.edit {
            val old = decode(it[key])
            error = validateTtsWord(word, old.words)
            if (error == null) it[key] = json.encodeToString(old.copy(words = old.words.filterNot { w -> w.id == word.id } + word))
        }
        return error
    }
    suspend fun delete(id: String) {
        store.edit { it[key] = json.encodeToString(decode(it[key]).let { old -> old.copy(words = old.words.filterNot { w -> w.id == id }) }) }
    }
}

private class TtsDisabledCancellation : CancellationException("TTS disabled")
