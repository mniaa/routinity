package app.routinity.data

import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import app.routinity.storage.FileStorage
import app.routinity.tasks.LoadState
import app.routinity.tasks.StorageService
import app.routinity.tasks.SyncState
import app.routinity.tasks.TaskAction
import app.routinity.tasks.TaskListState
import app.routinity.tasks.TaskStore
import app.routinity.tasks.WriteState
import app.routinity.tasks.createdAt
import app.routinity.tasks.reduce
import app.routinity.tasks.task
import java.io.File
import java.time.Clock
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE, application = android.app.Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class OrderedTodoChangesTest {
    @get:Rule val folder = TemporaryFolder()
    private val clock = Clock.fixed(createdAt, ZoneOffset.UTC)
    private fun file() = File(folder.root, "todos.json")
    private fun disk(file: File) = FileStorage(file, clock).loadSnapshot()

    @Test
    fun `edits A C B and deletion D reach network in accepted order while writes continue`() = runTest {
        val file = file()
        val a = task(1)
        val b = task(2)
        val c = task(3)
        val d = task(4)
        FileStorage(file, clock).saveSnapshot(listOf(a, b, c, d))
        val io = ManualDispatcher()
        val networkGate = CompletableDeferred<Unit>()
        val remote = OrderedRemote(firstWriteGate = networkGate)
        val repository = LocalFirstTodoRepository(FileTodoSource(FileStorage(file, clock), io), remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        io.runNext()
        runCurrent()
        assertEquals(LoadState.Ready, store.state.value.load)

        val updatedA = a.copy(text = "A edited")
        val updatedC = c.copy(text = "C edited first")
        val updatedB = b.copy(text = "B edited second")
        store.dispatch(TaskAction.UpdateTask(updatedA))
        runCurrent()
        assertEquals(listOf(a, b, c, d), disk(file))
        val firstRequest = (store.state.value.write as WriteState.Saving).request
        store.dispatch(TaskAction.UpdateTask(updatedC))
        store.dispatch(TaskAction.UpdateTask(updatedB))
        store.dispatch(TaskAction.DeleteTask(d.uid))
        assertEquals(firstRequest, (store.state.value.write as WriteState.Saving).request)
        assertEquals(listOf(TodoChange.Update(updatedA), TodoChange.Update(updatedC),
            TodoChange.Update(updatedB), TodoChange.Delete(d.uid)), store.state.value.pendingChanges)

        io.runNext()
        runCurrent()
        assertEquals(listOf(updatedA, b, c, d), disk(file))
        assertEquals(listOf(updatedA), remote.calls)
        io.runNext()
        runCurrent()
        val finalItems = listOf(updatedA, updatedB, updatedC)
        assertEquals(finalItems, disk(file))
        assertEquals(finalItems, store.state.value.items)
        assertEquals(finalItems, repository.observeTodos().first())
        assertTrue(store.state.value.pendingChanges.isEmpty())
        assertEquals(WriteState.Idle, store.state.value.write)
        assertEquals(SyncState.Sending, store.state.value.sync)
        assertEquals(listOf(updatedA), remote.calls)

        networkGate.complete(Unit)
        runCurrent()
        assertEquals(listOf(updatedA, updatedC, updatedB, d.uid), remote.calls)
        assertEquals(SyncState.Idle, store.state.value.sync)
        assertEquals(0, repository.pendingRemoteWrites.first())
    }

    @Test
    fun `repeated edits and transient create and delete survive StateFlow conflation in order`() = runTest {
        val file = file()
        val remote = OrderedRemote()
        val repository = LocalFirstTodoRepository(FileTodoSource(FileStorage(file, clock),
            UnconfinedTestDispatcher(testScheduler)), remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        val a = task(1).copy(createdAt = createdAt)
        val edited = a.copy(text = "first edit")
        val editedAgain = edited.copy(text = "second edit")
        val b = task(2).copy(createdAt = createdAt)
        store.dispatch(TaskAction.CreateTask(a, createdAt))
        store.dispatch(TaskAction.UpdateTask(edited))
        store.dispatch(TaskAction.UpdateTask(editedAgain))
        store.dispatch(TaskAction.CreateTask(b, createdAt))
        store.dispatch(TaskAction.DeleteTask(b.uid))
        store.dispatch(TaskAction.DeleteTask(a.uid))
        assertEquals(6, store.state.value.pendingChanges.size)
        assertTrue(store.state.value.items.isEmpty())
        runCurrent()
        assertEquals(listOf(a, edited, editedAgain, b, b.uid, a.uid), remote.calls)
        assertTrue(disk(file).isEmpty())
        assertTrue(repository.observeTodos().first().isEmpty())
        assertTrue(store.state.value.items.isEmpty())
        assertTrue(store.state.value.pendingChanges.isEmpty())
        assertEquals(WriteState.Idle, store.state.value.write)
    }

    @Test
    fun `direct repository deletion and insertion are preserved when pending MVI edit commits`() = runTest {
        val file = file()
        val a = task(1)
        val b = task(2)
        val c = task(3)
        FileStorage(file, clock).saveSnapshot(listOf(a, b))
        val remote = OrderedRemote()
        val repository = LocalFirstTodoRepository(FileTodoSource(FileStorage(file, clock),
            UnconfinedTestDispatcher(testScheduler)), remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        val edited = a.copy(text = "edited")
        store.dispatch(TaskAction.UpdateTask(edited))
        repository.delete(b.uid)
        repository.save(c)
        assertEquals(listOf(a, c), disk(file))
        runCurrent()
        assertEquals(listOf(edited, c), disk(file))
        assertEquals(listOf(edited, c), store.state.value.items)
        assertEquals(listOf(b.uid, c, edited), remote.calls)

        store.dispatch(TaskAction.UpdateTask(edited.copy(text = "stale edit")))
        repository.delete(a.uid)
        runCurrent()
        assertEquals(listOf(c), disk(file))
        assertEquals(listOf(c), repository.observeTodos().first())
        assertEquals(listOf(c), store.state.value.items)
        assertEquals(listOf(b.uid, c, edited, a.uid), remote.calls)
        assertTrue(store.state.value.pendingChanges.isEmpty())
    }

    @Test
    fun `pending completion command preserves newer fields changed directly in repository`() = runTest {
        val file = file()
        val a = task(1)
        FileStorage(file, clock).saveSnapshot(listOf(a))
        val remote = OrderedRemote()
        val repository = LocalFirstTodoRepository(FileTodoSource(FileStorage(file, clock),
            UnconfinedTestDispatcher(testScheduler)), remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        store.dispatch(TaskAction.ToggleTaskCompleted(a.uid))
        val updated = a.copy(text = "direct change")
        repository.save(updated)
        runCurrent()
        val expected = updated.copy(isDone = true)
        assertEquals(listOf(expected), disk(file))
        assertEquals(listOf(expected), store.state.value.items)
        assertEquals(listOf(updated, expected), remote.calls)
    }

    @Test
    fun `failed atomic write retains pending commands and retry enqueues each effective change once`() = runTest {
        val file = file()
        val remote = OrderedRemote()
        val repository = LocalFirstTodoRepository(FileTodoSource(FileStorage(file, clock),
            UnconfinedTestDispatcher(testScheduler)), remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        assertTrue(file.mkdir())
        val a = task(1).copy(createdAt = createdAt)
        val edited = a.copy(text = "edited during failure")
        val b = task(2).copy(createdAt = createdAt)
        store.dispatch(TaskAction.CreateTask(a, createdAt))
        runCurrent()
        assertTrue(store.state.value.write is WriteState.Failed)
        store.dispatch(TaskAction.UpdateTask(edited))
        store.dispatch(TaskAction.CreateTask(b, createdAt))
        store.dispatch(TaskAction.DeleteTask(a.uid))
        assertEquals(4, store.state.value.pendingChanges.size)
        assertTrue(remote.calls.isEmpty())
        assertTrue(repository.observeTodos().first().isEmpty())
        assertTrue(file.delete())
        store.dispatch(TaskAction.RetrySave)
        store.dispatch(TaskAction.RetrySave)
        runCurrent()
        assertEquals(listOf(a, edited, b, a.uid), remote.calls)
        assertEquals(listOf(b), disk(file))
        assertEquals(listOf(b), store.state.value.items)
        assertTrue(store.state.value.pendingChanges.isEmpty())
        assertEquals(WriteState.Idle, store.state.value.write)
        store.dispatch(TaskAction.RetrySave)
        runCurrent()
        assertEquals(listOf(a, edited, b, a.uid), remote.calls)
    }

    @Test
    fun `cancellation between atomic replacement and publication preserves committed snapshot and commands`() = runTest {
        val file = file()
        val io = ManualDispatcher()
        val remote = OrderedRemote()
        val repository = LocalFirstTodoRepository(FileTodoSource(FileStorage(file, clock), io), remote, backgroundScope)
        val initial = async { repository.reloadLocal() }
        runCurrent()
        io.runNext()
        runCurrent()
        initial.await()
        val a = task(1)
        val caller = launch { repository.save(a) }
        runCurrent()
        io.runNext()
        assertEquals(listOf(a), disk(file))
        caller.cancel()
        runCurrent()
        assertTrue(caller.isCancelled)
        assertEquals(listOf(a), repository.observeTodos().first())
        assertEquals(listOf(a), remote.calls)
        assertNull(withTimeoutOrNull(1) { repository.syncFailures.first() })
    }

    @Test
    fun `late refresh cannot resurrect deletion and rapid repeat refresh uses latest request`() = runTest {
        val file = file()
        val a = task(1)
        val b = task(2)
        FileStorage(file, clock).saveSnapshot(listOf(a, b))
        val gate = CompletableDeferred<Unit>()
        val remote = OrderedRemote(loadGate = gate)
        val repository = LocalFirstTodoRepository(FileTodoSource(FileStorage(file, clock),
            UnconfinedTestDispatcher(testScheduler)), remote, backgroundScope)
        val store = TaskStore(TaskListState(), ::reduce)
        StorageService(store, repository).observeIn(backgroundScope)
        runCurrent()
        store.dispatch(TaskAction.Refresh)
        store.dispatch(TaskAction.Refresh)
        runCurrent()
        assertEquals(listOf("Load"), remote.calls)
        store.dispatch(TaskAction.DeleteTask(a.uid))
        val edited = b.copy(text = "edited")
        store.dispatch(TaskAction.UpdateTask(edited))
        runCurrent()
        assertEquals(listOf(edited), disk(file))
        assertEquals(listOf("Load", a.uid, edited), remote.calls)
        assertEquals(WriteState.Idle, store.state.value.write)
        assertTrue(store.state.value.load is LoadState.Refreshing)
        gate.complete(Unit)
        runCurrent()
        assertEquals(LoadState.Ready, store.state.value.load)
        assertEquals(listOf(edited), disk(file))
        assertEquals(listOf(edited), repository.observeTodos().first())
        assertEquals(listOf(edited), store.state.value.items)
    }

    @Test
    fun `automatic expiry at local commit removes the expired task and appends its delete`() = runTest {
        val file = file()
        var now = createdAt
        val advancingClock = object : Clock() {
            override fun instant() = now
            override fun getZone(): ZoneId = ZoneOffset.UTC
            override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)
        }
        val expiring = task(1).copy(deadline = createdAt.plusSeconds(1))
        FileStorage(file, advancingClock).saveSnapshot(listOf(expiring))
        val remote = OrderedRemote()
        val repository = LocalFirstTodoRepository(FileTodoSource(FileStorage(file, advancingClock),
            UnconfinedTestDispatcher(testScheduler)), remote, backgroundScope)
        assertEquals(listOf(expiring), repository.observeTodos().first())
        now = createdAt.plusSeconds(1)
        val next = task(2)
        repository.save(next)
        runCurrent()
        assertEquals(listOf(next), FileStorage(file, advancingClock).loadSnapshot())
        assertEquals(listOf(next), repository.observeTodos().first())
        assertEquals(listOf(next, expiring.uid), remote.calls)
    }

    private class OrderedRemote(
        private val firstWriteGate: CompletableDeferred<Unit>? = null,
        private val loadGate: CompletableDeferred<Unit>? = null,
    ) : RemoteTodoSource {
        val calls = mutableListOf<Any>()
        override suspend fun load(): NoServerData {
            calls.add("Load")
            loadGate?.await()
            return NoServerData
        }
        override suspend fun save(item: TodoItem) {
            calls.add(item)
            if (calls.size == 1) firstWriteGate?.await()
        }
        override suspend fun delete(uid: TodoId) { calls.add(uid) }
    }

    private class ManualDispatcher : CoroutineDispatcher() {
        private val queued = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { queued.addLast(block) }
        fun runNext() { queued.removeFirst().run() }
    }
}
