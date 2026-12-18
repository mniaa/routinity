package app.routinity.data

import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import app.routinity.tasks.LoadState
import app.routinity.tasks.StorageService
import app.routinity.tasks.TaskAction
import app.routinity.tasks.TaskListState
import app.routinity.tasks.TaskStore
import app.routinity.tasks.WriteState
import app.routinity.tasks.createdAt
import app.routinity.tasks.reduce
import app.routinity.tasks.task
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TodoRepositoryTest {
    @Test
    fun `initial observer waits for stored data and new observers receive current snapshot`() = runTest {
        val first = task(1)
        val local = MemorySource(listOf(first))
        val gate = CompletableDeferred<Unit>()
        local.loadGate = gate
        val repository = LocalFirstTodoRepository(local, RecordingRemote(), backgroundScope)
        val initial = async { repository.observeTodos().first() }
        runCurrent()
        assertFalse(initial.isCompleted)
        gate.complete(Unit)
        assertEquals(listOf(first), initial.await())
        val second = task(2)
        repository.save(second)
        assertEquals(listOf(first, second), repository.observeTodos().first())
        assertEquals(second, repository.getTodo(second.uid))
        assertNull(repository.getTodo(task(3).uid))
        assertEquals(1, local.loads)
    }

    @Test
    fun `flow automatically emits CRUD snapshots and remote receives ordered arguments`() = runTest {
        val remote = RecordingRemote()
        val repository = LocalFirstTodoRepository(MemorySource(), remote, backgroundScope)
        val history = mutableListOf<List<TodoItem>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeTodos().collect { history.add(it) }
        }
        val first = task(1)
        val edited = first.copy(text = "Edited", isDone = true)
        repository.save(first)
        repository.save(edited)
        repository.delete(first.uid)
        assertEquals(listOf(emptyList(), listOf(first), listOf(edited), emptyList()), history)
        assertEquals(emptyList<TodoItem>(), repository.observeTodos().first())
        runCurrent()
        advanceTimeBy(3001)
        runCurrent()
        assertEquals(listOf(first, edited, first.uid), remote.mutations)
        assertTrue(runCatching { (history[1] as MutableList<TodoItem>).clear() }.isFailure)
    }

    @Test
    fun `network failure during first write preserves subsequent edit and deletion`() = runTest {
        val remote = RecordingRemote(failFirstWrite = true)
        val local = MemorySource()
        val repository = LocalFirstTodoRepository(local, remote, backgroundScope)
        val first = task(1)
        repository.save(first)
        runCurrent()
        assertEquals(listOf(first), remote.mutations)
        val edited = first.copy(text = "Later")
        val second = task(2)
        repository.save(edited)
        repository.save(second)
        repository.delete(first.uid)
        assertEquals(listOf(second), local.items)
        assertEquals(listOf(second), repository.observeTodos().first())
        advanceTimeBy(1001)
        assertEquals(SyncFailure.Save, repository.consumeFailure())
        assertEquals(listOf(second), local.items)
        advanceTimeBy(3001)
        runCurrent()
        assertEquals(listOf(first, edited, second, first.uid), remote.mutations)
        assertEquals(listOf(second), repository.observeTodos().first())
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `concurrent CRUD preserves every unrelated task and ordered final deletion`() = runTest {
        val repository = LocalFirstTodoRepository(MemorySource(), RecordingRemote(), backgroundScope)
        val jobs = (1L..100).map { id -> launch { repository.save(task(id)) } }
        jobs.forEach { it.join() }
        assertEquals(100, repository.observeTodos().first().size)
        val changes = (1L..50).map { id -> launch { repository.delete(task(id).uid) } }
        changes.forEach { it.join() }
        assertEquals((51L..100).map { task(it) }.toSet(), repository.observeTodos().first().toSet())
    }

    @Test
    fun `second local mutation waits for first commit and reads the new snapshot`() = runTest {
        val local = MemorySource()
        val gate = CompletableDeferred<Unit>()
        local.saveGate = gate
        val repository = LocalFirstTodoRepository(local, RecordingRemote(), backgroundScope)
        val first = launch { repository.save(task(1)) }
        runCurrent()
        val second = launch { repository.save(task(2)) }
        runCurrent()
        assertEquals(1, local.saves)
        assertFalse(second.isCompleted)
        gate.complete(Unit)
        first.join()
        second.join()
        assertEquals(listOf(task(1), task(2)), local.items)
        assertEquals(2, local.saves)
    }

    @Test
    fun `cancelling repository owner interrupts remote write without an error event`() = runTest {
        val owner = Job()
        val remote = RecordingRemote(failFirstWrite = true)
        val local = MemorySource()
        val repository = LocalFirstTodoRepository(
            local, remote, CoroutineScope(owner + StandardTestDispatcher(testScheduler)),
        )
        repository.save(task(1))
        runCurrent()
        assertEquals(listOf(task(1)), remote.mutations)
        owner.cancelAndJoin()
        advanceTimeBy(2000)
        assertEquals(listOf(task(1)), local.items)
        assertEquals(0, repository.pendingRemoteWrites.first())
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `cancelling owner clears waiting remote commands and active sending state without changing saved data`() = runTest {
        val owner = Job()
        val remote = RecordingRemote()
        val local = MemorySource()
        val repository = LocalFirstTodoRepository(local, remote,
            CoroutineScope(owner + StandardTestDispatcher(testScheduler)))
        val first = task(1)
        val second = task(2)
        repository.save(first)
        repository.save(second)
        repository.delete(first.uid)
        runCurrent()
        assertEquals(listOf(first), remote.mutations)
        assertEquals(3, repository.pendingRemoteWrites.first())
        owner.cancelAndJoin()
        assertEquals(0, repository.pendingRemoteWrites.first())
        assertEquals(listOf(second), local.items)
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `cancelling one remote command continues FIFO with queued and later commands`() = runTest {
        val owner = Job()
        val local = MemorySource()
        val first = task(1)
        val second = task(2)
        val third = task(3)
        val calls = mutableListOf<Any>()
        val firstWrite = CompletableDeferred<Job>()
        val cancelCommand = CompletableDeferred<Unit>()
        val remote = object : RemoteTodoSource {
            override suspend fun load() = NoServerData
            override suspend fun save(item: TodoItem) {
                calls.add(item)
                if (item == first) {
                    firstWrite.complete(currentCoroutineContext().job)
                    cancelCommand.await()
                    throw CancellationException("cancelled call")
                }
            }
            override suspend fun delete(uid: TodoId) { calls.add(uid) }
        }
        val repository = LocalFirstTodoRepository(local, remote,
            CoroutineScope(owner + StandardTestDispatcher(testScheduler)))
        try {
            repository.save(first)
            repository.save(second)
            repository.delete(first.uid)
            runCurrent()
            assertEquals(listOf(first), calls)
            assertEquals(3, repository.pendingRemoteWrites.first())
            cancelCommand.complete(Unit)
            firstWrite.await().join()
            runCurrent()
            assertTrue(firstWrite.await().isCancelled)
            assertTrue(owner.isActive)
            assertEquals(listOf(first, second, first.uid), calls)
            repository.save(third)
            runCurrent()
            assertEquals(listOf(first, second, first.uid, third), calls)
            assertEquals(listOf(second, third), local.items)
            assertEquals(local.items, repository.observeTodos().first())
            assertEquals(0, repository.pendingRemoteWrites.first())
            assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
        } finally {
            owner.cancelAndJoin()
        }
    }

    @Test
    fun `owner cancellation stops the child command and all waiting FIFO commands`() = runTest {
        val owner = Job()
        val local = MemorySource()
        val calls = mutableListOf<TodoItem>()
        val activeWrite = CompletableDeferred<Job>()
        val remote = object : RemoteTodoSource {
            override suspend fun load() = NoServerData
            override suspend fun save(item: TodoItem) {
                calls.add(item)
                activeWrite.complete(currentCoroutineContext().job)
                awaitCancellation()
            }
            override suspend fun delete(uid: TodoId) = Unit
        }
        val repository = LocalFirstTodoRepository(local, remote,
            CoroutineScope(owner + StandardTestDispatcher(testScheduler)))
        try {
            repository.save(task(1))
            repository.save(task(2))
            runCurrent()
            assertEquals(2, repository.pendingRemoteWrites.first())
            owner.cancelAndJoin()
            assertTrue(activeWrite.await().isCancelled)
            assertTrue(owner.children.none())
            assertEquals(listOf(task(1)), calls)
            assertEquals(listOf(task(1), task(2)), local.items)
            assertEquals(local.items, repository.observeTodos().first())
            assertEquals(0, repository.pendingRemoteWrites.first())
            assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
        } finally {
            owner.cancelAndJoin()
        }
    }

    @Test
    fun `local write failure does not publish or start network synchronization`() = runTest {
        val remote = RecordingRemote()
        val local = MemorySource(listOf(task(1)))
        val repository = LocalFirstTodoRepository(local, remote, backgroundScope)
        local.failSave = true
        val error = runCatching { repository.save(task(2)) }.exceptionOrNull()
        assertTrue(error is IOException)
        runCurrent()
        assertTrue(remote.mutations.isEmpty())
        assertEquals(listOf(task(1)), repository.observeTodos().first())
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `refresh failure is buffered once and cancelled refresh emits no event`() = runTest {
        val first = task(1)
        val repository = LocalFirstTodoRepository(
            MemorySource(listOf(first)),
            StubRemoteTodoSource(1000) { it % 2 == 0 },
            backgroundScope,
        )
        repository.refreshFromBackend()
        assertEquals(listOf(first), repository.observeTodos().first())
        val error = runCatching { repository.refreshFromBackend() }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(listOf(first), repository.observeTodos().first())
        // The failure occurred with no active subscriber. Consume and acknowledge it.
        assertEquals(SyncFailure.Refresh, repository.consumeFailure())
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
        repository.refreshFromBackend()
        val cancelled = launch { repository.refreshFromBackend() }
        runCurrent()
        cancelled.cancelAndJoin()
        assertTrue(cancelled.isCancelled)
        advanceTimeBy(2000)
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `remote cancellation propagates to refresh caller without an error event`() = runTest {
        val remote = object : RemoteTodoSource {
            override suspend fun load(): NoServerData = throw CancellationException("cancelled")
            override suspend fun save(item: TodoItem) = Unit
            override suspend fun delete(uid: TodoId) = Unit
        }
        val repository = LocalFirstTodoRepository(MemorySource(listOf(task(1))), remote, backgroundScope)
        try {
            repository.refreshFromBackend()
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            assertEquals(listOf(task(1)), repository.observeTodos().first())
        }
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `cancellation of current refresh completes MVI state without changing saved tasks`() = runTest {
        val first = task(1)
        val local = MemorySource(listOf(first))
        val remote = object : RemoteTodoSource {
            override suspend fun load(): NoServerData = throw CancellationException("cancelled call")
            override suspend fun save(item: TodoItem) = Unit
            override suspend fun delete(uid: TodoId) = Unit
        }
        val repository = LocalFirstTodoRepository(local, remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        assertEquals(LoadState.Ready, store.state.value.load)
        store.dispatch(TaskAction.Refresh)
        assertTrue(store.state.value.load is LoadState.Refreshing)
        runCurrent()
        assertEquals(LoadState.Ready, store.state.value.load)
        assertEquals(listOf(first), store.state.value.items)
        assertEquals(local.items, repository.observeTodos().first())
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `cancelling old refresh leaves current refresh and newer edits intact`() = runTest {
        val first = task(1)
        val local = MemorySource(listOf(first))
        val firstRefresh = CompletableDeferred<Job>()
        val secondRefresh = CompletableDeferred<Unit>()
        val remote = object : RemoteTodoSource {
            var requests = 0
            override suspend fun load(): NoServerData {
                if (++requests == 1) {
                    firstRefresh.complete(currentCoroutineContext().job)
                    awaitCancellation()
                }
                secondRefresh.await()
                return NoServerData
            }
            override suspend fun save(item: TodoItem) = Unit
            override suspend fun delete(uid: TodoId) = Unit
        }
        val repository = LocalFirstTodoRepository(local, remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        store.dispatch(TaskAction.Refresh)
        runCurrent()
        store.dispatch(TaskAction.Refresh)
        runCurrent()
        store.dispatch(TaskAction.UpdateTask(first.copy(text = "latest edit")))
        runCurrent()
        val latest = store.state.value
        assertTrue(latest.load is LoadState.Refreshing)
        assertEquals(WriteState.Idle, latest.write)
        firstRefresh.await().cancelAndJoin()
        runCurrent()
        assertSame(latest, store.state.value)
        secondRefresh.complete(Unit)
        runCurrent()
        assertEquals(LoadState.Ready, store.state.value.load)
        assertEquals(listOf(first.copy(text = "latest edit")), local.items)
        assertEquals(local.items, store.state.value.items)
        assertEquals(local.items, repository.observeTodos().first())
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `actual repository and MVI keep edits while overlapping refresh fails and older request completes`() = runTest {
        val local = MemorySource(listOf(task(1)))
        val firstRefresh = CompletableDeferred<Unit>()
        val secondRefresh = CompletableDeferred<Unit>()
        val remote = object : RemoteTodoSource {
            var requests = 0
            override suspend fun load(): NoServerData {
                if (++requests == 1) firstRefresh.await()
                else {
                    secondRefresh.await()
                    throw IOException("refresh")
                }
                return NoServerData
            }
            override suspend fun save(item: TodoItem) = Unit
            override suspend fun delete(uid: TodoId) = Unit
        }
        val repository = LocalFirstTodoRepository(local, remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        assertEquals(LoadState.Ready, store.state.value.load)
        store.dispatch(TaskAction.Refresh)
        runCurrent()
        store.dispatch(TaskAction.Refresh)
        runCurrent()
        store.dispatch(TaskAction.DeleteTask(task(1).uid))
        store.dispatch(TaskAction.CreateTask(task(2), createdAt))
        runCurrent()
        val saved = listOf(task(2).copy(createdAt = createdAt))
        assertEquals(saved, local.items)
        assertEquals(WriteState.Idle, store.state.value.write)
        secondRefresh.complete(Unit)
        runCurrent()
        assertEquals(LoadState.Ready, store.state.value.load)
        assertEquals(SyncFailure.Refresh, repository.consumeFailure())
        val latest = store.state.value
        firstRefresh.complete(Unit)
        runCurrent()
        assertSame(latest, store.state.value)
        assertEquals(saved, store.state.value.items)
        assertEquals(saved, repository.observeTodos().first())
    }

    @Test
    fun `repository flow updates Store even when no UI action initiated the change`() = runTest {
        val repository = LocalFirstTodoRepository(MemorySource(), RecordingRemote(), backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        repository.save(task(1))
        runCurrent()
        assertEquals(listOf(task(1)), store.state.value.items)
        repository.delete(task(1).uid)
        runCurrent()
        assertTrue(store.state.value.items.isEmpty())
    }
}

private suspend fun TodoRepository.consumeFailure(): SyncFailure {
    val event = syncFailures.first()
    acknowledgeSyncFailure(event.id)
    return event.failure
}

internal class MemorySource(initial: List<TodoItem> = emptyList()) : LocalTodoSource {
    var items = initial.immutableSnapshot()
    var loadGate: CompletableDeferred<Unit>? = null
    var saveGate: CompletableDeferred<Unit>? = null
    var failSave = false
    var loads = 0
    var saves = 0
    override suspend fun load(): List<TodoItem> {
        loads++
        loadGate?.await()
        return items
    }
    override suspend fun save(items: List<TodoItem>): List<TodoItem> {
        saves++
        saveGate?.await()
        if (failSave) throw IOException("local write")
        return items.immutableSnapshot().also { this.items = it }
    }
    override suspend fun getTodo(uid: TodoId) = items.firstOrNull { it.uid == uid }
    override suspend fun upsert(item: TodoItem) = save(items.filterNot { it.uid == item.uid } + item)
    override suspend fun delete(uid: TodoId) = save(items.filterNot { it.uid == uid })
}

private class RecordingRemote(private val failFirstWrite: Boolean = false) : RemoteTodoSource {
    val mutations = mutableListOf<Any>()
    override suspend fun load(): NoServerData {
        delay(1000)
        return NoServerData
    }
    override suspend fun save(item: TodoItem) {
        mutations.add(item)
        delay(1000)
        if (failFirstWrite && mutations.size == 1) throw IOException("write")
    }
    override suspend fun delete(uid: TodoId) {
        mutations.add(uid)
        delay(1000)
    }
}
