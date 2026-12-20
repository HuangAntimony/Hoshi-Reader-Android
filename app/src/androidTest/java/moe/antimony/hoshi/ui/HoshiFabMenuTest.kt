package moe.antimony.hoshi.ui

import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HoshiFabMenuTest {
    @get:Rule val compose = createComposeRule()

    @Test fun addFabUsesPurePaperAndInkWithoutAShadow() {
        var dark by mutableStateOf(false)
        compose.setContent {
            HoshiReaderTheme(darkTheme = dark, eInkMode = true) {
                Box(Modifier.testTag("page").background(MaterialTheme.colorScheme.surface).padding(12.dp)) {
                    HoshiAddFab(R.string.profiles_create) {}
                }
            }
        }
        for (darkTheme in listOf(false, true)) {
            compose.runOnIdle { dark = darkTheme }
            val paper = if (darkTheme) Color.BLACK else Color.WHITE
            val ink = if (darkTheme) Color.WHITE else Color.BLACK
            val page = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap()
            val x = page.width / 2
            val inset = with(compose.density) { 12.dp.roundToPx() }
            assertEquals("Fill", paper, page.getPixel(x, page.height / 4))
            val outline = (inset until page.height / 4).takeWhile { page.getPixel(x, it) == ink }.size
            assertEquals("Outline", with(compose.density) { ceil(1.5.dp.toPx()).toInt() }, outline)
            assertEquals("Plus", ink, page.getPixel(x, page.height / 2))
            assertEquals("Below button", paper, page.getPixel(x, page.height - inset + 2))
        }
    }
}
