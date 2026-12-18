package app.routinity.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class SyncFailure { Refresh, Save, Delete }

internal data class SyncFailureEvent(val id: Long, val failure: SyncFailure)

internal class SyncFailureEvents {
    private data class Queue(val nextId: Long = 1, val pending: List<SyncFailureEvent> = emptyList())

    private val queue = MutableStateFlow(Queue())
    private val consumer = Mutex()

    // Only one UI collector can present notifications. Cancellation releases the
    // subscription without removing an event that has not been acknowledged.
    val events: Flow<SyncFailureEvent> = flow {
        consumer.withLock {
            emitAll(queue.map { it.pending.firstOrNull() }.filterNotNull().distinctUntilChanged())
        }
    }

    fun report(failure: SyncFailure) {
        queue.update { current ->
            Queue(current.nextId + 1, current.pending + SyncFailureEvent(current.nextId, failure))
        }
    }

    fun acknowledge(id: Long) {
        queue.update { current ->
            if (current.pending.firstOrNull()?.id == id) current.copy(pending = current.pending.drop(1))
            else current
        }
    }
}
