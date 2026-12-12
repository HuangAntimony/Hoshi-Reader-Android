package moe.antimony.hoshi.features.sasayaki

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

enum class SasayakiReaderSkipButtonAction(
    val label: String,
    val seconds: Int?,
) {
    Cue("1 sentence", null),
    Seconds5("5 seconds", 5),
    Seconds10("10 seconds", 10),
    Seconds15("15 seconds", 15),
    Seconds30("30 seconds", 30);

    companion object {
        fun fromStorage(value: String?): SasayakiReaderSkipButtonAction =
            entries.firstOrNull { it.name == value } ?: Cue
    }
}

enum class SasayakiTranscriptionPreset(val parallelism: Int) {
    Light(1), Balanced(2), Fast(3);

    companion object {
        fun fromStorage(value: String?): SasayakiTranscriptionPreset =
            entries.firstOrNull { it.name == value } ?: Balanced
    }
}

data class SasayakiSettings(
    val enabled: Boolean = true,
    val syncEnabled: Boolean = false,
    val showReaderToggle: Boolean = true,
    val showReaderBottomPlaybackControls: Boolean = true,
    val readerSkipButtonAction: SasayakiReaderSkipButtonAction = SasayakiReaderSkipButtonAction.Cue,
    val reverseVerticalReaderSkipButtons: Boolean = false,
    val showReaderRestartSentenceButton: Boolean = false,
    val copyAudiobookToPrivateStorage: Boolean = false,
    val pageAdvance: Boolean = false,
    val autoScroll: Boolean = true,
    val autoPause: Boolean = true,
    val transcriptionPreset: SasayakiTranscriptionPreset = SasayakiTranscriptionPreset.Balanced,
    val imageHoldSeconds: Float = SasayakiImageHoldDefaultSeconds,
    val lightTextColor: Long = 0xFF000000,
    val lightBackgroundColor: Long = 0x6687CEEB,
    val darkTextColor: Long = 0xFFFFFFFF,
    val darkBackgroundColor: Long = 0x6687CEEB,
) {
    fun textColor(dark: Boolean): Long =
        if (dark) darkTextColor else lightTextColor

    fun backgroundColor(dark: Boolean): Long =
        if (dark) darkBackgroundColor else lightBackgroundColor
}

const val SasayakiImageHoldDefaultSeconds = 1f
const val SasayakiImageHoldMinSeconds = 0f
const val SasayakiImageHoldMaxSeconds = 5f
const val SasayakiImageHoldStepSeconds = 0.5f
const val SasayakiImageHoldSliderSteps = 9

fun normalizeSasayakiImageHoldSeconds(value: Float): Float {
    val bounded = value.coerceIn(SasayakiImageHoldMinSeconds, SasayakiImageHoldMaxSeconds)
    return (bounded / SasayakiImageHoldStepSeconds).roundToInt() * SasayakiImageHoldStepSeconds
}

fun sasayakiImageHoldMillis(seconds: Float): Long =
    (normalizeSasayakiImageHoldSeconds(seconds) * 1_000f).roundToInt().toLong()

private val Context.sasayakiSettingsDataStore by preferencesDataStore(name = SasayakiSettingsRepository.DataStoreName)

fun Context.sasayakiSettingsRepository(): SasayakiSettingsRepository =
    SasayakiSettingsRepository(sasayakiSettingsDataStore)

class SasayakiSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<SasayakiSettings> = dataStore.data
        .map { preferences -> preferences.toSasayakiSettings() }

    suspend fun update(transform: (SasayakiSettings) -> SasayakiSettings) {
        dataStore.edit { preferences ->
            val current = preferences.toSasayakiSettings()
            preferences.writeSasayakiSettings(transform(current))
        }
    }

    private fun Preferences.toSasayakiSettings(): SasayakiSettings =
        SasayakiSettings(
            enabled = this[KEY_ENABLE] ?: true,
            syncEnabled = this[KEY_SYNC_ENABLED] ?: false,
            showReaderToggle = this[KEY_SHOW_READER_TOGGLE] ?: true,
            showReaderBottomPlaybackControls = this[KEY_SHOW_READER_BOTTOM_PLAYBACK_CONTROLS] ?: true,
            readerSkipButtonAction = SasayakiReaderSkipButtonAction.fromStorage(this[KEY_READER_SKIP_BUTTON_ACTION]),
            reverseVerticalReaderSkipButtons = this[KEY_REVERSE_VERTICAL_READER_SKIP_BUTTONS] ?: false,
            showReaderRestartSentenceButton = this[KEY_SHOW_READER_RESTART_SENTENCE_BUTTON] ?: false,
            copyAudiobookToPrivateStorage = this[KEY_COPY_AUDIOBOOK_TO_PRIVATE_STORAGE] ?: false,
            pageAdvance = this[KEY_PAGE_ADVANCE] ?: false,
            autoScroll = this[KEY_AUTO_SCROLL] ?: true,
            autoPause = this[KEY_AUTO_PAUSE] ?: true,
            transcriptionPreset = SasayakiTranscriptionPreset.fromStorage(this[KEY_TRANSCRIPTION_PRESET]),
            imageHoldSeconds = normalizeSasayakiImageHoldSeconds(
                this[KEY_IMAGE_HOLD_SECONDS] ?: SasayakiImageHoldDefaultSeconds,
            ),
            lightTextColor = this[KEY_LIGHT_TEXT_COLOR] ?: 0xFF000000,
            lightBackgroundColor = this[KEY_LIGHT_BACKGROUND_COLOR] ?: 0x6687CEEB,
            darkTextColor = this[KEY_DARK_TEXT_COLOR] ?: 0xFFFFFFFF,
            darkBackgroundColor = this[KEY_DARK_BACKGROUND_COLOR] ?: 0x6687CEEB,
        )

    private fun MutablePreferences.writeSasayakiSettings(settings: SasayakiSettings) {
        this[KEY_ENABLE] = settings.enabled
        this[KEY_SYNC_ENABLED] = settings.syncEnabled
        this[KEY_SHOW_READER_TOGGLE] = settings.showReaderToggle
        this[KEY_SHOW_READER_BOTTOM_PLAYBACK_CONTROLS] = settings.showReaderBottomPlaybackControls
        this[KEY_READER_SKIP_BUTTON_ACTION] = settings.readerSkipButtonAction.name
        this[KEY_REVERSE_VERTICAL_READER_SKIP_BUTTONS] = settings.reverseVerticalReaderSkipButtons
        this[KEY_SHOW_READER_RESTART_SENTENCE_BUTTON] = settings.showReaderRestartSentenceButton
        this[KEY_COPY_AUDIOBOOK_TO_PRIVATE_STORAGE] = settings.copyAudiobookToPrivateStorage
        this[KEY_PAGE_ADVANCE] = settings.pageAdvance
        this[KEY_AUTO_SCROLL] = settings.autoScroll
        this[KEY_AUTO_PAUSE] = settings.autoPause
        this[KEY_TRANSCRIPTION_PRESET] = settings.transcriptionPreset.name
        this[KEY_IMAGE_HOLD_SECONDS] = normalizeSasayakiImageHoldSeconds(settings.imageHoldSeconds)
        this[KEY_LIGHT_TEXT_COLOR] = settings.lightTextColor
        this[KEY_LIGHT_BACKGROUND_COLOR] = settings.lightBackgroundColor
        this[KEY_DARK_TEXT_COLOR] = settings.darkTextColor
        this[KEY_DARK_BACKGROUND_COLOR] = settings.darkBackgroundColor
    }

    companion object {
        const val DataStoreName = "sasayaki-settings"

        private val KEY_ENABLE = booleanPreferencesKey("enableSasayaki")
        private val KEY_SYNC_ENABLED = booleanPreferencesKey("sasayakiEnableSync")
        private val KEY_SHOW_READER_TOGGLE = booleanPreferencesKey("readerShowSasayakiToggle")
        private val KEY_SHOW_READER_BOTTOM_PLAYBACK_CONTROLS =
            booleanPreferencesKey("sasayakiShowReaderSkipButtons")
        private val KEY_READER_SKIP_BUTTON_ACTION = stringPreferencesKey("sasayakiReaderSkipButtonAction")
        private val KEY_REVERSE_VERTICAL_READER_SKIP_BUTTONS =
            booleanPreferencesKey("sasayakiReverseVerticalReaderSkipButtons")
        private val KEY_SHOW_READER_RESTART_SENTENCE_BUTTON =
            booleanPreferencesKey("showReaderRestartSentenceButton")
        private val KEY_COPY_AUDIOBOOK_TO_PRIVATE_STORAGE =
            booleanPreferencesKey("sasayakiCopyAudiobookToPrivateStorage")
        private val KEY_PAGE_ADVANCE = booleanPreferencesKey("pageAdvance")
        private val KEY_AUTO_SCROLL = booleanPreferencesKey("sasayakiAutoScroll")
        private val KEY_AUTO_PAUSE = booleanPreferencesKey("sasayakiAutoPause")
        private val KEY_TRANSCRIPTION_PRESET = stringPreferencesKey("sasayakiTranscriptionPreset")
        private val KEY_IMAGE_HOLD_SECONDS = floatPreferencesKey("sasayakiImageHoldSeconds")
        private val KEY_LIGHT_TEXT_COLOR = longPreferencesKey("sasayakiTextColor")
        private val KEY_LIGHT_BACKGROUND_COLOR = longPreferencesKey("sasayakiBackgroundColor")
        private val KEY_DARK_TEXT_COLOR = longPreferencesKey("sasayakiDarkTextColor")
        private val KEY_DARK_BACKGROUND_COLOR = longPreferencesKey("sasayakiDarkBackgroundColor")
    }
}

internal fun Color.toSasayakiColorLong(): Long =
    toArgb().toLong() and 0xFFFFFFFF

internal typealias SasayakiSettingsUpdate = (SasayakiSettings) -> SasayakiSettings
