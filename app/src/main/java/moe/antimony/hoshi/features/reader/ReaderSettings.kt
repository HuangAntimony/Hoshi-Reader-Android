package moe.antimony.hoshi.features.reader

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.display.AppDisplayMigrationPayload
import moe.antimony.hoshi.features.display.AppDisplaySettings
import moe.antimony.hoshi.features.display.AppDisplaySettingsMigrationSource
import moe.antimony.hoshi.features.display.DisplayPalettePreset
import moe.antimony.hoshi.features.display.LegacyDisplaySettingsSnapshot
import moe.antimony.hoshi.features.display.LegacyDisplayTheme
import moe.antimony.hoshi.features.display.resolveDisplaySettings
import moe.antimony.hoshi.features.sync.StatisticsSyncMode
import moe.antimony.hoshi.profiles.ProfileRepository
import java.io.File
import java.io.IOException
import java.util.Locale

internal const val ReaderPopupScaleMin = 0.8
internal const val ReaderPopupScaleMax = 2.0
internal const val ReaderPopupScaleStep = 0.05
internal const val ReaderPopupScaleSliderSteps = 23
internal const val ReaderTopSafeAreaDefaultDp = 30
internal const val ReaderTopSafeAreaMinDp = ReaderTopSafeAreaDefaultDp
internal const val ReaderTopSafeAreaMaxDp = 72
internal const val ReaderTopSafeAreaStepDp = 2
internal const val ReaderBottomSafeAreaDefaultDp = 18
internal const val ReaderBottomSafeAreaMinDp = ReaderBottomSafeAreaDefaultDp
internal const val ReaderBottomSafeAreaMaxDp = 72
internal const val ReaderBottomSafeAreaStepDp = 2

internal fun Double.coerceReaderPopupScale(): Double =
    coerceIn(ReaderPopupScaleMin, ReaderPopupScaleMax)

internal fun Int.coerceReaderTopSafeAreaDp(): Int {
    val clamped = coerceIn(ReaderTopSafeAreaMinDp, ReaderTopSafeAreaMaxDp)
    val offset = clamped - ReaderTopSafeAreaMinDp
    val lower = ReaderTopSafeAreaMinDp + (offset / ReaderTopSafeAreaStepDp) * ReaderTopSafeAreaStepDp
    val upper = (lower + ReaderTopSafeAreaStepDp).coerceAtMost(ReaderTopSafeAreaMaxDp)
    return if (clamped - lower < upper - clamped) lower else upper
}

internal fun Int.coerceReaderBottomSafeAreaDp(): Int {
    val clamped = coerceIn(ReaderBottomSafeAreaMinDp, ReaderBottomSafeAreaMaxDp)
    val offset = clamped - ReaderBottomSafeAreaMinDp
    val lower = ReaderBottomSafeAreaMinDp + (offset / ReaderBottomSafeAreaStepDp) * ReaderBottomSafeAreaStepDp
    val upper = (lower + ReaderBottomSafeAreaStepDp).coerceAtMost(ReaderBottomSafeAreaMaxDp)
    return if (clamped - lower < upper - clamped) lower else upper
}

