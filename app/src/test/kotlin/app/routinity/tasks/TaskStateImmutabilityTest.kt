package app.routinity.tasks

import app.routinity.model.TodoItem
import app.routinity.data.TodoChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskStateImmutabilityTest {
    private val first = task(1)
    private val second = task(2)

    @Test
    fun `initial store state and pending save do not retain mutable input lists`() {
        val items = mutableListOf(first)
        val pending = mutableListOf<TodoChange>(TodoChange.Create(first))
        val request = SaveRequest(2, pending)
        val initial = TaskListState(items, LoadState.Ready, WriteState.Saving(request), 1, 3, pendingChanges = pending)
        val store = TaskStore(initial, ::reduce)
        val published = store.state.value

        items.clear()
        pending.clear()

        assertSame(published, store.state.value)
        assertEquals(listOf(first), published.items)
        assertEquals(listOf(TodoChange.Create(first)), (published.write as WriteState.Saving).request.changes)
        assertEquals(listOf(TodoChange.Create(first)), published.pendingChanges)
        assertEquals(1L, published.revision)
    }

    @Test
    fun `copy snapshots replacement lists and preserves the original state and request`() {
        val original = loadedState(listOf(first))
        val request = SaveRequest(2, listOf(TodoChange.Create(first)))
        val replacement = mutableListOf(second)
        val changes = mutableListOf<TodoChange>(TodoChange.Create(second))
        val copied = original.copy(items = replacement, pendingChanges = changes)
        val copiedRequest = request.copy(changes = changes)
        replacement.clear()
        changes.clear()

        assertEquals(listOf(second), copied.items)
        assertEquals(listOf(TodoChange.Create(second)), copiedRequest.changes)
        assertEquals(listOf(TodoChange.Create(second)), copied.pendingChanges)
        assertEquals(listOf(first), original.items)
        assertEquals(listOf(TodoChange.Create(first)), request.changes)
        assertEquals(copied, copied.copy())
        assertEquals(copiedRequest, copiedRequest.copy())
    }

    @Test
    fun `published collections reject mutation through a mutable list cast`() {
        val store = TaskStore(TaskListState(mutableListOf(first), LoadState.Ready), ::reduce)
        val items: List<TodoItem> = store.state.value.items
        val request = SaveRequest(2, mutableListOf(TodoChange.Create(first)))
        val pending: List<TodoChange> = request.changes
        val published = TaskListState(listOf(first), LoadState.Ready, WriteState.Saving(request), 1, 3,
            pendingChanges = pending).pendingChanges

        assertTrue(runCatching { (items as MutableList<*>).clear() }.isFailure)
        assertTrue(runCatching { (pending as MutableList<*>).clear() }.isFailure)
        assertTrue(runCatching { (published as MutableList<*>).clear() }.isFailure)
        assertEquals(listOf(first), items)
        assertEquals(listOf(TodoChange.Create(first)), request.changes)
        assertEquals(request.changes, published)
    }

    @Test
    fun `load and save result lists cannot mutate published state`() {
        val store = TaskStore(TaskListState(), ::reduce)
        val loaded = mutableListOf(first)
        val loadResult = loadSucceeded(1, loaded)
        loaded.clear()
        store.dispatch(loadResult)
        assertEquals(listOf(first), store.state.value.items)

        store.dispatch(TaskAction.CreateTask(second, createdAt))
        val request = (store.state.value.write as WriteState.Saving).request
        val expected = store.state.value.items
        val saved = expected.toMutableList()
        val saveResult = saveSucceeded(request.id, saved)
        saved.clear()
        store.dispatch(saveResult)
        assertEquals(expected, store.state.value.items)
        assertEquals(2, store.state.value.items.size)
        assertEquals(WriteState.Idle, store.state.value.write)
    }
}
