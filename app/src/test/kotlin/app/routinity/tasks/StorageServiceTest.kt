package app.routinity.tasks

import app.routinity.model.TodoItem
import java.io.IOException
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageServiceTest {
    @Test
    fun `naive response handling overwrites the newer snapshot`() = runBlocking {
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
        actions.awaitAction(TaskAction.NotifyLoadSucceeded(freshId, listOf(task(2))))
        val latest = store.state.value
        assertEquals(listOf(task(2)), latest.items)
        old.complete(listOf(task(1)))
        actions.awaitAction(TaskAction.NotifyLoadSucceeded(oldId, listOf(task(1))))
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
        assertTrue(fake.saves.tryReceive().isFailure)
        first.result.complete(first.items)
        val second = fake.saves.receive()
        assertEquals(store.state.value.items, second.items)
        assertEquals(2, second.items.size)
        second.result.complete(second.items)
        assertEquals(second.items, store.state.first { it.write == WriteState.Idle }.items)
    }

    @Test
    fun `write failure retains both changes and retry writes latest snapshot`() = withService { store, fake, _ ->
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
        actions.awaitAction(TaskAction.NotifyLoadSucceeded(readId, listOf(task(1))))
        assertTrue(store.state.value.items.isEmpty())
        assertEquals(LoadState.Ready, store.state.value.load)
    }

    private fun withService(
        block: suspend (TaskStore, ControlledStorage, Channel<TaskAction>) -> Unit,
    ) = runBlocking {
        withTimeout(10_000) {
            val actions = Channel<TaskAction>(Channel.UNLIMITED)
            val store = TaskStore(TaskListState()) { state, action ->
                reduce(state, action).also { actions.trySend(action) }
            }
            val fake = ControlledStorage()
            val dispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher
            val job = StorageService(store, fake, dispatcher).observeIn(this)
            try {
                block(store, fake, actions)
            } finally {
                job.cancelAndJoin()
            }
        }
    }
}

private suspend fun Channel<TaskAction>.awaitAction(expected: TaskAction) {
    while (receive() != expected) {
        // Consume preceding actions until the actual response is delivered to the reducer.
    }
}

private class ControlledStorage : TaskStorage {
    val loads = Channel<CompletableDeferred<List<TodoItem>>>(Channel.UNLIMITED)
    val saves = Channel<PendingSave>(Channel.UNLIMITED)

    override suspend fun load(): List<TodoItem> {
        val result = CompletableDeferred<List<TodoItem>>()
        loads.send(result)
        return result.await()
    }

    override suspend fun save(items: List<TodoItem>): List<TodoItem> {
        val result = CompletableDeferred<List<TodoItem>>()
        saves.send(PendingSave(items, result))
        return result.await()
    }
}

private data class PendingSave(val items: List<TodoItem>, val result: CompletableDeferred<List<TodoItem>>)