// Profile JSON contains appearance only. Global preferences and the active palette are overlaid at runtime.
@Serializable
data class ReaderSettings(
    val theme: ReaderTheme = ReaderTheme.System,
    val eInkMode: Boolean = false,
    val uiTheme: ReaderInterfaceTheme = ReaderInterfaceTheme.System,
    val systemLightSepia: Boolean = false,
    val sepiaInvertInDark: Boolean = false,
    val customBackgroundColor: Long = 0xFFFFFFFF,
    val customTextColor: Long = 0xFF000000,
    val customInfoColor: Long = 0xFF999999,
    val verticalWriting: Boolean = true,
    val selectedFont: String = ReaderFontManager.defaultMinchoFont,
    val selectedFontFamilyId: String? = null,
    val selectedFontVariantId: String? = null,
    val fontVariantSelections: Map<String, String> = emptyMap(),
    val fontSize: Int = 22,
    val furiganaMode: FuriganaMode = FuriganaMode.Off,
    val viewMode: ReaderViewMode = ReaderViewMode.Paginated,
    val disablePageSwipes: Boolean = false,
    val pageTurnAnimation: ReaderPageTurnAnimation = ReaderPageTurnAnimation.Curl,
    val paragraphMode: Boolean = false,
    val maxSentencesPerPage: Int = 0,
    val splitDialogue: Boolean = false,
    val centerText: Boolean = true,
    val textAnimation: Boolean = false,
    val textSpeed: Int = 35,
    val paragraphClickAdvance: Boolean = false,
    @Transient val statisticsAutostartOnBookOpen: Boolean = false,
    @Transient val statisticsAutostartOnPageTurn: Boolean = false,
    @Transient val statisticsResetMinutes: Int = 0,
    @Transient val statisticsSyncEnabled: Boolean = true,
    @Transient val statisticsSyncMode: StatisticsSyncMode = StatisticsSyncMode.Merge,
    val showStatisticsToggle: Boolean = false,
    val showReadingSpeed: Boolean = false,
    val showReadingTime: Boolean = false,
    val horizontalPadding: Int = 5,
    val verticalPadding: Int = 0,
    val topSafeAreaDp: Int = ReaderTopSafeAreaDefaultDp,
    val bottomSafeAreaDp: Int = ReaderBottomSafeAreaDefaultDp,
    val avoidPageBreak: Boolean = false,
    val justifyText: Boolean = false,
    val blurImages: Boolean = false,
    val layoutAdvanced: Boolean = false,
    val lineHeight: Double = 1.65,
    val characterSpacing: Double = 0.0,
    val paragraphSpacing: Double = 0.0,
    val showTitle: Boolean = true,
    val showProgress: Boolean = true,
    val showChapterProgress: Boolean = false,
    val progressCount: ReaderProgressCount = ReaderProgressCount.Characters,
    val showPercentage: Boolean = true,
    val alwaysShowProgress: Boolean = true,
    val showProgressTop: Boolean = true,
    val showProgressScrubber: Boolean = true,
    val showReaderBackButton: Boolean = true,
    val popupWidth: Int = 500,
    val popupHeight: Int = 500,
    val popupScale: Double = 1.0,
    val popupActionBar: Boolean = false,
    val popupFullWidth: Boolean = false,
    val popupSwipeToDismiss: Boolean = true,
    val popupSwipeThreshold: Int = 30,
    val popupReducedMotionScrolling: Boolean = false,
    val popupReducedMotionScrollPercent: Int = 100,
    val popupReducedMotionSwipeThreshold: Int = 40,
    @Transient val volumeKeysTurnPages: Boolean = false,
    @Transient val volumeKeysNavigatePopupTerms: Boolean = false,
    @Transient val volumeKeysNavigateLibrary: Boolean = false,
    @Transient val volumeKeysSeekSasayaki: Boolean = false,
    @Transient val reverseVolumeKeyDirection: Boolean = false,
    @Transient val exitReaderOnFirstBack: Boolean = false,
    @Transient val keepScreenOnWhileReading: Boolean = false,
    @Transient val lockCurrentOrientation: Boolean = false,
    @Transient val openLastReadBookOnLaunch: Boolean = false,
    @Transient val displaySettings: AppDisplaySettings? = null,
) {
    val continuousMode: Boolean
        get() = viewMode == ReaderViewMode.Continuous

    val supportsPageTurnAnimation: Boolean
        get() = viewMode == ReaderViewMode.Paginated && !paragraphMode && !eInkMode

    val writingModeCss: String
        get() = if (verticalWriting) "vertical-rl" else "horizontal-tb"

    val imageWidthViewportRatio: Double
        get() = (100 - horizontalPadding).coerceAtLeast(1) / 100.0

    val imageHeightViewportRatio: Double
        get() = (100 - verticalPadding).coerceAtLeast(1) / 100.0

    val continuousViewportHorizontalPaddingRatio: Double
        get() = if (continuousMode && verticalWriting) {
            horizontalPadding.coerceAtLeast(0) / 200.0
        } else {
            0.0
        }

    val continuousViewportVerticalPaddingRatio: Double
        get() = if (continuousMode && !verticalWriting) {
            verticalPadding.coerceAtLeast(0) / 200.0
        } else {
            0.0
        }

    val columnGapCss: String
        get() {
            if (verticalWriting) {
                return "var(--hoshi-vertical-padding-gap, ${verticalPadding}vh)"
            }
            return "${horizontalPadding}vw"
        }

    val verticalPaddingBlockCss: String
        get() = "var(--hoshi-vertical-padding-block, ${(verticalPadding / 2.0).cssNumber()}vh)"

    val pagePaddingCss: String
        get() = "$verticalPaddingBlockCss ${(horizontalPadding / 2.0).cssNumber()}vw"

    val bottomPaddingCss: String
        get() = verticalPaddingBlockCss

    val imageMaxWidthFallbackCss: String
        get() = "${100 - horizontalPadding}vw"

    val imageMaxHeightFallbackCss: String
        get() = "var(--page-height, 100vh)"

    val trailingSpacerHeightCss: String
        get() = if (verticalWriting) bottomPaddingCss else "0"

    val trailingSpacerWidthCss: String
        get() = if (verticalWriting) "0" else "${(horizontalPadding / 2.0).cssNumber()}vw"

    fun backgroundColor(systemDark: Boolean): Long {
        displaySettings?.let { return resolveDisplaySettings(it, systemDark).backgroundColor }
        if (eInkMode) {
            return if (usesDarkInterface(systemDark)) 0xFF000000 else 0xFFFFFFFF
        }
        return when (theme) {
            ReaderTheme.System -> if (systemDark) 0xFF000000 else if (systemLightSepia) 0xFFF2E2C9 else 0xFFFFFFFF
            ReaderTheme.Dark -> 0xFF000000
            ReaderTheme.Sepia -> if (sepiaInvertInDark && systemDark) 0xFF17150F else 0xFFF2E2C9
            ReaderTheme.Light -> 0xFFFFFFFF
            ReaderTheme.Custom -> customBackgroundColor
        }
    }

    fun backgroundColorCss(systemDark: Boolean): String =
        backgroundColor(systemDark).toReaderCssColor(
            includeAlpha = displaySettings?.let {
                val resolved = resolveDisplaySettings(it, systemDark)
                !resolved.eInkMode && resolved.palette == DisplayPalettePreset.Custom
            } ?: (!eInkMode && theme == ReaderTheme.Custom),
        )

    internal fun textColor(systemDark: Boolean): Long {
        displaySettings?.let { return resolveDisplaySettings(it, systemDark).textColor }
        if (eInkMode) {
            return if (usesDarkInterface(systemDark)) 0xFFFFFFFF else 0xFF000000
        }
        return when (theme) {
            ReaderTheme.System -> if (systemDark) 0xFFFFFFFF else if (systemLightSepia) 0xFF332A1B else 0xFF000000
            ReaderTheme.Light -> 0xFF000000
            ReaderTheme.Dark -> 0xFFFFFFFF
            ReaderTheme.Sepia -> if (sepiaInvertInDark && systemDark) 0xFFF2E2C9 else 0xFF332A1B
            ReaderTheme.Custom -> customTextColor
        }
    }

    fun textColorCss(systemDark: Boolean): String {
        displaySettings?.let {
            val resolved = resolveDisplaySettings(it, systemDark)
            return resolved.textColor.toDisplayCssColor(!resolved.eInkMode && resolved.palette == DisplayPalettePreset.Custom)
        }
        val color = textColor(systemDark)
        return if (!eInkMode && theme == ReaderTheme.Custom) color.toReaderCssColor(includeAlpha = true)
            else color.toDisplayCssColor(includeAlpha = false)
    }
}

