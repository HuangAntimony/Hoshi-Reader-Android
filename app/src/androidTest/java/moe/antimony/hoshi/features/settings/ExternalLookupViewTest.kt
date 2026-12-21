package moe.antimony.hoshi.features.settings

import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.dictionary.DictionaryDeepLinkRequest
import moe.antimony.hoshi.features.dictionary.ProcessTextLookupActivity
import moe.antimony.hoshi.profiles.HoshiProfile
import moe.antimony.hoshi.profiles.ProfileState
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Use local profiles, clipboard and intent capture so no device searches or edits are made. */
class ExternalLookupViewTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val japanese = HoshiProfile("ja-id", "Japanese fixture", "ja")
    private val english = HoshiProfile("en-id", "English fixture", "en")
    private val profiles = ProfileState(listOf(japanese, english), japanese.id, japanese.id, null, emptyMap())
    private val clipboard = object : Clipboard {
        var entry: ClipEntry? = null
        override suspend fun getClipEntry() = entry
        override suspend fun setClipEntry(clipEntry: ClipEntry?) { entry = clipEntry }
    }
    private var intent: Intent? = null
    private fun row(id: Int) = compose.onNodeWithText(context.getString(id)).performScrollTo()

    @Test fun previewCopyAndTestUseTheSameLinkAcrossModeAndProfileChanges() {
        compose.setContent {
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                HoshiReaderTheme {
                    ExternalLookupView(profiles, onClose = {}, openLink = { intent = it })
                }
            }
        }
        fun verify(url: String) {
            compose.onNodeWithText(url).performScrollTo().assertIsDisplayed()
            row(R.string.external_lookup_copy).performClick()
            row(R.string.external_lookup_test).performClick()
            compose.runOnIdle {
                assertEquals(url, clipboard.entry?.clipData?.getItemAt(0)?.text?.toString())
                assertEquals(url, intent?.dataString)
                assertEquals(ProcessTextLookupActivity::class.java.name, intent?.component?.className)
                assertEquals(DictionaryDeepLinkRequest.from(Intent.ACTION_VIEW, url), DictionaryDeepLinkRequest.fromIntent(intent))
            }
        }
        row(R.string.external_lookup_in_app).assertIsOff()
        verify("hoshi://search?text=%E7%8C%AB")
        row(R.string.bookshelf_profile).performClick()
        compose.onNodeWithText(english.name).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("C++ & 茶")
        val url = "hoshi://search?text=C%2B%2B%20%26%20%E8%8C%B6"
        verify("$url&profile=en-id")
        row(R.string.external_lookup_in_app).performClick().assertIsOn()
        verify("$url&mode=app&profile=en-id")
        compose.onNodeWithContentDescription(context.getString(R.string.action_clear)).performScrollTo().performClick()
        row(R.string.external_lookup_in_app).assertIsNotEnabled()
        verify("hoshi://search?profile=en-id")
        row(R.string.bookshelf_profile).performClick()
        compose.onNodeWithText(context.getString(R.string.external_lookup_follow_profile)).performClick()
        verify("hoshi://search")
        compose.onNode(hasSetTextAction()).performTextReplacement("cat")
        verify("hoshi://search?text=cat&mode=app")
        row(R.string.external_lookup_selection).assertIsDisplayed()
        row(R.string.external_lookup_translate).assertIsDisplayed()
    }
}
