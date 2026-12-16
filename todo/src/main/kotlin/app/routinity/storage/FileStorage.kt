package app.routinity.storage

import android.content.Context
import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Clock
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

class FileStorage(
    file: File,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val path = file.absoluteFile.toPath()
    private val byId = linkedMapOf<TodoId, TodoItem>()

    val items: List<TodoItem>
        @Synchronized get() {
            removeExpired(clock.instant())
            return byId.values.toList()
        }

    @Synchronized
    fun add(item: TodoItem) {
        byId[item.uid] = item
        removeExpired(clock.instant())
    }

    @Synchronized
    fun remove(uid: TodoId) {
        byId.remove(uid)
        removeExpired(clock.instant())
    }

    @Synchronized
    fun save() {
        removeExpired(clock.instant())
        val array = JSONArray()
        byId.values.forEach { array.put(it.json) }

        val temporary = Files.createTempFile(path.parent, ".routinity-", ".tmp")
        AutoCloseable { Files.deleteIfExists(temporary) }.use {
            Files.newBufferedWriter(temporary, Charsets.UTF_8).use { it.write(array.toString()) }
            Files.move(temporary, path, ATOMIC_MOVE, REPLACE_EXISTING)
        }
    }

    @Synchronized
    fun load() {
        val source = try {
            Files.newBufferedReader(path, Charsets.UTF_8)
        } catch (_: NoSuchFileException) {
            byId.clear()
            return
        }

        val loaded = linkedMapOf<TodoId, TodoItem>()
        try {
            JsonReader(source).use { reader ->
                reader.strictness = Strictness.STRICT
                if (reader.peek() != JsonToken.BEGIN_ARRAY) throw IOException("Expected a JSON array in $path.")
                reader.beginArray()
                val hasEntries = reader.hasNext()
                while (reader.hasNext()) {
                    val entry = JsonParser.parseReader(reader)
                    if (entry !is JsonObject) continue
                    val item = parseTodoItem(entry::readField) ?: continue
                    loaded[item.uid] = item
                }
                reader.endArray()
                if (reader.peek() != JsonToken.END_DOCUMENT) throw IOException("Extra data after the array in $path.")
                if (hasEntries && loaded.isEmpty()) {
                    throw IOException("The task array in $path contains no valid entries.")
                }
            }
        } catch (error: JsonParseException) {
            throw IOException("Could not read the task array from $path.", error)
        }

        val now = clock.instant()
        byId.clear()
        byId.putAll(loaded)
        removeExpired(now)
    }

    private fun removeExpired(now: Instant) {
        byId.values.removeIf { item ->
            !item.isDone && item.deadline?.let { !it.isAfter(now) } == true
        }
    }

    companion object {
        fun inFilesDir(context: Context, clock: Clock = Clock.systemUTC()): FileStorage =
            FileStorage(File(context.filesDir, "todos.json"), clock)
    }
}

private fun JsonObject.readField(name: String): Any? {
    val element = get(name) ?: return null
    if (element.isJsonNull) return JSONObject.NULL
    if (!element.isJsonPrimitive) return element

    val value = element.asJsonPrimitive
    return when {
        value.isString -> value.asString
        value.isBoolean -> value.asBoolean
        // Keep invalid numbers present so the task parser can reject the record.
        else -> value.asString.toLongOrNull() ?: element
    }
}
