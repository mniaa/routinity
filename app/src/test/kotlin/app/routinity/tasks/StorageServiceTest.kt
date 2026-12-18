package app.routinity.tasks

import app.routinity.data.RepositorySnapshot
import app.routinity.data.immutableSnapshot
import app.routinity.data.SyncFailureEvent
import app.routinity.data.TodoChange
import app.routinity.data.TodoRepository
import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageServiceTest {
    @Test
    fun `naive response handling overwrites the newer snapshot`() = runTest {
        withTimeout(10_000) {
            val fake = ControlledStorage()
            var items = emptyList<TodoItem>()
            val first = launch { items = fake.load() }
            val old = fake.loads.receive()
            val second = launch { items = fake.load() }
            val fresh = fake.loads.receive()
            fresh.complete(listOf(task(2)))
            second.join()
            assertEquals(listOf(task(2)), items)
            old.complete(listOf(task(1)))
            first.join()
            assertEquals(listOf(task(1)), items)
        }
    }

    @Test
    fun `production service delivers both answers and reducer keeps the newer snapshot`() = withService { store, fake, actions ->
        val old = fake.loads.receive()
        val oldId = checkNotNull(store.state.value.load.pendingRequest).id
        store.dispatch(TaskAction.Refresh)
        val fresh = fake.loads.receive()
        val freshId = checkNotNull(store.state.value.load.pendingRequest).id
        fresh.complete(listOf(task(2)))
        actions.awaitAction(loadSucceeded(freshId, listOf(task(2))))
        val latest = store.state.value
        assertEquals(listOf(task(2)), latest.items)
        old.complete(listOf(task(1)))
        actions.awaitAction(loadSucceeded(oldId, listOf(task(1))))
        assertSame(latest, store.state.value)
    }

    @Test
    fun `late load failure is delivered but leaves the successful state intact`() = withService { store, fake, actions ->
        val old = fake.loads.receive()
        val oldId = checkNotNull(store.state.value.load.pendingRequest).id
        store.dispatch(TaskAction.Refresh)
        fake.loads.receive().complete(listOf(task(2)))
        val latest = store.state.first { it.load == LoadState.Ready }
        old.completeExceptionally(IOException("old response"))
        actions.awaitAction(TaskAction.NotifyLoadFailed(oldId))
        assertSame(latest, store.state.value)
    }

    @Test
    fun `failed initial read launches no save and can retry`() = withService { store, fake, _ ->
        fake.loads.receive().completeExceptionally(IOException("read"))
        store.state.first { it.load is LoadState.InitialFailed }
        store.dispatch(TaskAction.CreateTask(task(1), createdAt))
        assertTrue(fake.saves.tryReceive().isFailure)
        store.dispatch(TaskAction.RetryLoad)
        fake.loads.receive().complete(listOf(task(2)))
        assertEquals(listOf(task(2)), store.state.first { it.load == LoadState.Ready }.items)
    }

    @Test
    fun `writes are serialized and next save includes edits made during first write`() = withService { store, fake, _ ->
        fake.loads.receive().complete(emptyList())
        store.state.first { it.load == LoadState.Ready }
        store.dispatch(TaskAction.CreateTask(task(1), createdAt))
        val first = fake.saves.receive()
        store.dispatch(TaskAction.CreateTask(task(2), createdAt))
        assertEquals(1, first.items.size)
        assertEquals(listOf(TodoChange.Create(task(1).copy(createdAt = createdAt))), first.changes)
        assertTrue(fake.saves.tryReceive().isFailure)
        first.result.complete(first.items)
        val second = fake.saves.receive()
        assertEquals(store.state.value.items, second.items)
        assertEquals(2, second.items.size)
        assertEquals(listOf(TodoChange.Create(task(2).copy(createdAt = createdAt))), second.changes)
        second.result.complete(second.items)
        assertEquals(second.items, store.state.first { it.write == WriteState.Idle }.items)
    }

    @Test
    fun `write failure retains both changes and retry writes ordered changes`() = withService { store, fake, _ ->
        fake.loads.receive().complete(emptyList())
        store.state.first { it.load == LoadState.Ready }
        store.dispatch(TaskAction.CreateTask(task(1), createdAt))
        val first = fake.saves.receive()
        store.dispatch(TaskAction.CreateTask(task(2), createdAt))
        first.result.completeExceptionally(IOException("write"))
        val failed = store.state.first { it.write is WriteState.Failed }
        assertEquals(2, failed.items.size)
        assertTrue(fake.saves.tryReceive().isFailure)
        store.dispatch(TaskAction.RetrySave)
        val retry = fake.saves.receive()
        assertEquals(failed.items, retry.items)
        assertEquals(failed.pendingChanges, retry.changes)
        retry.result.complete(retry.items)
        assertEquals(failed.items, store.state.first { it.write == WriteState.Idle }.items)
    }

    @Test
    fun `matching refresh response cannot overwrite changes already saved`() = withService { store, fake, actions ->
        fake.loads.receive().complete(listOf(task(1)))
        store.state.first { it.load == LoadState.Ready }
        store.dispatch(TaskAction.Refresh)
        val refresh = fake.loads.receive()
        val readId = checkNotNull(store.state.value.load.pendingRequest).id
        store.dispatch(TaskAction.DeleteTask(task(1).uid))
        val save = fake.saves.receive()
        assertTrue(save.items.isEmpty())
        save.result.complete(save.items)
        store.state.first { it.write == WriteState.Idle }
        refresh.complete(listOf(task(1)))
        actions.awaitAction(loadSucceeded(readId, listOf(task(1))))
        assertTrue(store.state.value.items.isEmpty())
        assertEquals(LoadState.Ready, store.state.value.load)
    }

    private fun withService(
        block: suspend (TaskStore, ControlledStorage, Channel<TaskAction>) -> Unit,
    ) = runTest {
        withTimeout(10_000) {
            val actions = Channel<TaskAction>(Channel.UNLIMITED)
            val store = TaskStore(TaskListState()) { state, action ->
                reduce(state, action).also { actions.trySend(action) }
            }
            val fake = ControlledStorage()
            val job = StorageService(store, fake).observeIn(this)
            try {
                block(store, fake, actions)
            } finally {
                job.cancelAndJoin()
            }
        }
    }
}

