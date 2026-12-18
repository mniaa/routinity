package app.routinity.tasks

import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.routinity.AppGraph
import app.routinity.data.FileTodoSource
import app.routinity.data.LocalFirstTodoRepository
import app.routinity.data.RepositorySnapshot
import app.routinity.data.StubRemoteTodoSource
import app.routinity.data.SyncFailure
import app.routinity.data.SyncFailureEvent
import app.routinity.data.TodoChange
import app.routinity.data.immutableSnapshot
import kotlinx.coroutines.flow.emptyFlow
import app.routinity.RoutinityApplication
import app.routinity.model.TodoItem
import app.routinity.storage.FileStorage
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE, application = android.app.Application::class)
class TaskListLifecycleTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `new activity retains pending file write after final destruction of previous activity`() = runBlocking {
        withTimeout(10_000) {
            val file = File(temporary.root, "todos.json")
            val clock = SaveGateClock()
            val owner = Job()
            val graph = AppGraph(file, Dispatchers.IO, clock, CoroutineScope(owner + Dispatchers.IO))
            val first = task(1, "Первое дело")
            val second = task(2, "Второе дело")
            val firstController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val previous = ViewModelProvider(firstController.get(), graph.viewModelFactory)[TaskListViewModel::class.java]
            val previousJob = checkNotNull(previous.viewModelScope.coroutineContext[Job])
            val firstWrite = WriteGate()
            val secondWrite = WriteGate()
            var destroyed = false
            try {
                previous.state.first { it.load == LoadState.Ready }
                clock.arm(firstWrite)
                previous.dispatch(TaskAction.CreateTask(first, createdAt))
                assertTrue(firstWrite.entered.await(5, TimeUnit.SECONDS))
                assertTrue(previous.state.value.write is WriteState.Saving)

                firstController.pause().stop().destroy()
                destroyed = true
                assertTrue(previousJob.isCancelled)
                assertTrue(owner.isActive)

                val nextController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
                try {
                    val next = ViewModelProvider(nextController.get(), graph.viewModelFactory)[TaskListViewModel::class.java]
                    assertNotSame(previous, next)
                    next.state.first { it.load == LoadState.Ready }
                    assertEquals(listOf(first.copy(createdAt = createdAt)), next.state.value.items)
                    assertSame(previous.state, next.state)
                    assertTrue(next.state.value.write is WriteState.Saving)
                    next.dispatch(TaskAction.CreateTask(second, createdAt))
                    assertEquals(2, next.state.value.items.size)
                    assertTrue(next.state.value.write is WriteState.Saving)
                    assertEquals(2, owner.children.count())

                    clock.arm(secondWrite)
                    firstWrite.release.countDown()
                    assertTrue(secondWrite.entered.await(5, TimeUnit.SECONDS))
                    assertEquals(listOf(first.copy(createdAt = createdAt)), FileStorage(file, Clock.systemUTC()).loadSnapshot())
                    assertTrue(next.state.value.write is WriteState.Saving)
                    secondWrite.release.countDown()
                    val saved = next.state.first { it.write == WriteState.Idle }
                    assertEquals(listOf(first.copy(createdAt = createdAt), second.copy(createdAt = createdAt)), saved.items)
                    assertEquals(saved.items, FileStorage(file, Clock.systemUTC()).loadSnapshot())
                } finally {
                    nextController.pause().stop().destroy()
                }
            } finally {
                firstWrite.release.countDown()
                secondWrite.release.countDown()
                if (!destroyed) firstController.pause().stop().destroy()
                previousJob.join()
                owner.cancelAndJoin()
            }
        }
    }

    @Test
    @Config(application = RoutinityApplication::class)
    fun `application supplies one graph and store to distinct activities`() = runBlocking {
        val firstController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val application = firstController.get().application as RoutinityApplication
        val graph = application.graph
        val first = ViewModelProvider(firstController.get(), graph.viewModelFactory)[TaskListViewModel::class.java]
        firstController.pause().stop().destroy()

        val nextController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val nextApplication = nextController.get().application as RoutinityApplication
            val next = ViewModelProvider(nextController.get(), nextApplication.graph.viewModelFactory)[TaskListViewModel::class.java]
            assertSame(application, nextApplication)
            assertSame(graph, nextApplication.graph)
            assertNotSame(first, next)
            assertSame(first.state, next.state)
            val loaded = withTimeout(10_000) { next.state.first { it.load == LoadState.Ready } }
            assertEquals(LoadState.Ready, loaded.load)
        } finally {
            nextController.pause().stop().destroy()
            application.onTerminate()
        }
    }

    @Test
    fun `ending graph scope cancels active observer without dispatching success after cancellation`() = runBlocking {
        withTimeout(10_000) {
            val file = File(temporary.root, "todos.json")
            val clock = SaveGateClock()
            val owner = Job()
            val graph = AppGraph(file, Dispatchers.IO, clock, CoroutineScope(owner + Dispatchers.IO))
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val viewModel = ViewModelProvider(controller.get(), graph.viewModelFactory)[TaskListViewModel::class.java]
            val write = WriteGate()
            try {
                viewModel.state.first { it.load == LoadState.Ready }
                clock.arm(write)
                viewModel.dispatch(TaskAction.CreateTask(task(1), createdAt))
                assertTrue(write.entered.await(5, TimeUnit.SECONDS))
                val pending = viewModel.state.value
                owner.cancel()
                write.release.countDown()
                owner.join()
                assertTrue(owner.isCancelled)
                assertTrue(owner.children.none())
                assertSame(pending, viewModel.state.value)
            } finally {
                write.release.countDown()
                controller.pause().stop().destroy()
                owner.cancelAndJoin()
            }
        }
    }

    @Test
    fun `activity recreation retains full list and pending save outside saved state`() {
        val item = task(1, "А".repeat(600_000)).copy(deadline = createdAt, isDone = true)
        val second = task(2)
        val store = TaskStore(loadedState(), ::reduce)
        val writeGate = CompletableDeferred<List<TodoItem>>()
        var saves = 0
        val service = StorageService(store, object : TestRepository() {
            override suspend fun applyChanges(changes: List<TodoChange>): RepositorySnapshot {
                saves++
                return RepositorySnapshot(saves.toLong(), writeGate.await().immutableSnapshot())
            }
        })
        val owner = Job()
        service.observeIn(CoroutineScope(owner + Dispatchers.Unconfined))
        val factory = viewModelFactory { initializer { TaskListViewModel(store, emptyFlow()) {} } }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val retained = ViewModelProvider(activity, factory)[TaskListViewModel::class.java]
            store.dispatch(TaskAction.CreateTask(item, createdAt))
            store.dispatch(TaskAction.CreateTask(second, createdAt.plusSeconds(1)))
            val before = store.state.value
            assertTrue(before.write is WriteState.Saving)
            assertEquals(1, saves)
            val state = Bundle()
            controller.saveInstanceState(state)
            val parcel = Parcel.obtain()
            try {
                parcel.writeBundle(state)
                assertTrue(parcel.dataSize() < 64 * 1024)
            } finally {
                parcel.recycle()
            }
            controller.recreate()
            assertNotSame(activity, controller.get())
            val recreated = ViewModelProvider(controller.get(), factory)[TaskListViewModel::class.java]
            assertSame(retained, recreated)
            assertEquals(1, saves)
            assertEquals(before, recreated.state.value)
            assertEquals(listOf(item.copy(createdAt = createdAt), second.copy(createdAt = createdAt.plusSeconds(1))),
                recreated.state.value.items)
        } finally {
            controller.pause().stop().destroy()
            runBlocking { owner.cancelAndJoin() }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `refresh and pending CRUD retain latest disk data after activity is destroyed`() = runTest {
        val file = File(temporary.root, "todos.json")
        val clock = Clock.fixed(createdAt, ZoneId.of("UTC"))
        val existing = task(1)
        FileStorage(file, clock).saveSnapshot(listOf(existing))
        val graph = AppGraph(file, UnconfinedTestDispatcher(testScheduler), clock, backgroundScope)
        val firstController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val first = ViewModelProvider(firstController.get(), graph.viewModelFactory)[TaskListViewModel::class.java]
        runCurrent()
        first.dispatch(TaskAction.Refresh)
        runCurrent()
        assertTrue(first.state.value.load is LoadState.Refreshing)
        first.dispatch(TaskAction.DeleteTask(existing.uid))
        firstController.pause().stop().destroy()

        val nextController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val next = ViewModelProvider(nextController.get(), graph.viewModelFactory)[TaskListViewModel::class.java]
            assertSame(first.state, next.state)
            val second = task(2).copy(createdAt = createdAt)
            next.dispatch(TaskAction.CreateTask(second, createdAt))
            val edited = second.copy(text = "latest edit")
            next.dispatch(TaskAction.UpdateTask(edited))
            runCurrent()
            assertEquals(listOf(edited), FileStorage(file, clock).loadSnapshot())
            assertEquals(WriteState.Idle, next.state.value.write)
            assertTrue(next.state.value.pendingChanges.isEmpty())
            assertEquals(SyncState.Sending, next.state.value.sync)
            advanceTimeBy(2501)
            runCurrent()
            assertEquals(LoadState.Ready, next.state.value.load)
            assertEquals(listOf(edited), next.state.value.items)
            assertEquals(listOf(edited), FileStorage(file, clock).loadSnapshot())
            advanceTimeBy(7500)
            runCurrent()
            assertEquals(SyncState.Idle, next.state.value.sync)
        } finally {
            nextController.pause().stop().destroy()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `unacknowledged failure survives new activity and acknowledged failure is not repeated`() = runTest {
        val file = File(temporary.root, "todos.json")
        val repository = LocalFirstTodoRepository(
            FileTodoSource(FileStorage(file), UnconfinedTestDispatcher(testScheduler)),
            StubRemoteTodoSource(0) { true }, backgroundScope,
        )
        val store = TaskStore(loadedState(), ::reduce)
        val factory = viewModelFactory {
            initializer { TaskListViewModel(store, repository.syncFailures, repository::acknowledgeSyncFailure) }
        }
        val firstController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val first = ViewModelProvider(firstController.get(), factory)[TaskListViewModel::class.java]
        val received = CompletableDeferred<SyncFailureEvent>()
        val oldSubscriber = launch {
            first.events.collect { event ->
                received.complete(event)
                CompletableDeferred<Unit>().await()
            }
        }
        runCurrent()
        val error = runCatching { repository.refreshFromBackend() }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        val event = received.await()
        assertEquals(SyncFailure.Refresh, event.failure)
        firstController.pause().stop().destroy()
        oldSubscriber.cancelAndJoin()

        val nextController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val next = ViewModelProvider(nextController.get(), factory)[TaskListViewModel::class.java]
            assertNotSame(first, next)
            assertEquals(event, next.events.first())
            next.acknowledgeEvent(event.id)
        } finally {
            nextController.pause().stop().destroy()
        }
        val thirdController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val third = ViewModelProvider(thirdController.get(), factory)[TaskListViewModel::class.java]
            assertNull(withTimeoutOrNull(1) { third.events.first() })
        } finally {
            thirdController.pause().stop().destroy()
        }
    }
}

private class WriteGate {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
}

private class SaveGateClock : Clock() {
    private val nextGate = AtomicReference<WriteGate?>()

    fun arm(gate: WriteGate) {
        check(nextGate.compareAndSet(null, gate))
    }

    override fun instant(): Instant {
        nextGate.getAndSet(null)?.let { gate ->
            gate.entered.countDown()
            check(gate.release.await(10, TimeUnit.SECONDS)) { "Timed out waiting for the test to release the write" }
        }
        return createdAt
    }

    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId): Clock = fixed(createdAt, zone)
}
