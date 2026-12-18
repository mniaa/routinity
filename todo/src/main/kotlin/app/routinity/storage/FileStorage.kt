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
import timber.log.Timber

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
        val replaced = byId.put(item.uid, item) != null
        Timber.tag(TAG).d("Task %s; count=%d", if (replaced) "replaced" else "added", byId.size)
        removeExpired(clock.instant())
    }

    @Synchronized
    fun remove(uid: TodoId) {
        val removed = byId.remove(uid) != null
        Timber.tag(TAG).d("Remove task; removed=%s, count=%d", removed, byId.size)
        removeExpired(clock.instant())
    }

    @Synchronized
    fun save() {
        removeExpired(clock.instant())
        writeTasks(byId.values.toList())
    }

    // The Store supplies the entire desired snapshot. Commit the in-memory copy only
    // after atomic disk replacement, and return exactly the records that were written.
    @Synchronized
    fun saveSnapshot(items: List<TodoItem>): List<TodoItem> {
        val snapshot = items.associateByTo(linkedMapOf(), TodoItem::uid)
        val now = clock.instant()
        snapshot.values.removeIf { it.isExpired(now) }
        val saved = snapshot.values.toList()
        writeTasks(saved)
        byId.clear()
        byId.putAll(snapshot)
        return saved
    }

    @Synchronized
    fun loadSnapshot(): List<TodoItem> {
        load()
        return items
    }

    private fun writeTasks(items: List<TodoItem>) {
        Timber.tag(TAG).d("Saving %d records", items.size)
        val array = JSONArray()
        items.forEach { array.put(it.json) }

        try {
            val temporary = Files.createTempFile(path.parent, ".routinity-", ".tmp")
            AutoCloseable { Files.deleteIfExists(temporary) }.use {
                Files.newBufferedWriter(temporary, Charsets.UTF_8).use { it.write(array.toString()) }
                Files.move(temporary, path, ATOMIC_MOVE, REPLACE_EXISTING)
            }
        } catch (error: IOException) {
            Timber.tag(TAG).e("Could not save %d records (%s)", items.size, error.javaClass.simpleName)
            throw error
        }
        Timber.tag(TAG).i("Saved %d records", items.size)
    }

    @Synchronized
    fun load() {
        Timber.tag(TAG).d("Loading records")
        val loaded = try {
            readTasks()
        } catch (error: IOException) {
            Timber.tag(TAG).e("Could not load records (%s)", error.javaClass.simpleName)
            throw error
        }

        val now = clock.instant()
        byId.clear()
        byId.putAll(loaded)
        removeExpired(now)
        Timber.tag(TAG).i("Loaded %d records; active snapshot=%d", loaded.size, byId.size)
    }

    private fun readTasks(): Map<TodoId, TodoItem> {
        val source = try {
            Files.newBufferedReader(path, Charsets.UTF_8)
        } catch (_: NoSuchFileException) {
            Timber.tag(TAG).i("Storage file is missing")
            return emptyMap()
        }
        val loaded = linkedMapOf<TodoId, TodoItem>()
        var skipped = 0
        try {
            JsonReader(source).use { reader ->
                reader.strictness = Strictness.STRICT
                if (reader.peek() != JsonToken.BEGIN_ARRAY) throw IOException("Expected a JSON array in $path.")
                reader.beginArray()
                while (reader.hasNext()) {
                    val entry = JsonParser.parseReader(reader)
                    val item = (entry as? JsonObject)?.let { parseTodoItem(it::readField) }
                    if (item == null) {
                        skipped++
                    } else {
                        loaded[item.uid] = item
                    }
                }
                reader.endArray()
                if (reader.peek() != JsonToken.END_DOCUMENT) throw IOException("Extra data after the array in $path.")
            }
        } catch (error: JsonParseException) {
            throw IOException("Could not read the task array from $path.", error)
        }

        if (skipped > 0) {
            Timber.tag(TAG).w("Skipped %d invalid records", skipped)
            if (loaded.isEmpty()) {
                throw IOException("The task array in $path contains no valid entries.")
            }
        }
        return loaded
    }

    private fun removeExpired(now: Instant) {
        val before = byId.size
        byId.values.removeIf { it.isExpired(now) }
        val removed = before - byId.size
        if (removed > 0) {
            Timber.tag(TAG).d("Removed %d expired tasks", removed)
        }
    }

    companion object {
        private const val TAG = "FileStorage"

        fun inFilesDir(context: Context, clock: Clock = Clock.systemUTC()): FileStorage =
            FileStorage(File(context.filesDir, "todos.json"), clock)
    }
}

private fun TodoItem.isExpired(now: Instant): Boolean =
    !isDone && deadline?.let { !it.isAfter(now) } == true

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
