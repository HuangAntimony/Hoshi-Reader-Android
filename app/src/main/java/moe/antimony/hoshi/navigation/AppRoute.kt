package moe.antimony.hoshi.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import moe.antimony.hoshi.features.diagnostics.DiagnosticsRecordKind

@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object MainRoute : AppRoute

    @Serializable
    data object BooksRoute : AppRoute

    @Serializable
    data object DictionaryRoute : AppRoute

    @Serializable
    data object StatisticsRoute : AppRoute

    @Serializable
    data object StatisticsSettingsRoute : AppRoute

    @Serializable
    data class StatisticsBookRoute(val folder: String) : AppRoute

    @Serializable
    data object SettingsRoute : AppRoute

    @Serializable
    data class SettingsDetailRoute(
        val section: SettingsDetailSection,
    ) : AppRoute

    @Serializable
    data class DiagnosticsRecordsRoute(val kind: DiagnosticsRecordKind) : AppRoute

    @Serializable
    data object SyncSettingsRoute : AppRoute

    @Serializable
    data object SyncQueueRoute : AppRoute

    @Serializable
    data class AnkiCardFormatRoute(
        val formatId: String,
    ) : AppRoute

    @Serializable
    data object AnkiAdvancedRoute : AppRoute

    @Serializable
    data object AnkiConnectRoute : AppRoute

    @Serializable
    data object AnkiQueueRoute : AppRoute

    @Serializable
    data object TtsSettingsRoute : AppRoute

    // Retained to decode saved settings back stacks from before TTS used tabs.
    @Serializable
    data object TtsVoiceSettingsRoute : AppRoute

    @Serializable
    data object TtsReplacementsSettingsRoute : AppRoute

    @Serializable
    data object TtsReadingSettingsRoute : AppRoute

    @Serializable
    data class ReaderRoute(
        val bookId: String,
        val skipSyncOnOpen: Boolean = false,
    ) : AppRoute
}

@Serializable
enum class SettingsDetailSection {
    Dictionaries,
    Anki,
    Profiles,
    Display,
    Appearance,
    Behavior,
    Advanced,
    Diagnostics,
    About,
    Dependencies,
    Acknowledgements,
    Audio,
    Sasayaki,
    Backup,
    BookCoverWallpaper,
    ExternalLookup,
}
