package app.routinity.tasks

import app.routinity.model.TodoItem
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
        val pending = mutableListOf(first)
        val request = SaveRequest(2, 1, pending)
        val initial = TaskListState(items, LoadState.Ready, WriteState.Saving(request), 1, 3)
        val store = TaskStore(initial, ::reduce)
        val published = store.state.value

        items.clear()
        pending.clear()

        assertSame(published, store.state.value)
        assertEquals(listOf(first), published.items)
        assertEquals(listOf(first), (published.write as WriteState.Saving).request.items)
        assertEquals(1L, published.revision)
    }

    @Test
    fun `copy snapshots replacement lists and preserves the original state and request`() {
        val original = loadedState(listOf(first))
        val request = SaveRequest(2, 1, original.items)
        val replacement = mutableListOf(second)
        val copied = original.copy(items = replacement)
        val copiedRequest = request.copy(items = replacement)
        replacement.clear()

        assertEquals(listOf(second), copied.items)
        assertEquals(listOf(second), copiedRequest.items)
        assertEquals(listOf(first), original.items)
        assertEquals(listOf(first), request.items)
        assertEquals(copied, copied.copy())
        assertEquals(copiedRequest, copiedRequest.copy())
    }

    @Test
    fun `published collections reject mutation through a mutable list cast`() {
        val store = TaskStore(TaskListState(mutableListOf(first), LoadState.Ready), ::reduce)
        val items: List<TodoItem> = store.state.value.items
        val request = SaveRequest(2, 1, mutableListOf(first))
        val pending: List<TodoItem> = request.items

        assertTrue(runCatching { (items as MutableList<*>).clear() }.isFailure)
        assertTrue(runCatching { (pending as MutableList<*>).clear() }.isFailure)
        assertEquals(listOf(first), items)
        assertEquals(listOf(first), request.items)
    }

    @Test
    fun `load and save result lists cannot mutate published state`() {
        val store = TaskStore(TaskListState(), ::reduce)
        val loaded = mutableListOf(first)
        val loadResult = TaskAction.NotifyLoadSucceeded(1, loaded)
        loaded.clear()
        store.dispatch(loadResult)
        assertEquals(listOf(first), store.state.value.items)

        store.dispatch(TaskAction.CreateTask(second, createdAt))
        val request = (store.state.value.write as WriteState.Saving).request
        val saved = request.items.toMutableList()
        val saveResult = TaskAction.NotifySaveSucceeded(request.id, saved)
        saved.clear()
        store.dispatch(saveResult)
        assertEquals(request.items, store.state.value.items)
        assertEquals(2, store.state.value.items.size)
        assertEquals(WriteState.Idle, store.state.value.write)
    }
}
