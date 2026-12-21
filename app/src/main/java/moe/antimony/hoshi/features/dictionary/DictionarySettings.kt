package moe.antimony.hoshi.features.dictionary

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.R
import moe.antimony.hoshi.profiles.ProfileRepository
import moe.antimony.hoshi.profiles.HoshiProfile

@Serializable
enum class FrequencySortOrder(@get:StringRes val labelRes: Int) {
    Auto(R.string.dictionary_frequency_auto),
    Ascending(R.string.sort_ascending),
    Descending(R.string.sort_descending),
    Disabled(R.string.dictionary_frequency_disabled);

    val usesDictionary: Boolean get() = this == Ascending || this == Descending
}

fun DictionarySettings.withFrequencySortOrder(order: FrequencySortOrder, enabledTitles: List<String>): DictionarySettings =
    copy(
        frequencySortOrder = order,
        frequencySortDictionary = if (order.usesDictionary && frequencySortDictionary !in enabledTitles) {
            enabledTitles.firstOrNull().orEmpty()
        } else frequencySortDictionary,
    )

fun DictionarySettings.lookupOptions(): de.manhhao.hoshi.LookupOptions = de.manhhao.hoshi.LookupOptions(
    frequencyOrder = when (frequencySortOrder) {
        FrequencySortOrder.Auto -> de.manhhao.hoshi.LookupFrequencyOrder.Auto
        FrequencySortOrder.Ascending -> de.manhhao.hoshi.LookupFrequencyOrder.Ascending
        FrequencySortOrder.Descending -> de.manhhao.hoshi.LookupFrequencyOrder.Descending
        FrequencySortOrder.Disabled -> de.manhhao.hoshi.LookupFrequencyOrder.Disabled
    },
    frequencyDictionary = frequencySortDictionary.takeIf { frequencySortOrder.usesDictionary && it.isNotEmpty() },
)

enum class DictionaryCollapseMode(val rawValue: String, @get:StringRes val labelRes: Int) {
    ExpandAll("Expand All", R.string.dictionary_collapse_mode_expand_all),
    CollapseAll("Collapse All", R.string.dictionary_collapse_mode_collapse_all),
    Custom("Custom", R.string.dictionary_collapse_mode_custom),
}

enum class DictionaryUpdateInterval(
    val rawValue: String,
    val intervalMillis: Long,
    @get:StringRes val labelRes: Int,
) {
    Daily("Daily", 24L * 60L * 60L * 1000L, R.string.dictionary_update_interval_daily),
    Weekly("Weekly", 7L * 24L * 60L * 60L * 1000L, R.string.dictionary_update_interval_weekly),
    Monthly("Monthly", 30L * 24L * 60L * 60L * 1000L, R.string.dictionary_update_interval_monthly),
    ;

    companion object {
        fun fromRawValue(value: String?): DictionaryUpdateInterval? =
            entries.firstOrNull { it.rawValue == value }
    }
}

// The JSON file belongs to one profile. Operational preferences live only in DataStore.
@Serializable
data class DictionarySettings(
    @Transient val autoUpdateDictionaries: Boolean = true,
    @Transient val dictionaryUpdateInterval: DictionaryUpdateInterval = DictionaryUpdateInterval.Weekly,
    @Transient val lastDictionaryUpdateEpochMillis: Long? = null,
    val dictionaryTabDefault: Boolean = false,
    val scanNonJapaneseText: Boolean = true,
    val maxResults: Int = 16,
    val scanLength: Int = 16,
    val searchTextSize: Int = 22,
    val frequencySortOrder: FrequencySortOrder = FrequencySortOrder.Auto,
    val frequencySortDictionary: String = "",
    val collapseMode: DictionaryCollapseMode = DictionaryCollapseMode.ExpandAll,
    val expandFirstDictionary: Boolean = false,
    val collapsedDictionaries: Set<String> = emptySet(),
    val compactGlossaries: Boolean = true,
    val showExpressionTags: Boolean = false,
    val harmonicFrequency: Boolean = false,
    val deduplicatePitchAccents: Boolean = false,
    val compactPitchAccents: Boolean = true,
    @Transient val lowRamDictionaryImport: Boolean = false,
    val customCSS: String = "",
) {
    fun normalized(): DictionarySettings = copy(
        maxResults = maxResults.coerceIn(MIN_MAX_RESULTS, MAX_MAX_RESULTS),
        scanLength = scanLength.coerceIn(MIN_SCAN_LENGTH, MAX_SCAN_LENGTH),
        searchTextSize = searchTextSize.coerceIn(MIN_SEARCH_TEXT_SIZE, MAX_SEARCH_TEXT_SIZE),
    )

    companion object {
        const val MIN_MAX_RESULTS = 1
        const val MAX_MAX_RESULTS = 50
        const val MIN_SCAN_LENGTH = 1
        const val MAX_SCAN_LENGTH = 64
        const val MIN_SEARCH_TEXT_SIZE = 12
        const val MAX_SEARCH_TEXT_SIZE = 48
    }
}

