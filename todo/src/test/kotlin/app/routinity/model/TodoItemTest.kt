package app.routinity.model

import android.graphics.Color
import java.time.Instant
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE)
class TodoItemTest {
    @Test
    fun generatesUniqueIds() {
        val ids = List(50) { TodoItem(text = "Дело", importance = Importance.NORMAL).uid }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun preservesExplicitId() {
        val id = TodoId(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))
        assertEquals(id, TodoItem(id, "Дело", Importance.LOW).uid)
    }

    @Test
    fun usesDefaultsForOptionalFields() {
        val item = TodoItem(text = "Дело", importance = Importance.NORMAL)
        assertEquals(Color.WHITE, item.color.toArgb())
        assertTrue(item.color.colorSpace.isSrgb)
        assertNull(item.deadline)
        assertFalse(item.isDone)
    }

    @Test
    fun copyLeavesOriginalUnchanged() {
        val original = TodoItem(text = "Написать тест", importance = Importance.HIGH)
        val updated = original.copy(text = "Тест готов", isDone = true)
        assertEquals(original.uid, updated.uid)
        assertEquals("Тест готов", updated.text)
        assertTrue(updated.isDone)
        assertEquals("Написать тест", original.text)
        assertFalse(original.isDone)
    }

    @Test
    fun rejectsLossyDeadlines() {
        val item = TodoItem(text = "Дело", importance = Importance.NORMAL)
        assertThrows(IllegalArgumentException::class.java) {
            item.copy(deadline = Instant.ofEpochSecond(0, 1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            item.copy(deadline = Instant.MAX)
        }
    }

    @Test
    fun rejectsColorThatLosesPrecisionInArgb() {
        assertThrows(IllegalArgumentException::class.java) {
            TodoItem(text = "Дело", importance = Importance.NORMAL, color = Color.valueOf(0.5f, 0f, 0f))
        }
    }
}
