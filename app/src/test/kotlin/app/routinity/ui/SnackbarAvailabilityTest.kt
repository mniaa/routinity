package app.routinity.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import app.routinity.data.LocalFirstTodoRepository
import app.routinity.data.MemorySource
import app.routinity.data.StubRemoteTodoSource
import app.routinity.data.SyncFailure
import app.routinity.data.SyncFailureEvent
import app.routinity.data.SyncFailureEvents
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SnackbarAvailabilityTest {
    @Test
    fun `failure during modal registration waits for closed dialog and focused window`() = runTest {
        val availability = SnackbarAvailability()
        val focused = mutableStateOf(true)
        val repository = LocalFirstTodoRepository(MemorySource(), StubRemoteTodoSource(0) { true }, backgroundScope)
        val host = SnackbarHostState()
        val presented = mutableListOf<SyncFailureEvent>()
        val subscriber = backgroundScope.launch {
            availability.collectFailures({ focused.value }, repository.syncFailures) { event ->
                presented.add(event)
                host.showSnackbar(event.id.toString())
            }
        }
        runCurrent()
        // The ColorPicker registers before its Dialog steals window focus and remains
        // registered until it leaves composition after the exit animation.
        availability.openModal()
        Snapshot.sendApplyNotifications()
        runCurrent()
        val error = runCatching { repository.refreshFromBackend() }.exceptionOrNull()
        assertTrue(error is IOException)
        runCurrent()
        assertFalse(availability.canShow(true))
        assertNull(host.currentSnackbarData)
        assertTrue(presented.isEmpty())

        focused.value = false
        availability.closeModal()
        Snapshot.sendApplyNotifications()
        runCurrent()
        assertFalse(availability.canShow(false))
        assertNull(host.currentSnackbarData)
        assertTrue(presented.isEmpty())

        focused.value = true
        Snapshot.sendApplyNotifications()
        runCurrent()
        val event = presented.single()
        assertEquals(SyncFailure.Refresh, event.failure)
        assertEquals(event.id.toString(), host.currentSnackbarData?.visuals?.message)
        repository.acknowledgeSyncFailure(event.id)
        subscriber.cancelAndJoin()
        assertNull(host.currentSnackbarData)
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })

        // A recreated Activity uses a fresh availability and SnackbarHost, but the same queue.
        val recreated = SnackbarAvailability()
        val newSubscriber = backgroundScope.launch {
            recreated.collectFailures({ true }, repository.syncFailures) { presented.add(it) }
        }
        runCurrent()
        assertEquals(listOf(event), presented)
        newSubscriber.cancelAndJoin()
    }

    @Test
    fun `modal interruption before confirmation replays once after all dialogs close`() = runTest {
        val availability = SnackbarAvailability()
        val queue = SyncFailureEvents()
        val host = SnackbarHostState()
        val presented = mutableListOf<SyncFailureEvent>()
        val subscriber = backgroundScope.launch {
            availability.collectFailures({ true }, queue.events) { event ->
                presented.add(event)
                host.showSnackbar(event.id.toString())
            }
        }
        runCurrent()
        queue.report(SyncFailure.Refresh)
        runCurrent()
        val first = presented.single()
        assertNotNull(host.currentSnackbarData)

        availability.openModal()
        availability.openModal()
        Snapshot.sendApplyNotifications()
        runCurrent()
        assertNull(host.currentSnackbarData)
        assertEquals(first, queue.events.first())
        queue.report(SyncFailure.Save)

        availability.closeModal()
        Snapshot.sendApplyNotifications()
        runCurrent()
        assertTrue(availability.canShow(true).not())
        assertNull(host.currentSnackbarData)
        assertEquals(listOf(first), presented)

        availability.closeModal()
        Snapshot.sendApplyNotifications()
        runCurrent()
        assertEquals(listOf(first, first), presented)
        queue.acknowledge(first.id)
        // Once placed and acknowledged, a later modal must not replay the same event.
        availability.openModal()
        Snapshot.sendApplyNotifications()
        runCurrent()
        assertNull(host.currentSnackbarData)
        availability.closeModal()
        Snapshot.sendApplyNotifications()
        runCurrent()
        val second = presented.last()
        assertEquals(SyncFailure.Save, second.failure)
        assertTrue(second.id > first.id)
        assertEquals(listOf(first, first, second), presented)
        queue.acknowledge(second.id)
        subscriber.cancelAndJoin()
        assertNull(withTimeoutOrNull(1) { queue.events.first() })
    }
}
