package moe.antimony.hoshi.features.dictionary

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.MainActivity
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.navigation.RetainedTabContent
import moe.antimony.hoshi.profiles.HoshiProfile
import moe.antimony.hoshi.profiles.ProfileState
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DictionaryProfileLinkTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun firstLinkAfterCreatingAProfileUsesItWhenTheRetainedTabReturns() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = HoshiProfile("original", "Original", "ja")
        val added = HoshiProfile("added", "New English", "en")
        val profiles = mutableStateOf(ProfileState(listOf(original), original.id, original.id, null, emptyMap()))
        val active = mutableStateOf(true)
        val pending = mutableStateOf<PendingDictionaryLookupRequest?>(null)
        var consumed = 0
        // Start on Dictionary and use blank requests to leave installed books and history untouched.
        val intent = Intent(context, MainActivity::class.java).setAction(OpenDictionaryLookupAction)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    CompositionLocalProvider(LocalHoshiUiDependencies provides activity.uiDependencies) {
                        HoshiReaderTheme {
                            val session = rememberDictionarySearchSession()
                            RetainedTabContent(active.value) {
                                DictionarySearchView(
                                    session = session,
                                    isActive = active.value,
                                    readerSettings = ReaderSettings(),
                                    profileState = profiles.value,
                                    pendingLookupRequest = pending.value,
                                    onPendingLookupConsumed = {
                                        consumed++
                                        pending.value = null
                                    },
                                )
                            }
                        }
                    }
                }
            }
            compose.runOnIdle { active.value = false }
            compose.runOnIdle { profiles.value = profiles.value.copy(profiles = listOf(original, added)) }
            compose.runOnIdle { pending.value = PendingDictionaryLookupRequest("", 1, added.id) }
            compose.runOnIdle {
                assertEquals(0, consumed)
                active.value = true
            }
            compose.onNodeWithText(context.getString(R.string.external_lookup_active_profile, added.name)).assertIsDisplayed()
            compose.runOnIdle { assertEquals(1, consumed) }
        }
    }
}
