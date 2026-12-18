package app.routinity.tasks

import app.routinity.data.TodoChange
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskStoreTest {
    @Test
    fun `two checkbox presses before recomposition restore the original completion`() {
        val item = task(1)
        val store = TaskStore(loadedState(listOf(item)), ::reduce)
        // Both invocations originate from the same rendered card.
        val click = TaskAction.ToggleTaskCompleted(item.uid)
        store.dispatch(click)
        assertTrue(store.state.value.items.single().isDone)
        store.dispatch(click)
        assertEquals(item, store.state.value.items.single())
        assertEquals(2L, store.state.value.revision)
        assertEquals(listOf(TodoChange.SetCompleted(item.uid, true), TodoChange.SetCompleted(item.uid, false)), store.state.value.pendingChanges)
    }

    @Test
    fun `concurrent dispatch preserves every addition and one active write`() {
        val store = TaskStore(loadedState(), ::reduce)
        val executor = Executors.newFixedThreadPool(4)
        val start = CountDownLatch(1)
        try {
            val results = (1L..100L).map { id ->
                executor.submit {
                    start.await()
                    store.dispatch(TaskAction.CreateTask(task(id), createdAt))
                }
            }
            start.countDown()
            results.forEach { it.get(10, TimeUnit.SECONDS) }
            val state = store.state.value
            assertEquals(100, state.items.size)
            assertEquals(100, state.items.map { it.uid }.toSet().size)
            assertEquals(100L, state.revision)
            val request = (state.write as WriteState.Saving).request
            assertEquals(1, request.changes.size)
            assertEquals(100, state.pendingChanges.size)
            val first = (request.changes.single() as TodoChange.Create).item
            store.dispatch(saveSucceeded(request.id, listOf(first)))
            val next = (store.state.value.write as WriteState.Saving).request
            assertEquals(state.pendingChanges.drop(1), next.changes)
            assertEquals(state.items, store.state.value.items)
            assertEquals(99, next.changes.size)
            assertTrue(next.id > request.id)
        } finally {
            executor.shutdownNow()
        }
    }
}
