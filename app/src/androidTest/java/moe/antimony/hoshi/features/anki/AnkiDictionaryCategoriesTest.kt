package moe.antimony.hoshi.features.anki

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import moe.antimony.hoshi.R
import moe.antimony.hoshi.dictionary.DictionaryCategory
import moe.antimony.hoshi.dictionary.DictionaryIndex
import moe.antimony.hoshi.dictionary.DictionaryInfo
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AnkiDictionaryCategoriesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun menuTargetsTheScrolledDictionaryAndCanReopenAfterSelection() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dictionaries = List(78) {
            DictionaryInfo(index = DictionaryIndex("Entry $it", revision = "1"), path = File("fixture-$it"))
        }
        val selections = mutableListOf<Pair<DictionaryInfo, DictionaryCategory>>()
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                LazyColumn(Modifier.requiredSize(300.dp, 240.dp)) {
                    ankiDictionaryCategories(dictionaries) { dictionary, category -> selections += dictionary to category }
                }
            }
        }
        compose.onNodeWithText("Entry 0").assertIsDisplayed()
        val last = compose.onNodeWithText(dictionaries.last().index.title)
        last.assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToKey(dictionaries.last().path.absolutePath)
        last.assertIsDisplayed().performTouchInput { click(percentOffset(.85f, .5f)) }
        compose.onNodeWithText(context.getString(R.string.dictionary_category_bilingual)).performClick()
        last.performClick()
        compose.onNodeWithText(context.getString(R.string.dictionary_category_exclude)).performClick()
        compose.runOnIdle {
            assertEquals(
                listOf(dictionaries.last() to DictionaryCategory.Bilingual, dictionaries.last() to DictionaryCategory.Exclude),
                selections,
            )
        }
    }
}
