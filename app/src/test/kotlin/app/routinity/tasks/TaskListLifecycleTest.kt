package app.routinity.tasks

import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.routinity.AppGraph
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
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
                previous.store.state.first { it.load == LoadState.Ready }
                clock.arm(firstWrite)
                previous.store.dispatch(TaskAction.CreateTask(first, createdAt))
                assertTrue(firstWrite.entered.await(5, TimeUnit.SECONDS))
                assertTrue(previous.store.state.value.write is WriteState.Saving)

                firstController.pause().stop().destroy()
                destroyed = true
                assertTrue(previousJob.isCancelled)
                assertTrue(owner.isActive)

                val nextController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
                try {
                    val next = ViewModelProvider(nextController.get(), graph.viewModelFactory)[TaskListViewModel::class.java]
                    assertNotSame(previous, next)
                    next.store.state.first { it.load == LoadState.Ready }
                    assertEquals(listOf(first.copy(createdAt = createdAt)), next.store.state.value.items)
                    assertSame(previous.store, next.store)
                    assertTrue(next.store.state.value.write is WriteState.Saving)
                    next.store.dispatch(TaskAction.CreateTask(second, createdAt))
                    assertEquals(2, next.store.state.value.items.size)
                    assertTrue(next.store.state.value.write is WriteState.Saving)
                    assertEquals(1, owner.children.count())

                    clock.arm(secondWrite)
                    firstWrite.release.countDown()
                    assertTrue(secondWrite.entered.await(5, TimeUnit.SECONDS))
                    assertEquals(listOf(first.copy(createdAt = createdAt)), FileStorage(file, Clock.systemUTC()).loadSnapshot())
                    assertTrue(next.store.state.value.write is WriteState.Saving)
                    secondWrite.release.countDown()
                    val saved = next.store.state.first { it.write == WriteState.Idle }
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
            assertSame(first.store, next.store)
            val loaded = withTimeout(10_000) { next.store.state.first { it.load == LoadState.Ready } }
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
            val store = ViewModelProvider(controller.get(), graph.viewModelFactory)[TaskListViewModel::class.java].store
            val write = WriteGate()
            try {
                store.state.first { it.load == LoadState.Ready }
                clock.arm(write)
                store.dispatch(TaskAction.CreateTask(task(1), createdAt))
                assertTrue(write.entered.await(5, TimeUnit.SECONDS))
                val pending = store.state.value
                owner.cancel()
                write.release.countDown()
                owner.join()
                assertTrue(owner.isCancelled)
                assertTrue(owner.children.none())
                assertSame(pending, store.state.value)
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
        val service = StorageService(store, object : TaskStorage {
            override suspend fun load() = emptyList<TodoItem>()
            override suspend fun save(items: List<TodoItem>): List<TodoItem> {
                saves++
                return writeGate.await()
            }
        }, Dispatchers.Unconfined)
        val owner = Job()
        service.observeIn(CoroutineScope(owner + Dispatchers.Unconfined))
        val factory = viewModelFactory { initializer { TaskListViewModel(store) } }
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
            assertEquals(before, recreated.store.state.value)
            assertEquals(listOf(item.copy(createdAt = createdAt), second.copy(createdAt = createdAt.plusSeconds(1))),
                recreated.store.state.value.items)
        } finally {
            controller.pause().stop().destroy()
            runBlocking { owner.cancelAndJoin() }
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
