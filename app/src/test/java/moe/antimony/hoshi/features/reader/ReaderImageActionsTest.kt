package moe.antimony.hoshi.features.reader

import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderImageActionsTest {
    @Test
    fun zoomHidesControlsOnceAndRestoresThePreviousChoiceWhenFitted() {
        val controls = ReaderImageControls()
        controls.setZoomed(true)
        assertFalse(controls.visible)
        controls.toggleVisibility()
        controls.setZoomed(true)
        assertTrue(controls.visible)
        controls.setZoomed(false)
        assertTrue(controls.visible)

        controls.toggleVisibility()
        controls.setZoomed(true)
        controls.toggleVisibility()
        assertTrue(controls.visible)
        controls.setZoomed(false)
        assertFalse(controls.visible)
    }

    @Test
    fun copyToastIsOnlyShownBeforeSystemClipboardFeedbackExists() {
        assertTrue(shouldShowReaderImageCopyToast(Build.VERSION_CODES.S_V2))
        assertFalse(shouldShowReaderImageCopyToast(Build.VERSION_CODES.TIRAMISU))
        assertFalse(shouldShowReaderImageCopyToast(Build.VERSION_CODES.UPSIDE_DOWN_CAKE))
    }
}
