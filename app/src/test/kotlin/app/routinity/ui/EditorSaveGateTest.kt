package app.routinity.ui

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorSaveGateTest {
    @Test
    fun `second tap cannot save during the platform double tap window even if navigation already resumed`() {
        assertFalse(canSaveEditor(true, Lifecycle.State.RESUMED, now = 1_299, acceptsSaveAfter = 1_300))
        assertTrue(canSaveEditor(true, Lifecycle.State.RESUMED, now = 1_300, acceptsSaveAfter = 1_300))
    }

    @Test
    fun `save still requires the current resumed entry after the tap window`() {
        assertFalse(canSaveEditor(true, Lifecycle.State.STARTED, now = 2_000, acceptsSaveAfter = 1_300))
        assertFalse(canSaveEditor(false, Lifecycle.State.RESUMED, now = 2_000, acceptsSaveAfter = 1_300))
    }
}
