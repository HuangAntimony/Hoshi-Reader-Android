package moe.antimony.hoshi.ui

import android.util.TypedValue
import android.view.WindowManager
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals

internal fun SemanticsNodeInteraction.assertDialogDimming(eInkMode: Boolean) {
    val view = (fetchSemanticsNode().root as ViewRootForTest).view
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val window = (view.parent as DialogWindowProvider).window
        val attributes = window.attributes
        val dimBehind = attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0
        // On the same device an activity and a sheet can supply different defaults, including zero.
        val expected = if (eInkMode) 0f else {
            val value = TypedValue()
            check(window.context.theme.resolveAttribute(android.R.attr.backgroundDimAmount, value, true))
            value.float
        }
        assertEquals("Dialog background dimming", expected, if (dimBehind) attributes.dimAmount else 0f, 0.001f)
    }
}
