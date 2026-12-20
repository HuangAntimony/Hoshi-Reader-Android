package moe.antimony.hoshi.features.profiles

import android.content.Context
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.R
import moe.antimony.hoshi.profiles.ProfileRepository
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Renders the real profile editor against a scratch repository, without altering saved profiles. */
class ProfileLanguagesViewTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun createsChineseAndKoreanProfilesFromLanguageDropdown() = checkProfileCreation(eInkMode = false)

    @Test fun createsProfilesFromFloatingButtonInEInkMode() = checkProfileCreation(eInkMode = true)

    private fun checkProfileCreation(eInkMode: Boolean) {
        val repository = ProfileRepository(temporaryFolder.newFolder("profiles"))
        val viewModel = ProfilesViewModel(repository)
        lateinit var context: Context
        try {
            compose.setContent {
                context = LocalContext.current
                HoshiReaderTheme(darkTheme = false, dynamicColor = false, eInkMode = eInkMode) {
                    ProfilesView(onClose = {}, modifier = Modifier.height(480.dp), viewModel = viewModel)
                }
            }
            compose.waitForIdle()
            val create = compose.onNodeWithContentDescription(context.getString(R.string.profiles_create))
            val cancel = compose.onNodeWithText(context.getString(R.string.action_cancel))
            val before = repository.state.value.profiles
            create.assertIsDisplayed().assertWidthIsEqualTo(80.dp).performTouchInput { click() }
            cancel.performClick()
            compose.onNodeWithText(context.getString(R.string.profiles_new_profile_name)).assertDoesNotExist()
            compose.runOnIdle { assertEquals(before, repository.state.value.profiles) }
            listOf("zh" to R.string.profile_language_chinese, "ko" to R.string.profile_language_korean).forEach { (id, label) ->
                create.performClick()
                compose.onNodeWithText(context.getString(R.string.profiles_new_profile_name)).performTextInput("Fixture $id")
                compose.onNodeWithText(context.getString(R.string.profiles_language)).performClick()
                compose.onNodeWithText(context.getString(label)).performClick()
                compose.onNodeWithText(context.getString(R.string.action_save)).performClick()
                compose.waitUntil(5_000) { repository.state.value.profiles.any { it.dictionaryLanguageId == id } }
                val profile = repository.state.value.profiles.single { it.dictionaryLanguageId == id }
                assertEquals("Fixture $id", profile.name)
                assertEquals(profile.id, repository.state.value.primaryProfileIdsByLanguage[id])
            }
            val initialBounds = create.getUnclippedBoundsInRoot()
            val list = compose.onNode(hasScrollToIndexAction())
            list.performTouchInput { swipeUp() }
            create.assertDoesNotExist()
            list.performScrollToKey("ko")
            create.assertDoesNotExist()
            fun tapLastAction(action: Int) {
                val lastAction = compose.onAllNodesWithContentDescription(context.getString(action)).onLast()
                assertTrue(lastAction.assertIsDisplayed().getUnclippedBoundsInRoot().bottom <= initialBounds.top)
                lastAction.performTouchInput { click() }
            }
            tapLastAction(R.string.action_rename)
            compose.onNode(hasSetTextAction() and hasText("Fixture ko")).assertIsDisplayed()
            cancel.performClick()
            tapLastAction(R.string.action_delete)
            compose.onNodeWithText(context.getString(R.string.profiles_delete_title_format, "Fixture ko")).assertIsDisplayed()
            cancel.performClick()
            list.performTouchInput { swipeDown() }
            assertEquals(initialBounds, create.assertIsDisplayed().getUnclippedBoundsInRoot())
        } finally {
            runBlocking { viewModel.viewModelScope.coroutineContext[Job]?.cancelAndJoin() }
        }
    }
}
