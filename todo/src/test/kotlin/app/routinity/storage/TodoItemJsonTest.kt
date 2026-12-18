package app.routinity.storage

import android.graphics.Color
import app.routinity.model.Importance
import app.routinity.model.TodoItem
import java.time.Instant
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE)
class TodoItemJsonTest {
    private val item = TodoItem(text = "Читать «Котлин»", importance = Importance.NORMAL)

    @Test
    fun roundTripsAllFieldsThroughJsonText() {
        val complete = item.copy(
            importance = Importance.HIGH,
            color = Color.valueOf(0x01234567),
            deadline = Instant.parse("2030-01-02T03:04:05.678Z"),
            isDone = true,
            createdAt = Instant.parse("2026-12-18T10:00:00.123Z"),
        )
        val json = JSONObject(complete.json.toString())
        assertEquals("#01234567", json.opt("color"))
        assertEquals(complete.deadline?.toEpochMilli(), json.opt("deadline"))
        assertEquals(true, json.opt("isDone"))
        assertEquals(complete.createdAt?.toEpochMilli(), json.opt("createdAt"))
        assertEquals(complete, TodoItem.parse(json))
    }

    @Test
    fun omitsDefaultsAndRestoresMissingFields() {
        val json = item.json
        assertFalse(json.has("color"))
        assertFalse(json.has("importance"))
        assertFalse(json.has("deadline"))
        assertFalse(json.has("createdAt"))
        json.remove("isDone")
        assertEquals(item, TodoItem.parse(json))
    }

    @Test
    fun roundTripsEveryImportance() {
        for (importance in Importance.entries) {
            val original = item.copy(importance = importance)
            assertEquals(original, TodoItem.parse(JSONObject(original.json.toString())))
        }
    }

    @Test
    fun acceptsFullSignedMillisecondRange() {
        for (millis in listOf(Long.MIN_VALUE, -1L, 0L, Long.MAX_VALUE)) {
            val original = item.copy(deadline = Instant.ofEpochMilli(millis))
            assertEquals(original, TodoItem.parse(JSONObject(original.json.toString())))
        }
    }

    @Test
    fun rejectsMissingOrInvalidUid() {
        val missing = item.json.apply { remove("uid") }
        assertNull(TodoItem.parse(missing))
        rejects("uid", "not-a-uuid", "1-1-1-1-1", 42, JSONObject.NULL)
    }

    @Test
    fun rejectsMissingOrNonStringText() {
        val missing = item.json.apply { remove("text") }
        assertNull(TodoItem.parse(missing))
        rejects("text", 7, true, JSONObject(), JSONObject.NULL)
    }

    @Test
    fun rejectsInvalidImportance() {
        rejects("importance", "URGENT", "normal", 1, JSONObject.NULL)
    }

    @Test
    fun rejectsInvalidColor() {
        rejects("color", "#123456", "#GG123456", "white", false, JSONObject.NULL)
    }

    @Test
    fun rejectsInvalidDeadline() {
        rejects("deadline", "1000", 1.0, 1.5, true, JSONObject())
        val overflow = JSONObject(item.json.toString().dropLast(1) + ",\"deadline\":9223372036854775808}")
        assertNull(TodoItem.parse(overflow))
    }

    @Test
    fun acceptsExplicitNullDeadline() {
        assertEquals(item, TodoItem.parse(item.json.put("deadline", JSONObject.NULL)))
    }

    @Test
    fun validatesOptionalCreationTime() {
        assertEquals(item, TodoItem.parse(item.json.put("createdAt", JSONObject.NULL)))
        rejects("createdAt", "1000", 1.0, true, JSONObject())
    }

    @Test
    fun rejectsNonBooleanIsDone() {
        rejects("isDone", "false", 1, JSONObject.NULL)
    }

    private fun rejects(field: String, vararg invalidValues: Any) {
        for (value in invalidValues) {
            assertNull("$field accepted $value", TodoItem.parse(item.json.put(field, value)))
        }
    }
}