private fun Long.toDisplayCssColor(includeAlpha: Boolean): String = when (this) {
    0xFF332A1BL -> "#332A1B"
    0xFFF2E2C9L -> "#F2E2C9"
    else -> toReaderCssColor(includeAlpha)
}

internal fun ReaderSettings.withFontSelection(
    family: ReaderFontFamily,
    variant: ReaderFontVariant,
): ReaderSettings {
    val legacyName = if (family.source == ReaderFontSource.PUBLISHER) {
        ReaderFontManager.publisherFont
    } else {
        family.displayName
    }
    return copy(
        selectedFont = legacyName,
        selectedFontFamilyId = family.id,
        selectedFontVariantId = variant.id,
        fontVariantSelections = fontVariantSelections + (family.id to variant.id),
    )
}

internal fun ReaderSettings.withDefaultFont(): ReaderSettings = copy(
    selectedFont = ReaderFontManager.defaultMinchoFont,
    selectedFontFamilyId = ReaderFontManager.systemMinchoFamilyId,
    selectedFontVariantId = "wght-400-normal",
    fontVariantSelections = fontVariantSelections +
        (ReaderFontManager.systemMinchoFamilyId to "wght-400-normal"),
)

@Serializable
enum class FuriganaMode(@param:StringRes val labelResId: Int) {
    Off(R.string.reader_furigana_off),
    Dimmed(R.string.reader_furigana_dimmed),
    Toggle(R.string.reader_furigana_toggle),
    Hidden(R.string.reader_furigana_hidden),
}

enum class ReaderTheme { System, Light, Dark, Sepia, Custom }

enum class ReaderInterfaceTheme {
    System,
    Light,
    Dark;

