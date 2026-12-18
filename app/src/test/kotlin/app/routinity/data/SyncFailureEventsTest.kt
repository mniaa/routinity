package app.routinity.data

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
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
class SyncFailureEventsTest {
    @Test
    fun `cancellation before collector resumes retains the event for the next subscriber`() = runTest {
        val queue = SyncFailureEvents()
        val delivered = mutableListOf<SyncFailureEvent>()
        val subscriber = launch { queue.events.collect { delivered.add(it) } }
        runCurrent()
        queue.report(SyncFailure.Refresh)
        subscriber.cancelAndJoin()
        assertTrue(delivered.isEmpty())

        val event = queue.events.first()
        assertEquals(SyncFailure.Refresh, event.failure)
        queue.acknowledge(event.id)
        assertNull(withTimeoutOrNull(1) { queue.events.first() })
    }

    @Test
    fun `one subscriber owns delivery and cancellation before acknowledgement releases the head`() = runTest {
        val queue = SyncFailureEvents()
        queue.report(SyncFailure.Save)
        val received = CompletableDeferred<SyncFailureEvent>()
        val old = launch {
            queue.events.collect {
                received.complete(it)
                CompletableDeferred<Unit>().await()
            }
        }
        runCurrent()
        val event = received.await()
        val nextReceived = CompletableDeferred<SyncFailureEvent>()
        val next = launch { nextReceived.complete(queue.events.first()) }
        runCurrent()
        assertFalse(nextReceived.isCompleted)
        old.cancelAndJoin()
        assertEquals(event, nextReceived.await())
        next.join()
        queue.acknowledge(event.id)
        assertNull(withTimeoutOrNull(1) { queue.events.first() })
    }

    @Test
    fun `absent UI retains ordered failures and acknowledgement cannot remove a different event`() = runTest {
        val queue = SyncFailureEvents()
        queue.report(SyncFailure.Refresh)
        queue.report(SyncFailure.Refresh)
        queue.report(SyncFailure.Delete)
        val first = queue.events.first()
        assertEquals(SyncFailure.Refresh, first.failure)
        queue.acknowledge(first.id + 1)
        assertEquals(first, queue.events.first())
        queue.acknowledge(first.id)
        val second = queue.events.first()
        assertEquals(SyncFailure.Refresh, second.failure)
        assertTrue(second.id > first.id)
        queue.acknowledge(first.id)
        assertEquals(second, queue.events.first())
        queue.acknowledge(second.id)
        val third = queue.events.first()
        assertEquals(SyncFailure.Delete, third.failure)
        queue.acknowledge(third.id)
        assertNull(withTimeoutOrNull(1) { queue.events.first() })
    }

    @Test
    fun `slow UI collector receives every queued error after the current presentation finishes`() = runTest {
        val queue = SyncFailureEvents()
        val presentation = CompletableDeferred<Unit>()
        val delivered = mutableListOf<SyncFailure>()
        val subscriber = launch {
            queue.events.collect { event ->
                delivered.add(event.failure)
                queue.acknowledge(event.id)
                if (delivered.size == 1) presentation.await()
            }
        }
        queue.report(SyncFailure.Refresh)
        runCurrent()
        queue.report(SyncFailure.Save)
        queue.report(SyncFailure.Delete)
        runCurrent()
        assertEquals(listOf(SyncFailure.Refresh), delivered)
        presentation.complete(Unit)
        runCurrent()
        assertEquals(listOf(SyncFailure.Refresh, SyncFailure.Save, SyncFailure.Delete), delivered)
        subscriber.cancelAndJoin()
        assertNull(withTimeoutOrNull(1) { queue.events.first() })
    }

    @Test
    fun `network error is kept after receiving it without acknowledging and is not replayed after acknowledgement`() = runTest {
        val repository = LocalFirstTodoRepository(
            MemorySource(),
            StubRemoteTodoSource(0) { true },
            backgroundScope,
        )
        val error = runCatching { repository.refreshFromBackend() }.exceptionOrNull()
        assertTrue(error is IOException)
        val event = repository.syncFailures.first()
        assertEquals(SyncFailure.Refresh, event.failure)
        assertEquals(event, repository.syncFailures.first())
        repository.acknowledgeSyncFailure(event.id)
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }
}