private val Context.dictionarySettingsDataStore by preferencesDataStore(name = DictionarySettingsRepository.DataStoreName)

fun Context.dictionarySettingsRepository(
    profileRepository: ProfileRepository,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): DictionarySettingsRepository =
    DictionarySettingsRepository(
        dataStore = dictionarySettingsDataStore,
        profileRepository = profileRepository,
        ioDispatcher = ioDispatcher,
    )

class DictionarySettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val profileRepository: ProfileRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val version = MutableStateFlow(0)
    private val lock = Mutex()

    val settings: Flow<DictionarySettings> = settingsFor(null)

    internal fun settingsFor(profile: HoshiProfile?): Flow<DictionarySettings> =
        combine(dataStore.data, profileRepository.state, version) { preferences, state, _ ->
            lock.withLock {
                readProfile((profile ?: state.effectiveProfile).id).withGlobalPreferences(preferences)
            }
        }

    suspend fun update(transform: (DictionarySettings) -> DictionarySettings) =
        updateProfiles(all = false, transform)

    suspend fun updateAllProfiles(transform: (DictionarySettings) -> DictionarySettings) =
        updateProfiles(all = true, transform)

    private suspend fun updateProfiles(all: Boolean, transform: (DictionarySettings) -> DictionarySettings) {
        val state = profileRepository.state.value
        val active = state.effectiveProfile
        val targets = if (all) state.profiles else listOf(active)
        lock.withLock {
            val preferences = dataStore.data.first()
            for (profile in targets) {
                val current = readProfile(profile.id).withGlobalPreferences(preferences)
                val updated = transform(current).normalized()
                if (updated == current) continue
                if (updated.withGlobalPreferences(preferences) != current) {
                    saveProfile(profile.id, updated)
                }
                if (profile.id == active.id) dataStore.edit { it.writeGlobalPreferences(updated) }
            }
            version.value++
        }
    }

    private suspend fun readProfile(id: String): DictionarySettings = withContext(ioDispatcher) {
        val file = profileRepository.dictionarySettingsFile(id)
        if (!file.isFile) return@withContext DictionarySettings()
        runCatching { json.decodeFromString<DictionarySettings>(file.readText()).normalized() }
            .getOrDefault(DictionarySettings())
    }

    private suspend fun saveProfile(id: String, settings: DictionarySettings) = withContext(ioDispatcher) {
        val file = profileRepository.dictionarySettingsFile(id)
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(DictionarySettings.serializer(), settings))
    }

    private fun DictionarySettings.withGlobalPreferences(preferences: Preferences) = copy(
        autoUpdateDictionaries = preferences[KEY_AUTO_UPDATE_DICTIONARIES] ?: true,
        dictionaryUpdateInterval = DictionaryUpdateInterval.fromRawValue(preferences[KEY_DICTIONARY_UPDATE_INTERVAL])
            ?: DictionaryUpdateInterval.Weekly,
        lastDictionaryUpdateEpochMillis = preferences[KEY_LAST_DICTIONARY_UPDATE_EPOCH_MILLIS],
        lowRamDictionaryImport = preferences[KEY_LOW_RAM_DICTIONARY_IMPORT] ?: false,
    )

    private fun MutablePreferences.writeGlobalPreferences(settings: DictionarySettings) {
        this[KEY_AUTO_UPDATE_DICTIONARIES] = settings.autoUpdateDictionaries
        this[KEY_DICTIONARY_UPDATE_INTERVAL] = settings.dictionaryUpdateInterval.rawValue
        val lastUpdate = settings.lastDictionaryUpdateEpochMillis
        if (lastUpdate == null) remove(KEY_LAST_DICTIONARY_UPDATE_EPOCH_MILLIS)
        else this[KEY_LAST_DICTIONARY_UPDATE_EPOCH_MILLIS] = lastUpdate
        this[KEY_LOW_RAM_DICTIONARY_IMPORT] = settings.lowRamDictionaryImport
    }

    companion object {
        const val DataStoreName = "dictionary-settings"

        private val KEY_AUTO_UPDATE_DICTIONARIES = booleanPreferencesKey("autoUpdateDictionaries")
        private val KEY_DICTIONARY_UPDATE_INTERVAL = stringPreferencesKey("dictionaryUpdateInterval")
        private val KEY_LAST_DICTIONARY_UPDATE_EPOCH_MILLIS = longPreferencesKey("lastDictionaryUpdateEpochMillis")
        private val KEY_LOW_RAM_DICTIONARY_IMPORT = booleanPreferencesKey("lowRamDictionaryImport")
        private val json = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
