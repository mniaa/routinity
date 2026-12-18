package app.routinity.tasks

import app.routinity.data.RepositorySnapshot
import app.routinity.data.TodoChange
import app.routinity.data.immutableSnapshot
import app.routinity.model.Importance
import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.time.Instant
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

internal val createdAt: Instant = Instant.parse("2026-12-18T10:00:00.123Z")
internal fun task(id: Long, text: String = "Дело $id") =
    TodoItem(TodoId(UUID(0, id)), text, Importance.NORMAL, argb = 0x77123456)

internal fun loadSucceeded(id: Long, items: List<TodoItem>) =
    TaskAction.NotifyLoadSucceeded(id, RepositorySnapshot(id, items.immutableSnapshot()))

internal fun saveSucceeded(id: Long, items: List<TodoItem>) =
    TaskAction.NotifySaveSucceeded(id, RepositorySnapshot(id, items.immutableSnapshot()))

internal fun loadedState(items: List<TodoItem> = emptyList()): TaskListState =
    reduce(TaskListState(), loadSucceeded(1, items))

class TaskReducerTest {
    private val first = task(1)
    private val second = task(2)
    private val initial = loadedState(listOf(first.copy(createdAt = createdAt), second.copy(createdAt = createdAt)))

    @Test
    fun `creation adds one task even after repeated submission`() {
        val empty = loadedState()
        val added = reduce(empty, TaskAction.CreateTask(first, createdAt))
        val repeated = reduce(added, TaskAction.CreateTask(first, createdAt.plusSeconds(1)))
        assertEquals(listOf(first.copy(createdAt = createdAt)), added.items)
        assertSame(added, repeated)
        assertTrue(empty.items.isEmpty())
        assertEquals(added, reduce(empty, TaskAction.CreateTask(first, createdAt)))
    }

    @Test
    fun `editing replaces the matching task and retains identifier and creation time`() {
        val edited = first.copy(text = "Новый текст", importance = Importance.HIGH, deadline = createdAt)
        val updated = reduce(initial, TaskAction.UpdateTask(edited))
        assertEquals(listOf(edited.copy(createdAt = createdAt), second.copy(createdAt = createdAt)), updated.items)
        assertEquals(first.uid, updated.items.first().uid)
        assertSame(updated, reduce(updated, TaskAction.UpdateTask(task(3))))
        assertEquals(first.copy(createdAt = createdAt), initial.items.first())
    }

    @Test
    fun `checkbox only toggles the selected task`() {
        val changed = reduce(initial, TaskAction.ToggleTaskCompleted(first.uid))
        assertTrue(changed.items.first().isDone)
        assertFalse(changed.items.last().isDone)
        assertEquals(initial.items, reduce(changed, TaskAction.ToggleTaskCompleted(first.uid)).items)
    }

    @Test
    fun `deletion removes only the confirmed identifier`() {
        val deleted = reduce(initial, TaskAction.DeleteTask(first.uid))
        assertEquals(listOf(initial.items.last()), deleted.items)
        assertSame(deleted, reduce(deleted, TaskAction.DeleteTask(first.uid)))
    }

    @Test
    fun `successful initial load copies input and permits edits`() {
        val mutable = mutableListOf(first)
        val loaded = loadedState(mutable)
        mutable.clear()
        assertEquals(listOf(first), loaded.items)
        assertEquals(LoadState.Ready, loaded.load)
        assertEquals(WriteState.Idle, loaded.write)
    }

    @Test
    fun `failed initial load blocks writes until successful retry`() {
        val failed = reduce(TaskListState(), TaskAction.NotifyLoadFailed(1))
        assertEquals(LoadState.InitialFailed(1), failed.load)
        assertSame(failed, reduce(failed, TaskAction.CreateTask(first, createdAt)))
        val retry = reduce(failed, TaskAction.RetryLoad)
        val request = checkNotNull(retry.load.pendingRequest)
        assertTrue(request.id > 1)
        assertEquals(listOf(first), reduce(retry, loadSucceeded(request.id, listOf(first))).items)
    }

    @Test
    fun `write succeeds only after matching result and adopts saved snapshot`() {
        val added = reduce(initial, TaskAction.DeleteTask(first.uid))
        val request = (added.write as WriteState.Saving).request
        assertEquals(listOf(TodoChange.Delete(first.uid)), request.changes)
        assertEquals(added.items, request.changes.fold(initial.items as List<TodoItem>) { items, change -> change.applyTo(items) })
        assertSame(added, reduce(added, saveSucceeded(request.id + 1, emptyList())))
        val saved = reduce(added, saveSucceeded(request.id, emptyList()))
        assertEquals(WriteState.Idle, saved.write)
        assertTrue(saved.items.isEmpty())
    }

