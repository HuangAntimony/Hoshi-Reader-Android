package moe.antimony.hoshi.features.settings

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.lifecycle.ViewModelStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import moe.antimony.hoshi.features.reader.HttpReaderFontRemoteDataSource
import moe.antimony.hoshi.features.reader.ReaderAppearanceViewModel
import moe.antimony.hoshi.features.reader.ReaderFontDownloaderFactory
import moe.antimony.hoshi.features.reader.ReaderFontManager

internal fun ComposeContentTestRule.withAppearanceFixture(
    fontRoot: File,
    test: (ReaderFontManager, ReaderAppearanceViewModel) -> Unit,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val models = ViewModelStore()
    try {
        val fonts = ReaderFontManager(fontRoot, scope, Dispatchers.IO)
        val model = ReaderAppearanceViewModel(
            fonts,
            ReaderFontDownloaderFactory(HttpReaderFontRemoteDataSource(), Dispatchers.IO),
            Dispatchers.IO,
        )
        models.put("appearance", model)
        test(fonts, model)
    } finally {
        runOnUiThread { models.clear() }
        scope.cancel()
    }
}
