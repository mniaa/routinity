package app.routinity.tasks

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

internal fun loadedState(items: List<TodoItem> = emptyList()): TaskListState =
    reduce(TaskListState(), TaskAction.NotifyLoadSucceeded(1, items))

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
        assertEquals(listOf(first), reduce(retry, TaskAction.NotifyLoadSucceeded(request.id, listOf(first))).items)
    }

    @Test
    fun `write succeeds only after matching result and adopts saved snapshot`() {
        val added = reduce(initial, TaskAction.DeleteTask(first.uid))
        val request = (added.write as WriteState.Saving).request
        assertEquals(added.items, request.items)
        assertSame(added, reduce(added, TaskAction.NotifySaveSucceeded(request.id + 1, emptyList())))
        val saved = reduce(added, TaskAction.NotifySaveSucceeded(request.id, emptyList()))
        assertEquals(WriteState.Idle, saved.write)
        assertTrue(saved.items.isEmpty())
    }

    @Test
    fun `older write success schedules the latest snapshot and ignores duplicate results`() {
        val one = reduce(loadedState(), TaskAction.CreateTask(first, createdAt))
        val request = (one.write as WriteState.Saving).request
        val two = reduce(one, TaskAction.CreateTask(second, createdAt))
        assertEquals(request, (two.write as WriteState.Saving).request)
        val next = reduce(two, TaskAction.NotifySaveSucceeded(request.id, request.items))
        val latest = (next.write as WriteState.Saving).request
        assertEquals(two.items, next.items)
        assertEquals(two.items, latest.items)
        assertTrue(latest.id > request.id)
        assertSame(next, reduce(next, TaskAction.NotifySaveFailed(request.id)))
        assertSame(next, reduce(next, TaskAction.NotifySaveSucceeded(request.id, request.items)))
        assertEquals(WriteState.Idle, reduce(next, TaskAction.NotifySaveSucceeded(latest.id, latest.items)).write)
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
        assertEquals(edited.items, latest.items)
        assertEquals(WriteState.Idle, reduce(retry, TaskAction.NotifySaveSucceeded(latest.id, latest.items)).write)
    }

    @Test
    fun `stale load success and error are ignored before and after newest response`() {
        val firstLoad = reduce(initial, TaskAction.Refresh)
        val firstId = checkNotNull(firstLoad.load.pendingRequest).id
        val secondLoad = reduce(firstLoad, TaskAction.Refresh)
        val secondId = checkNotNull(secondLoad.load.pendingRequest).id
        assertSame(secondLoad, reduce(secondLoad, TaskAction.NotifyLoadSucceeded(firstId, emptyList())))
        assertSame(secondLoad, reduce(secondLoad, TaskAction.NotifyLoadFailed(firstId)))
        val latest = reduce(secondLoad, TaskAction.NotifyLoadSucceeded(secondId, listOf(second)))
        assertEquals(listOf(second), latest.items)
        assertSame(latest, reduce(latest, TaskAction.NotifyLoadSucceeded(firstId, listOf(first))))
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
        val saved = reduce(changed, TaskAction.NotifySaveSucceeded(write.id, write.items))
        val result = reduce(saved, TaskAction.NotifyLoadSucceeded(readId, initial.items))
        assertEquals(saved.items, result.items)
        assertEquals(LoadState.Ready, result.load)
        assertEquals(result, reduce(saved, TaskAction.NotifyLoadFailed(readId)))
    }
}