    fun usesDarkInterface(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }
}

enum class ReaderViewMode { Paginated, Continuous }

enum class ReaderPageTurnAnimation { Off, Curl, Card }

internal data class LegacyStatisticsAutostart(
    val onBookOpen: Boolean,
    val onPageTurn: Boolean,
)

internal fun migrateLegacyStatisticsAutostart(rawValue: String?): LegacyStatisticsAutostart =
    when (rawValue) {
        "On" -> LegacyStatisticsAutostart(onBookOpen = true, onPageTurn = false)
        "Page Turn" -> LegacyStatisticsAutostart(onBookOpen = false, onPageTurn = true)
        else -> LegacyStatisticsAutostart(onBookOpen = false, onPageTurn = false)
    }

fun ReaderSettings.usesDarkInterface(systemDark: Boolean): Boolean =
    displaySettings?.let { resolveDisplaySettings(it, systemDark).isDark } ?: when (theme) {
        ReaderTheme.System -> systemDark
        ReaderTheme.Light -> false
        ReaderTheme.Dark -> true
        ReaderTheme.Sepia -> sepiaInvertInDark && systemDark
        ReaderTheme.Custom -> uiTheme.usesDarkInterface(systemDark)
    }

fun ReaderSettings.usesDarkSystemBarIcons(systemDark: Boolean): Boolean =
    !usesDarkInterface(systemDark)

fun ReaderSettings.usesSepiaLightContent(systemDark: Boolean): Boolean =
    displaySettings?.let { global ->
        val resolved = resolveDisplaySettings(global, systemDark)
        !resolved.eInkMode && resolved.palette == DisplayPalettePreset.Sepia
    } ?: (!eInkMode && (
        theme == ReaderTheme.Sepia && !(sepiaInvertInDark && systemDark) ||
            theme == ReaderTheme.System && systemLightSepia && !systemDark
        ))

fun ReaderSettings.resolvedForDisplay(systemDark: Boolean): ReaderSettings {
    val global = displaySettings ?: return this
    val resolved = resolveDisplaySettings(global, systemDark)
    val baseColors = resolveDisplaySettings(global.copy(eInkMode = false), systemDark)
    val selection = resolved.selection
    val projectedTheme = if (resolved.eInkMode) {
        if (resolved.isDark) ReaderTheme.Dark else ReaderTheme.Light
    } else when (selection.preset) {
        DisplayPalettePreset.Light -> ReaderTheme.Light
        DisplayPalettePreset.Sepia -> ReaderTheme.Sepia
        DisplayPalettePreset.Dark -> ReaderTheme.Dark
        DisplayPalettePreset.DarkSepia,
        DisplayPalettePreset.Custom,
        -> ReaderTheme.Custom
    }
    return copy(
        theme = projectedTheme,
        eInkMode = global.eInkMode,
        uiTheme = if (resolved.isDark) ReaderInterfaceTheme.Dark else ReaderInterfaceTheme.Light,
        systemLightSepia = false,
        sepiaInvertInDark = false,
        customBackgroundColor = baseColors.backgroundColor,
        customTextColor = baseColors.textColor,
        customInfoColor = baseColors.infoColor,
        displaySettings = null,
    )
}

private val Context.readerSettingsDataStore by preferencesDataStore(name = ReaderSettingsRepository.DataStoreName)

fun Context.readerSettingsRepository(
    profileRepository: ProfileRepository,
    displaySettings: Flow<AppDisplaySettings>,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): ReaderSettingsRepository =
    ReaderSettingsRepository(
        dataStore = readerSettingsDataStore,
        profileRepository = profileRepository,
        displaySettings = displaySettings,
        ioDispatcher = ioDispatcher,
    )

class ReaderSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val profileRepository: ProfileRepository,
    private val displaySettings: Flow<AppDisplaySettings>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val profileSettingsVersion = MutableStateFlow(0)
    private val settingsLock = Mutex()
    val profileIds: Flow<String> = profileRepository.state
        .map { it.effectiveProfile.id }
        .distinctUntilChanged()

    val statisticsResetMinutes: Flow<Int> = dataStore.data
        .map { it[KEY_STATISTICS_RESET_MINUTES] ?: 0 }
        .distinctUntilChanged()

    private val globalPreferences = dataStore.data.map { preferences ->
        if (preferences[KEY_STATISTICS_AUTOSTART_MODE] == null) {
            preferences
        } else {
            dataStore.edit { it.migrateStatisticsAutostartIfNeeded() }
        }
    }.distinctUntilChanged()

    // The first display emission captures the original colors before a profile migration can rewrite them.
    val settings: Flow<ReaderSettings> = combine(
        globalPreferences, profileRepository.state, profileSettingsVersion, displaySettings,
    ) { preferences, profiles, _, display ->
        settingsLock.withLock {
            readProfile(profiles.effectiveProfile.id)
                .withGlobalPreferences(preferences)
                .withDisplaySettingsProjection(display)
        }
    }

    suspend fun update(transform: (ReaderSettings) -> ReaderSettings) {
        val profileId = profileRepository.currentEffectiveProfileId
        settingsLock.withLock {
            val display = displaySettings.first()
            val preferences = globalPreferences.first()
            val original = readProfile(profileId).withGlobalPreferences(preferences)
            val updated = transform(original.withDisplaySettingsProjection(display))
                .withStoredDisplayFrom(original)
            val appearance = updated.withGlobalPreferences(preferences)
            if (appearance != original) {
                withContext(ioDispatcher) {
                    profileRepository.readerSettingsFile(profileId).writeReaderProfile(appearance)
                }
                profileSettingsVersion.value += 1
            }
            if (updated != appearance) {
                dataStore.edit { it.writeGlobalReaderSettings(updated) }
            }
        }
    }

    private suspend fun readProfile(profileId: String): ReaderSettings = withContext(ioDispatcher) {
        profileRepository.readerSettingsFile(profileId).readReaderProfile(writeBack = true) ?: ReaderSettings()
    }

    private fun MutablePreferences.migrateStatisticsAutostartIfNeeded() {
        val legacy = migrateLegacyStatisticsAutostart(this[KEY_STATISTICS_AUTOSTART_MODE])
        if (this[KEY_STATISTICS_AUTOSTART_ON_BOOK_OPEN] == null) {
            this[KEY_STATISTICS_AUTOSTART_ON_BOOK_OPEN] = legacy.onBookOpen
        }
        if (this[KEY_STATISTICS_AUTOSTART_ON_PAGE_TURN] == null) {
            this[KEY_STATISTICS_AUTOSTART_ON_PAGE_TURN] = legacy.onPageTurn
        }
        remove(KEY_STATISTICS_AUTOSTART_MODE)
    }

    private fun ReaderSettings.withGlobalPreferences(preferences: Preferences): ReaderSettings =
        copy(
            statisticsAutostartOnBookOpen = preferences[KEY_STATISTICS_AUTOSTART_ON_BOOK_OPEN] ?: false,
            statisticsAutostartOnPageTurn = preferences[KEY_STATISTICS_AUTOSTART_ON_PAGE_TURN] ?: false,
            statisticsResetMinutes = preferences[KEY_STATISTICS_RESET_MINUTES] ?: 0,
            statisticsSyncEnabled = preferences[KEY_STATISTICS_SYNC_ENABLED] ?: true,
            statisticsSyncMode = StatisticsSyncMode.fromRawValue(preferences[KEY_STATISTICS_SYNC_MODE]),
            volumeKeysTurnPages = preferences[KEY_VOLUME_KEYS_TURN_PAGES] ?: false,
            volumeKeysNavigatePopupTerms = preferences[KEY_VOLUME_KEYS_NAVIGATE_POPUP_TERMS] ?: false,
            volumeKeysNavigateLibrary = preferences[KEY_VOLUME_KEYS_NAVIGATE_LIBRARY] ?: false,
            volumeKeysSeekSasayaki = preferences[KEY_VOLUME_KEYS_SEEK_SASAYAKI] ?: false,
            reverseVolumeKeyDirection = preferences[KEY_REVERSE_VOLUME_KEY_DIRECTION] ?: false,
            exitReaderOnFirstBack = preferences[KEY_EXIT_READER_ON_FIRST_BACK] ?: false,
            keepScreenOnWhileReading = preferences[KEY_KEEP_SCREEN_ON_WHILE_READING] ?: false,
            lockCurrentOrientation = preferences[KEY_LOCK_CURRENT_ORIENTATION] ?: false,
            openLastReadBookOnLaunch = preferences[KEY_OPEN_LAST_READ_BOOK_ON_LAUNCH] ?: false,
        )

    private fun MutablePreferences.writeGlobalReaderSettings(settings: ReaderSettings) {
        this[KEY_STATISTICS_AUTOSTART_ON_BOOK_OPEN] = settings.statisticsAutostartOnBookOpen
        this[KEY_STATISTICS_AUTOSTART_ON_PAGE_TURN] = settings.statisticsAutostartOnPageTurn
        this[KEY_STATISTICS_RESET_MINUTES] = settings.statisticsResetMinutes
        this[KEY_STATISTICS_SYNC_ENABLED] = settings.statisticsSyncEnabled
        this[KEY_STATISTICS_SYNC_MODE] = settings.statisticsSyncMode.rawValue
        this[KEY_VOLUME_KEYS_TURN_PAGES] = settings.volumeKeysTurnPages
        this[KEY_VOLUME_KEYS_NAVIGATE_POPUP_TERMS] = settings.volumeKeysNavigatePopupTerms
        this[KEY_VOLUME_KEYS_NAVIGATE_LIBRARY] = settings.volumeKeysNavigateLibrary
        this[KEY_VOLUME_KEYS_SEEK_SASAYAKI] = settings.volumeKeysSeekSasayaki
        this[KEY_REVERSE_VOLUME_KEY_DIRECTION] = settings.reverseVolumeKeyDirection
        this[KEY_EXIT_READER_ON_FIRST_BACK] = settings.exitReaderOnFirstBack
        this[KEY_KEEP_SCREEN_ON_WHILE_READING] = settings.keepScreenOnWhileReading
        this[KEY_LOCK_CURRENT_ORIENTATION] = settings.lockCurrentOrientation
        this[KEY_OPEN_LAST_READ_BOOK_ON_LAUNCH] = settings.openLastReadBookOnLaunch
    }

    companion object {
        const val DataStoreName = "reader-settings"

        private val KEY_STATISTICS_AUTOSTART_MODE = stringPreferencesKey("statisticsAutostartMode")
        private val KEY_STATISTICS_AUTOSTART_ON_BOOK_OPEN =
            booleanPreferencesKey("statisticsAutostartOnBookOpen")
        private val KEY_STATISTICS_AUTOSTART_ON_PAGE_TURN =
            booleanPreferencesKey("statisticsAutostartOnPageTurn")
        private val KEY_STATISTICS_RESET_MINUTES = intPreferencesKey("statisticsResetMinutes")
        private val KEY_STATISTICS_SYNC_ENABLED = booleanPreferencesKey("statisticsEnableSync")
        private val KEY_STATISTICS_SYNC_MODE = stringPreferencesKey("statisticsSyncMode")
        private val KEY_VOLUME_KEYS_TURN_PAGES = booleanPreferencesKey("volumeKeysTurnPages")
        private val KEY_VOLUME_KEYS_NAVIGATE_POPUP_TERMS = booleanPreferencesKey("volumeKeysNavigatePopupTerms")
        private val KEY_VOLUME_KEYS_NAVIGATE_LIBRARY = booleanPreferencesKey("volumeKeysNavigateLibrary")
        private val KEY_VOLUME_KEYS_SEEK_SASAYAKI = booleanPreferencesKey("volumeKeysSeekSasayaki")
        private val KEY_REVERSE_VOLUME_KEY_DIRECTION = booleanPreferencesKey("reverseVolumeKeyDirection")
        private val KEY_EXIT_READER_ON_FIRST_BACK = booleanPreferencesKey("exitReaderOnFirstBack")
        private val KEY_KEEP_SCREEN_ON_WHILE_READING = booleanPreferencesKey("keepScreenOnWhileReading")
        private val KEY_LOCK_CURRENT_ORIENTATION = booleanPreferencesKey("lockCurrentOrientation")
        private val KEY_OPEN_LAST_READ_BOOK_ON_LAUNCH = booleanPreferencesKey("openLastReadBookOnLaunch")
    }
}

