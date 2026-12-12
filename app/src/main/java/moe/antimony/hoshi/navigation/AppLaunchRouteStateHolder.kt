package moe.antimony.hoshi.navigation

import androidx.compose.runtime.saveable.Saver
import androidx.navigation3.runtime.NavKey
import moe.antimony.hoshi.features.dictionary.DictionarySettings
import moe.antimony.hoshi.features.reader.ReaderSettings

internal class AppLaunchRouteStateHolder(pending: Boolean = true) {
    var pending = pending
        private set

    fun dismiss() {
        pending = false
    }

    suspend fun defaultRouteAfterSettingsLoad(
        readerSettings: ReaderSettings,
        dictionarySettings: DictionarySettings,
        hasPendingImport: Boolean,
        hasPendingDictionaryLookup: Boolean = false,
        isBooksTabSelected: Boolean,
        backStack: List<NavKey>,
        recentBookIdProvider: suspend () -> String?,
    ): AppRoute? {
        if (!pending) return null
        if (hasPendingImport || hasPendingDictionaryLookup || !isBooksTabSelected || !backStack.isBooksRoot()) {
            dismiss()
            return null
        }
        val recentId = if (readerSettings.openLastReadBookOnLaunch) recentBookIdProvider() else null
        // Discovery can suspend while the user switches tabs or an external intent takes over.
        if (!pending) return null
        dismiss()
        if (!backStack.isBooksRoot()) return null
        return when {
            !recentId.isNullOrBlank() -> AppRoute.ReaderRoute(recentId)
            dictionarySettings.dictionaryTabDefault -> AppRoute.DictionaryRoute
            else -> null
        }
    }

    private fun List<NavKey>.isBooksRoot() = singleOrNull() == AppRoute.BooksRoute

    companion object {
        val saver = Saver<AppLaunchRouteStateHolder, Boolean>(
            save = { it.pending },
            restore = { AppLaunchRouteStateHolder(it) },
        )
    }
}
