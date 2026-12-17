package app.routinity.ui.tasks

import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import app.routinity.model.Importance
import app.routinity.model.TodoItem
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE, application = android.app.Application::class)
class TaskListTest {
    private val first = TodoItem(text = "Первое", importance = Importance.LOW)
    private val second = TodoItem(text = "Второе", importance = Importance.NORMAL)
    private val createdAt = Instant.parse("2026-12-18T10:00:00.123Z")
    private val tasks = TaskListViewModel()

    @Test
    fun `creation adds one task even after repeated submission`() {
        tasks.addTask(first, createdAt)
        tasks.addTask(first, createdAt.plusSeconds(1))
        assertEquals(listOf(TaskEntry(first, createdAt)), tasks.entries)
    }

    @Test
    fun `editing replaces the matching task and retains its identifier and creation time`() {
        addInitialTasks()
        val old = tasks.entries
        val edited = first.copy(text = "Новый текст", importance = Importance.HIGH, deadline = createdAt)
        tasks.updateTask(edited)
        val expected = listOf(TaskEntry(edited, createdAt), TaskEntry(second, createdAt))
        assertEquals(expected, tasks.entries)
        assertEquals(first.uid, tasks.entries.first().item.uid)
        tasks.updateTask(TodoItem(text = "Чужое", importance = Importance.NORMAL))
        assertEquals(expected, tasks.entries)
        assertEquals(first, old.first().item)
    }

    @Test
    fun `checkbox only toggles the selected task`() {
        addInitialTasks()
        val old = tasks.entries
        tasks.toggleTask(first.uid)
        assertTrue(tasks.entries.first().item.isDone)
        assertFalse(tasks.entries.last().item.isDone)
        tasks.toggleTask(first.uid)
        assertEquals(old, tasks.entries)
    }

    @Test
    fun `deletion removes only the confirmed identifier`() {
        addInitialTasks()
        tasks.deleteTask(first.uid)
        tasks.deleteTask(first.uid)
        assertEquals(listOf(TaskEntry(second, createdAt)), tasks.entries)
    }

    @Test
    fun `activity recreation retains full list in memory without writing it into saved state`() {
        val item = first.copy(
            text = "А".repeat(600_000), color = android.graphics.Color.valueOf(0x77123456),
            deadline = createdAt, isDone = true,
        )
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val retained = ViewModelProvider(activity)[TaskListViewModel::class.java]
            retained.addTask(item, createdAt)
            retained.addTask(second, createdAt.plusSeconds(1))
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
            val recreated = ViewModelProvider(controller.get())[TaskListViewModel::class.java]
            assertSame(retained, recreated)
            assertEquals(listOf(TaskEntry(item, createdAt), TaskEntry(second, createdAt.plusSeconds(1))), recreated.entries)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun addInitialTasks() {
        tasks.addTask(first, createdAt)
        tasks.addTask(second, createdAt)
    }
}
