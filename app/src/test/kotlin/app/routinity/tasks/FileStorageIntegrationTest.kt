package app.routinity.tasks

import app.routinity.data.FileTodoSource
import app.routinity.data.LocalFirstTodoRepository
import app.routinity.data.StubRemoteTodoSource
import app.routinity.storage.FileStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE, application = android.app.Application::class)
class FileStorageIntegrationTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `service writes create edit completion and deletion across new stores`() = runBlocking {
        withTimeout(10_000) {
            val file = File(temporary.root, "todos.json")
            val store = TaskStore(TaskListState(), ::reduce)
            val service = startService(store, file)
            val first = task(1, "Первое дело")
            val second = task(2, "Второе дело")
            try {
                store.state.first { it.load == LoadState.Ready }
                store.dispatch(TaskAction.CreateTask(first, createdAt))
                store.dispatch(TaskAction.CreateTask(second, createdAt))
                store.state.first { it.write == WriteState.Idle }
                assertEquals(store.state.value.items, FileStorage(file).loadSnapshot())
                store.dispatch(TaskAction.UpdateTask(first.copy(text = "Исправлено")))
                store.dispatch(TaskAction.ToggleTaskCompleted(first.uid))
                store.dispatch(TaskAction.DeleteTask(second.uid))
                store.state.first { it.write == WriteState.Idle }
            } finally {
                service.cancelAndJoin()
            }
            val restored = TaskStore(TaskListState(), ::reduce)
            val reader = startService(restored, file)
            try {
                val state = restored.state.first { it.load == LoadState.Ready }
                assertEquals(listOf(first.copy(text = "Исправлено", isDone = true, createdAt = createdAt)), state.items)
            } finally {
                reader.cancelAndJoin()
            }
        }
    }

    @Test
    fun `corrupt file is preserved and failed load cannot write an empty snapshot`() = runBlocking {
        withTimeout(10_000) {
            val file = temporary.newFile()
            val corrupt = "[{\"uid\":"
            file.writeText(corrupt)
            val store = TaskStore(TaskListState(), ::reduce)
            val service = startService(store, file)
            try {
                store.state.first { it.load is LoadState.InitialFailed }
                store.dispatch(TaskAction.CreateTask(task(1), createdAt))
                assertTrue(store.state.value.items.isEmpty())
                assertEquals(WriteState.Idle, store.state.value.write)
                assertEquals(corrupt, file.readText())
                file.writeText("[]")
                store.dispatch(TaskAction.RetryLoad)
                store.state.first { it.load == LoadState.Ready }
                assertEquals("[]", file.readText())
            } finally {
                service.cancelAndJoin()
            }
        }
    }

    @Test
    fun `real atomic write failure preserves changes and retry persists the newest snapshot`() = runBlocking {
        withTimeout(10_000) {
            val file = File(temporary.root, "todos.json")
            val store = TaskStore(TaskListState(), ::reduce)
            val service = startService(store, file)
            try {
                store.state.first { it.load == LoadState.Ready }
                assertTrue(file.mkdir())
                store.dispatch(TaskAction.CreateTask(task(1), createdAt))
                store.state.first { it.write is WriteState.Failed }
                store.dispatch(TaskAction.CreateTask(task(2), createdAt))
                assertTrue(file.isDirectory)
                assertEquals(2, store.state.value.items.size)
                assertTrue(file.delete())
                store.dispatch(TaskAction.RetrySave)
                val saved = store.state.first { it.write == WriteState.Idle }
                assertEquals(saved.items, FileStorage(file).loadSnapshot())
                assertEquals(2, saved.items.size)
            } finally {
                service.cancelAndJoin()
            }
        }
    }
}

private fun CoroutineScope.startService(store: TaskStore, file: File): Job {
    val owner = Job(coroutineContext[Job])
    val scope = CoroutineScope(coroutineContext + owner)
    val repository = LocalFirstTodoRepository(
        FileTodoSource(FileStorage(file), Dispatchers.IO),
        StubRemoteTodoSource(0) { false },
        scope,
    )
    StorageService(store, repository).observeIn(scope)
    return owner
}