private suspend fun Channel<TaskAction>.awaitAction(expected: TaskAction) {
    while (true) {
        val action = receive()
        if (action is TaskAction.NotifyLoadSucceeded && expected is TaskAction.NotifyLoadSucceeded) {
            if (action.operationId == expected.operationId && action.snapshot.items == expected.snapshot.items) return
        } else if (action == expected) return
    }
}

internal abstract class TestRepository : TodoRepository {
    override fun observeSnapshots() = emptyFlow<RepositorySnapshot>()
    override val syncFailures = emptyFlow<SyncFailureEvent>()
    override fun acknowledgeSyncFailure(id: Long) = Unit
    override val pendingRemoteWrites = flowOf(0)
    override suspend fun getTodo(uid: TodoId): TodoItem? = error("Unexpected get")
    override suspend fun save(item: TodoItem) = error("Unexpected save")
    override suspend fun delete(uid: TodoId) = error("Unexpected delete")
    override suspend fun refreshFromBackend() = Unit
    override suspend fun reloadLocal(): RepositorySnapshot = error("Unexpected load")
    override suspend fun applyChanges(changes: List<TodoChange>): RepositorySnapshot = error("Unexpected changes")
}

private class ControlledStorage : TestRepository() {
    private var revision = 0L
    private var committed = emptyList<TodoItem>()

    override suspend fun reloadLocal(): RepositorySnapshot {
        val version = ++revision
        val items = load().immutableSnapshot()
        committed = items
        return RepositorySnapshot(version, items)
    }

    override suspend fun applyChanges(changes: List<TodoChange>): RepositorySnapshot {
        val version = ++revision
        val desired = changes.fold(committed) { items, change -> change.applyTo(items) }
        val saved = saveItems(changes, desired).immutableSnapshot()
        committed = saved
        return RepositorySnapshot(version, saved)
    }

    val loads = Channel<CompletableDeferred<List<TodoItem>>>(Channel.UNLIMITED)
    val saves = Channel<PendingSave>(Channel.UNLIMITED)

    suspend fun load(): List<TodoItem> {
        val result = CompletableDeferred<List<TodoItem>>()
        loads.send(result)
        return result.await()
    }

    private suspend fun saveItems(changes: List<TodoChange>, items: List<TodoItem>): List<TodoItem> {
        val result = CompletableDeferred<List<TodoItem>>()
        saves.send(PendingSave(changes, items, result))
        return result.await()
    }
}

private data class PendingSave(val changes: List<TodoChange>, val items: List<TodoItem>, val result: CompletableDeferred<List<TodoItem>>)