    @Test
    fun `older write success schedules the remaining changes and ignores duplicate results`() {
        val one = reduce(loadedState(), TaskAction.CreateTask(first, createdAt))
        val request = (one.write as WriteState.Saving).request
        val two = reduce(one, TaskAction.CreateTask(second, createdAt))
        assertEquals(request, (two.write as WriteState.Saving).request)
        assertEquals(listOf(TodoChange.Create(first.copy(createdAt = createdAt)), TodoChange.Create(second.copy(createdAt = createdAt))), two.pendingChanges)
        val next = reduce(two, saveSucceeded(request.id, one.items))
        val latest = (next.write as WriteState.Saving).request
        assertEquals(two.items, next.items)
        assertEquals(listOf(TodoChange.Create(second.copy(createdAt = createdAt))), latest.changes)
        assertEquals(latest.changes, next.pendingChanges)
        assertTrue(latest.id > request.id)
        assertSame(next, reduce(next, TaskAction.NotifySaveFailed(request.id)))
        assertSame(next, reduce(next, saveSucceeded(request.id, one.items)))
        val saved = reduce(next, saveSucceeded(latest.id, two.items))
        assertEquals(WriteState.Idle, saved.write)
        assertEquals(two.items, saved.items)
        assertTrue(saved.pendingChanges.isEmpty())
    }

    @Test
    fun `write failure retains newer changes and retry saves the latest revision`() {
        val one = reduce(loadedState(), TaskAction.CreateTask(first, createdAt))
        val request = (one.write as WriteState.Saving).request
        val two = reduce(one, TaskAction.CreateTask(second, createdAt))
        val failed = reduce(two, TaskAction.NotifySaveFailed(request.id))
        assertEquals(WriteState.Failed(request.id), failed.write)
        assertEquals(two.items, failed.items)
        val edited = reduce(failed, TaskAction.ToggleTaskCompleted(first.uid))
        assertEquals(failed.write, edited.write)
        assertSame(edited, reduce(edited, TaskAction.Refresh))
        val retry = reduce(edited, TaskAction.RetrySave)
        val latest = (retry.write as WriteState.Saving).request
        assertTrue(latest.id > request.id)
        assertEquals(listOf(TodoChange.Create(first.copy(createdAt = createdAt)), TodoChange.Create(second.copy(createdAt = createdAt)), TodoChange.SetCompleted(first.uid, true)), latest.changes)
        assertEquals(edited.pendingChanges, latest.changes)
        val saved = reduce(retry, saveSucceeded(latest.id, edited.items))
        assertEquals(WriteState.Idle, saved.write)
        assertEquals(edited.items, saved.items)
        assertTrue(saved.pendingChanges.isEmpty())
    }

    @Test
    fun `stale load success and error are ignored before and after newest response`() {
        val firstLoad = reduce(initial, TaskAction.Refresh)
        val firstId = checkNotNull(firstLoad.load.pendingRequest).id
        val secondLoad = reduce(firstLoad, TaskAction.Refresh)
        val secondId = checkNotNull(secondLoad.load.pendingRequest).id
        assertSame(secondLoad, reduce(secondLoad, loadSucceeded(firstId, emptyList())))
        assertSame(secondLoad, reduce(secondLoad, TaskAction.NotifyLoadFailed(firstId)))
        val latest = reduce(secondLoad, loadSucceeded(secondId, listOf(second)))
        assertEquals(listOf(second), latest.items)
        assertSame(latest, reduce(latest, loadSucceeded(firstId, listOf(first))))
        assertSame(latest, reduce(latest, TaskAction.NotifyLoadFailed(firstId)))
    }

    @Test
    fun `refresh failure retains the list and retry starts a new operation`() {
        val refreshing = reduce(initial, TaskAction.Refresh)
        val id = checkNotNull(refreshing.load.pendingRequest).id
        val failed = reduce(refreshing, TaskAction.NotifyLoadFailed(id))
        assertEquals(initial.items, failed.items)
        assertEquals(LoadState.RefreshFailed(id), failed.load)
        val retry = reduce(failed, TaskAction.RetryLoad)
        assertTrue(checkNotNull(retry.load.pendingRequest).id > id)
    }

    @Test
    fun `matching read cannot overwrite local changes even after they have been saved`() {
        val loading = reduce(initial, TaskAction.Refresh)
        val readId = checkNotNull(loading.load.pendingRequest).id
        val changed = reduce(loading, TaskAction.DeleteTask(first.uid))
        val write = (changed.write as WriteState.Saving).request
        val saved = reduce(changed, saveSucceeded(write.id, changed.items))
        val result = reduce(saved, loadSucceeded(readId, initial.items))
        assertEquals(saved.items, result.items)
        assertEquals(LoadState.Ready, result.load)
        assertEquals(result, reduce(saved, TaskAction.NotifyLoadFailed(readId)))
    }

    @Test
    fun `delayed repository emission cannot replace newer confirmed data`() {
        val changed = reduce(initial, TaskAction.DeleteTask(first.uid))
        val request = (changed.write as WriteState.Saving).request
        val saved = reduce(changed, saveSucceeded(request.id, changed.items))
        val stale = TaskAction.NotifyRepositorySnapshot(checkNotNull(initial.confirmed))
        assertSame(saved, reduce(saved, stale))
    }

    @Test
    fun `repository emission during a local write protects pending edits and latest confirmation`() {
        val changed = reduce(initial, TaskAction.DeleteTask(first.uid))
        val request = (changed.write as WriteState.Saving).request
        val newest = RepositorySnapshot(request.id + 1, emptyList<TodoItem>().immutableSnapshot())
        val observed = reduce(changed, TaskAction.NotifyRepositorySnapshot(newest))
        assertEquals(changed.items, observed.items)
        val saved = reduce(observed, saveSucceeded(request.id, changed.items))
        assertEquals(WriteState.Idle, saved.write)
        assertEquals(newest.items, saved.items)
        assertEquals(newest, saved.confirmed)
    }
}
