package moe.antimony.hoshi.features.anki

import android.graphics.Bitmap
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.StaticSettingsDetailScaffold
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AnkiConnectSettingsTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val state = mutableStateOf(
        AnkiUiState(
            profileId = "test",
            settings = AnkiSettings(
                backendKind = AnkiBackendKind.AnkiConnect,
                ankiConnectUrl = "https://anki.example.com:8765",
                ankiConnectApiKey = "fixture-key",
            ),
        ),
    )

    private fun row(id: Int) = compose.onNodeWithText(context.getString(id))

    @Test fun editRowsKeepHelpInTheDialogAndConnectionReadOnly() {
        val addresses = mutableListOf<String>()
        val keys = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                StaticSettingsDetailScaffold(context.getString(R.string.anki_connect_title), onClose = {}) { padding ->
                    AnkiConnectSettings(
                        uiState = state.value,
                        onBackendChange = {},
                        onAddressChange = { addresses += it },
                        onApiKeyChange = { keys += it },
                        onForceSyncChange = {},
                        modifier = Modifier.padding(padding),
                    )
                }
            }
        }
        row(R.string.action_edit).assertDoesNotExist()
        row(R.string.action_connect).assertDoesNotExist()
        row(R.string.anki_connect_address_help).assertDoesNotExist()
        row(R.string.anki_connect_api_key_configured).assertIsDisplayed()
        compose.onNodeWithText("fixture-key").assertDoesNotExist()
        row(R.string.anki_connect_connection).assertHasNoClickAction()
        row(R.string.anki_connect_not_connected).assertIsDisplayed()
        captureFixture("settings")

        row(R.string.anki_connect_address).performTouchInput { click(percentOffset(.93f, .5f)) }
        row(R.string.anki_connect_address_help).assertIsDisplayed()
        captureFixture("address")
        compose.onNode(hasSetTextAction()).performTextReplacement("  https://new.example.com  ")
        row(R.string.action_save).performClick()
        row(R.string.anki_connect_address_help).assertDoesNotExist()
        row(R.string.anki_connect_api_key).performTouchInput { click(percentOffset(.2f, .5f)) }
        row(R.string.anki_connect_address_help).assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("new-key")
        row(R.string.action_save).performClick()
        compose.runOnIdle {
            assertEquals(listOf("https://new.example.com"), addresses)
            assertEquals(listOf("new-key"), keys)
        }
        row(R.string.anki_connect_api_key).performClick()
        compose.runOnIdle { state.value = state.value.copy(profileId = "other") }
        row(R.string.action_save).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, keys.size) }
    }

    private fun showSource(actions: MutableList<String>) {
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                StaticSettingsDetailScaffold(context.getString(R.string.settings_anki), onClose = {}) { padding ->
                    AnkiSourceSettings(
                        uiState = state.value,
                        permissionPending = false,
                        onClientChange = { client ->
                            state.value = state.value.copy(settings = state.value.settings.copy(ankiDroidClient = client))
                        },
                        onOpenSettings = { actions += "settings" },
                        onConnect = { actions += "connect" },
                        onFetch = { actions += "fetch" },
                        onOpenPermissionSettings = { actions += "permission" },
                        modifier = Modifier.padding(padding).padding(16.dp),
                    )
                }
            }
        }
    }

    @Test fun bothSourcesUseTheSameFullWidthFetchRowAndKeepPermissionRecoveryLocal() {
        state.value = AnkiUiState(settings = AnkiSettings(backendKind = AnkiBackendKind.AnkiDroid))
        val actions = mutableListOf<String>()
        showSource(actions)
        val fetch = row(R.string.anki_fetch_decks)
        val local = fetch.fetchSemanticsNode().boundsInRoot
        captureFixture("local")
        row(R.string.anki_client).performTouchInput { click(percentOffset(.15f, .5f)) }
        compose.onNodeWithText("kuma3 Anki").performClick()
        compose.runOnIdle { assertEquals(AnkiDroidClient.Kuma3, state.value.settings.ankiDroidClient) }
        fetch.performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle { state.value = state.value.copy(isFetching = true) }
        row(R.string.anki_fetching).assertIsNotEnabled()
        compose.runOnIdle {
            state.value = state.value.copy(
                isFetching = false,
                errorMessage = UiText.Literal("Permission required"),
                errorAction = AnkiErrorAction.OpenPermissionSettings,
            )
        }
        compose.onNodeWithText("Permission required").assertIsDisplayed()
        row(R.string.anki_open_app_settings).performClick()
        row(R.string.anki_connect_title).performClick()
        compose.runOnIdle {
            state.value = AnkiUiState(
                settings = AnkiSettings(backendKind = AnkiBackendKind.AnkiConnect),
                isAnkiConnectReachable = true,
            )
        }
        row(R.string.anki_open_app_settings).assertDoesNotExist()
        assertEquals(local, fetch.fetchSemanticsNode().boundsInRoot)
        captureFixture("remote")
        fetch.performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle { assertEquals(listOf("fetch", "permission", "settings", "fetch"), actions) }
    }

    @Test fun onlyTheParentOffersConnectUntilFetchIsAvailable() {
        val actions = mutableListOf<String>()
        showSource(actions)
        row(R.string.anki_connect_title).performClick()
        row(R.string.action_connect).performTouchInput { click(percentOffset(.94f, .5f)) }
        compose.runOnIdle { state.value = state.value.copy(isConnectingAnkiConnect = true) }
        row(R.string.action_connect).assertIsNotEnabled()
        row(R.string.anki_connect_connecting).assertIsDisplayed()
        compose.runOnIdle {
            state.value = state.value.copy(isConnectingAnkiConnect = false, ankiConnectMessage = UiText.Literal("Offline"))
        }
        compose.onNodeWithText("Offline").assertIsDisplayed()
        row(R.string.action_connect).performClick()
        compose.runOnIdle { state.value = state.value.copy(isAnkiConnectReachable = true, ankiConnectMessage = null) }
        row(R.string.action_connect).assertDoesNotExist()
        row(R.string.anki_connect_connected).assertIsDisplayed()
        row(R.string.anki_fetch_decks).performClick()
        compose.runOnIdle { assertEquals(listOf("settings", "connect", "connect", "fetch"), actions) }
    }

    private fun captureFixture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("captureAnkiSettings") != "true") return
        compose.waitForIdle()
        // Window transitions can outlast the Compose frame that opens the dialog.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(500, 5_000)
        val bitmap = requireNotNull(automation.takeScreenshot())
        try {
            File(context.cacheDir, "anki-connect-$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bitmap.recycle()
        }
    }
}
