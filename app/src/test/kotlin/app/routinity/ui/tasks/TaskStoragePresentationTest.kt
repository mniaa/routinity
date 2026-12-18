package app.routinity.ui.tasks

import app.routinity.R
import app.routinity.tasks.LoadRequest
import app.routinity.tasks.LoadState
import app.routinity.tasks.SaveRequest
import app.routinity.tasks.SyncState
import app.routinity.tasks.WriteState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskStoragePresentationTest {
    private val request = LoadRequest(1, 0)
    private val saving = WriteState.Saving(SaveRequest(2, emptyList()))

    @Test
    fun `background loading and saving use fixed header slot without a panel`() {
        val ready = taskStoragePresentation(LoadState.Ready, WriteState.Idle)
        val refreshing = taskStoragePresentation(LoadState.Refreshing(request), WriteState.Idle)
        val writing = taskStoragePresentation(LoadState.Ready, saving)
        val both = taskStoragePresentation(LoadState.Refreshing(request), saving)

        for (status in listOf(ready, refreshing, writing, both)) {
            assertFalse(status.showLoadPanel)
            assertFalse(status.showWriteError)
        }
        assertTrue(ready.backgroundMessages.isEmpty())
        assertEquals(listOf(R.string.tasks_refreshing), refreshing.backgroundMessages)
        assertEquals(listOf(R.string.tasks_saving), writing.backgroundMessages)
        assertEquals(listOf(R.string.tasks_refreshing, R.string.tasks_saving), both.backgroundMessages)
    }

    @Test
    fun `background network sending remains distinct from local write and uses the same slot`() {
        val sending = taskStoragePresentation(LoadState.Ready, WriteState.Idle, SyncState.Sending)
        assertFalse(sending.showLoadPanel)
        assertFalse(sending.showWriteError)
        assertEquals(listOf(R.string.tasks_syncing), sending.backgroundMessages)
        val all = taskStoragePresentation(LoadState.Refreshing(request), saving, SyncState.Sending)
        assertEquals(listOf(R.string.tasks_refreshing, R.string.tasks_saving, R.string.tasks_syncing), all.backgroundMessages)
    }

    @Test
    fun `initial loading and failed initial read retain a visible panel`() {
        val loading = taskStoragePresentation(LoadState.InitialLoading(request), WriteState.Idle)
        val failed = taskStoragePresentation(LoadState.InitialFailed(1), WriteState.Idle)
        assertTrue(loading.showLoadPanel)
        assertTrue(failed.showLoadPanel)
        assertTrue(loading.backgroundMessages.isEmpty())
        assertTrue(failed.backgroundMessages.isEmpty())
    }

    @Test
    fun `refresh and write errors retain their panels alongside background work`() {
        val readFailure = taskStoragePresentation(LoadState.RefreshFailed(1), saving)
        val writeFailure = taskStoragePresentation(LoadState.Refreshing(request), WriteState.Failed(2))
        val bothFailed = taskStoragePresentation(LoadState.RefreshFailed(1), WriteState.Failed(2))
        assertTrue(readFailure.showLoadPanel)
        assertFalse(readFailure.showWriteError)
        assertEquals(listOf(R.string.tasks_saving), readFailure.backgroundMessages)
        assertFalse(writeFailure.showLoadPanel)
        assertTrue(writeFailure.showWriteError)
        assertEquals(listOf(R.string.tasks_refreshing), writeFailure.backgroundMessages)
        assertTrue(bothFailed.showLoadPanel)
        assertTrue(bothFailed.showWriteError)
        assertTrue(bothFailed.backgroundMessages.isEmpty())
    }
}