private val profileJson = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}

private fun File.readReaderProfile(writeBack: Boolean): ReaderSettings? {
    if (!isFile) return null
    val source: JsonObject
    val migrated: JsonObject
    val settings: ReaderSettings
    try {
        source = profileJson.parseToJsonElement(readText()).jsonObject
        migrated = migrateReaderAppearance(source)
        settings = profileJson.decodeFromJsonElement<ReaderSettings>(migrated).normalizedAppearance()
    } catch (_: IOException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (writeBack && migrated != source) writeReaderProfile(settings)
    return settings
}

private fun File.writeReaderProfile(settings: ReaderSettings) {
    parentFile?.mkdirs()
    writeText(profileJson.encodeToString(settings))
}

private fun migrateReaderAppearance(source: JsonObject): JsonObject {
    val result = migrateReaderProgressCountJson(migrateParagraphSettingsJson(source))
    if ("pageSwipeThresholdPx" !in result && "hideFurigana" !in result &&
        result["furiganaMode"] != JsonNull && result["viewMode"] != JsonNull
    ) {
        return result
    }
    val fields = result.toMutableMap()
    val threshold = (fields.remove("pageSwipeThresholdPx") as? JsonPrimitive)?.intOrNull
    if (threshold != null && "disablePageSwipes" !in fields) {
        fields["disablePageSwipes"] = JsonPrimitive(threshold <= 0)
    }
    val hidden = fields.remove("hideFurigana")?.jsonPrimitive?.booleanOrNull == true
    if (fields["furiganaMode"]?.jsonPrimitive?.contentOrNull == null) {
        fields["furiganaMode"] = JsonPrimitive(if (hidden) FuriganaMode.Hidden.name else FuriganaMode.Off.name)
    }
    if (fields["viewMode"] == JsonNull) fields.remove("viewMode")
    return JsonObject(fields)
}

private fun ReaderSettings.normalizedAppearance(): ReaderSettings =
    copy(
        maxSentencesPerPage = maxSentencesPerPage.coerceIn(0, 10),
        textSpeed = textSpeed.coerceParagraphTextSpeed(),
        topSafeAreaDp = topSafeAreaDp.coerceReaderTopSafeAreaDp(),
        bottomSafeAreaDp = bottomSafeAreaDp.coerceReaderBottomSafeAreaDp(),
        popupScale = popupScale.coerceReaderPopupScale(),
        popupSwipeThreshold = popupSwipeThreshold.coerceIn(20, 60),
        popupReducedMotionScrollPercent = popupReducedMotionScrollPercent.coerceIn(40, 100),
        popupReducedMotionSwipeThreshold = popupReducedMotionSwipeThreshold.coerceIn(0, 100),
    )

internal class ReaderDisplaySettingsMigrationSource(
    private val dataStore: DataStore<Preferences>,
    private val profileRepository: ProfileRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AppDisplaySettingsMigrationSource {
    override suspend fun loadMigrationPayload(): AppDisplayMigrationPayload = withContext(ioDispatcher) {
        val profileId = profileRepository.state.value.globalActiveProfile.id
        val active = profileRepository.readerSettingsFile(profileId)
            .readReaderProfile(writeBack = false)?.toLegacyDisplaySnapshot()
            ?: dataStore.data.first().toLegacyDisplaySnapshotOrNull()
        AppDisplayMigrationPayload(activeSettings = active)
    }

    private fun Preferences.toLegacyDisplaySnapshotOrNull(): LegacyDisplaySettingsSnapshot? {
        val hasStoredDisplay = this[DISPLAY_THEME_KEY] != null ||
            this[DISPLAY_E_INK_KEY] != null ||
            this[DISPLAY_SYSTEM_LIGHT_SEPIA_KEY] != null ||
            this[DISPLAY_SEPIA_INVERT_KEY] != null ||
            this[DISPLAY_CUSTOM_BACKGROUND_KEY] != null ||
            this[DISPLAY_CUSTOM_TEXT_KEY] != null ||
            this[DISPLAY_CUSTOM_INFO_KEY] != null
        if (!hasStoredDisplay) return null
        return LegacyDisplaySettingsSnapshot(
            theme = this[DISPLAY_THEME_KEY].toLegacyDisplayTheme(),
            eInkMode = this[DISPLAY_E_INK_KEY] ?: false,
            systemLightSepia = this[DISPLAY_SYSTEM_LIGHT_SEPIA_KEY] ?: false,
            sepiaInvertInDark = this[DISPLAY_SEPIA_INVERT_KEY] ?: false,
            customBackgroundColor = this[DISPLAY_CUSTOM_BACKGROUND_KEY] ?: 0xFFFFFFFFL,
            customTextColor = this[DISPLAY_CUSTOM_TEXT_KEY] ?: 0xFF000000L,
            customInfoColor = this[DISPLAY_CUSTOM_INFO_KEY] ?: 0xFF999999L,
        )
    }

    companion object {
        private val DISPLAY_THEME_KEY = stringPreferencesKey("theme")
        private val DISPLAY_E_INK_KEY = booleanPreferencesKey("eInkMode")
        private val DISPLAY_SYSTEM_LIGHT_SEPIA_KEY = booleanPreferencesKey("systemLightSepia")
        private val DISPLAY_SEPIA_INVERT_KEY = booleanPreferencesKey("sepiaInvertInDark")
        private val DISPLAY_CUSTOM_BACKGROUND_KEY = longPreferencesKey("customBackgroundColor")
        private val DISPLAY_CUSTOM_TEXT_KEY = longPreferencesKey("customTextColor")
        private val DISPLAY_CUSTOM_INFO_KEY = longPreferencesKey("customInfoColor")
    }
}

internal fun Context.readerDisplaySettingsMigrationSource(
    profileRepository: ProfileRepository,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): AppDisplaySettingsMigrationSource = ReaderDisplaySettingsMigrationSource(
    dataStore = readerSettingsDataStore,
    profileRepository = profileRepository,
    ioDispatcher = ioDispatcher,
)

private fun ReaderSettings.toLegacyDisplaySnapshot(): LegacyDisplaySettingsSnapshot =
    LegacyDisplaySettingsSnapshot(
        theme = theme.toLegacyDisplayTheme(),
        eInkMode = eInkMode,
        systemLightSepia = systemLightSepia,
        sepiaInvertInDark = sepiaInvertInDark,
        customBackgroundColor = customBackgroundColor,
        customTextColor = customTextColor,
        customInfoColor = customInfoColor,
    )

private fun ReaderTheme.toLegacyDisplayTheme(): LegacyDisplayTheme = when (this) {
    ReaderTheme.System -> LegacyDisplayTheme.System
    ReaderTheme.Light -> LegacyDisplayTheme.Light
    ReaderTheme.Dark -> LegacyDisplayTheme.Dark
    ReaderTheme.Sepia -> LegacyDisplayTheme.Sepia
    ReaderTheme.Custom -> LegacyDisplayTheme.Custom
}

private fun String?.toLegacyDisplayTheme(): LegacyDisplayTheme =
    LegacyDisplayTheme.entries.firstOrNull { it.name == this } ?: LegacyDisplayTheme.System

private fun ReaderSettings.withStoredDisplayFrom(
    original: ReaderSettings,
): ReaderSettings = copy(
    displaySettings = null,
    theme = original.theme,
    eInkMode = original.eInkMode,
    uiTheme = original.uiTheme,
    systemLightSepia = original.systemLightSepia,
    sepiaInvertInDark = original.sepiaInvertInDark,
    customBackgroundColor = original.customBackgroundColor,
    customTextColor = original.customTextColor,
    customInfoColor = original.customInfoColor,
)

private fun ReaderSettings.withDisplaySettingsProjection(display: AppDisplaySettings): ReaderSettings {
    if (!display.autoSwitch) {
        return projectLegacyDisplay(display).copy(displaySettings = display)
    }
    val light = display.lightPalette.preset
    val dark = display.darkPalette.preset
    val legacy = when {
        light == DisplayPalettePreset.Light && dark == DisplayPalettePreset.Dark -> copy(
            theme = ReaderTheme.System,
            systemLightSepia = false,
            sepiaInvertInDark = false,
        )
        light == DisplayPalettePreset.Sepia && dark == DisplayPalettePreset.Dark -> copy(
            theme = ReaderTheme.System,
            systemLightSepia = true,
            sepiaInvertInDark = false,
        )
        light == DisplayPalettePreset.Sepia && dark == DisplayPalettePreset.DarkSepia -> copy(
            theme = ReaderTheme.Sepia,
            systemLightSepia = false,
            sepiaInvertInDark = true,
        )
        else -> copy(
            theme = ReaderTheme.System,
            systemLightSepia = false,
            sepiaInvertInDark = false,
        )
    }
    return legacy.copy(eInkMode = display.eInkMode, displaySettings = display)
}

private fun ReaderSettings.projectLegacyDisplay(display: AppDisplaySettings): ReaderSettings {
    val resolved = resolveDisplaySettings(display.copy(eInkMode = false), systemDark = false)
    val legacyTheme = when (resolved.palette) {
        DisplayPalettePreset.Light -> ReaderTheme.Light
        DisplayPalettePreset.Sepia -> ReaderTheme.Sepia
        DisplayPalettePreset.Dark -> ReaderTheme.Dark
        DisplayPalettePreset.DarkSepia,
        DisplayPalettePreset.Custom,
        -> ReaderTheme.Custom
    }
    return copy(
        theme = legacyTheme,
        eInkMode = display.eInkMode,
        uiTheme = if (resolved.isDark) ReaderInterfaceTheme.Dark else ReaderInterfaceTheme.Light,
        systemLightSepia = false,
        sepiaInvertInDark = false,
        customBackgroundColor = resolved.backgroundColor,
        customTextColor = resolved.textColor,
        customInfoColor = resolved.infoColor,
    )
}

internal fun Double.cssNumber(): String =
    String.format(Locale.US, "%.1f", this)
