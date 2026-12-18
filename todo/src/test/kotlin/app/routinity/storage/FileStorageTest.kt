package app.routinity.storage

import app.routinity.model.Importance
import app.routinity.model.TodoItem
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE)
class FileStorageTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val clock = TestClock()
    private val item = TodoItem(text = "Купить чай", importance = Importance.LOW)
    private val another = TodoItem(text = "Прочитать книгу", importance = Importance.HIGH)
    private val file get() = File(temporary.root, "todos.json")

    @Test
    fun addsAndReplacesById() {
        val storage = FileStorage(file, clock)
        storage.add(item)
        storage.add(another)
        assertEquals(listOf(item, another), storage.items)
        val updated = item.copy(isDone = true)
        storage.add(updated)
        assertEquals(listOf(updated, another), storage.items)
    }

    @Test
    fun removesByIdAndIgnoresMissingId() {
        val storage = FileStorage(file, clock)
        storage.add(item)
        storage.remove(another.uid)
        assertEquals(listOf(item), storage.items)
        storage.remove(item.uid)
        assertTrue(storage.items.isEmpty())
    }

    @Test
    fun savesAndLoadsUtf8AcrossInstances() {
        val writer = FileStorage(file, clock)
        writer.add(item)
        writer.add(another)
        writer.save()
        assertTrue(file.readText(Charsets.UTF_8).contains(item.text))
        val reader = FileStorage(file, clock)
        reader.load()
        assertEquals(listOf(item, another), reader.items)
        reader.remove(item.uid)
        reader.save()
        writer.load()
        assertEquals(listOf(another), writer.items)
    }

    @Test
    fun missingFileLoadsEmptySnapshot() {
        val storage = FileStorage(file, clock)
        storage.add(item)
        storage.load()
        assertTrue(storage.items.isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun skipsInvalidEntriesAndLoadsTheRest() {
        file.writeText(JSONArray().put(item.json).put(JSONObject()).put(5).put(another.json).toString())
        val storage = FileStorage(file, clock)
        storage.load()
        assertEquals(listOf(item, another), storage.items)
    }

    @Test
    fun loadsNeighborsOfEntriesWithInvalidNumbers() {
        val invalid = TodoItem(text = "Повреждённая задача", importance = Importance.HIGH)
        val json = invalid.json.put("isDone", true).toString()
        val cases = listOf(
            json.dropLast(1) + ""","deadline":1e309}""",
            json.dropLast(1) + ""","deadline":9223372036854775808}""",
            json.dropLast(1) + ""","deadline":1.0}""",
            json.replace(JSONObject.quote(invalid.text), "1e309"),
            json.replace(JSONObject.quote(invalid.uid.value.toString()), "1e309"),
            json.replace(JSONObject.quote(Importance.HIGH.name), "-1e309"),
            json.replace("true", "1e309"),
            json.dropLast(1) + ""","color":1e309}""",
        )

        for (invalidEntry in cases) {
            file.writeText("[${item.json},$invalidEntry,${another.json}]")
            val storage = FileStorage(file, clock)
            storage.load()
            assertEquals(invalidEntry, listOf(item, another), storage.items)
        }
    }

    @Test
    fun malformedUnicodeEscapePreservesSnapshotAndFile() {
        val storage = FileStorage(file, clock)
        storage.add(item)
        val corrupt = """[${another.json},{"text":"\uZZZZ"}]"""
        file.writeText(corrupt)

        val error = assertThrows(IOException::class.java) { storage.load() }

        assertTrue(error.cause != null)
        assertEquals(corrupt, file.readText())
        assertEquals(listOf(item), storage.items)
    }

    @Test
    fun rejectsNonstandardLiteralCasing() {
        val storage = FileStorage(file, clock)
        storage.add(item)
        val json = another.json.toString()
        val corruptFiles = listOf(
            "[${json.replace("false", "TRUE")}]",
            """[${json.dropLast(1)},"deadline":NULL}]""",
        )

        for (corrupt in corruptFiles) {
            file.writeText(corrupt)
            assertThrows(IOException::class.java) { storage.load() }
            assertEquals(corrupt, file.readText())
            assertEquals(listOf(item), storage.items)
        }
    }

    @Test
    fun corruptFilePreservesDiskAndPreviousSnapshot() {
        val storage = FileStorage(file, clock)
        storage.add(item)
        storage.save()
        for (corrupt in listOf("[{\"uid\":", "{}", "[{}]", "[] trailing text", "[] /* comment */")) {
            file.writeText(corrupt)
            assertThrows(IOException::class.java) { storage.load() }
            assertEquals(corrupt, file.readText())
            assertEquals(listOf(item), storage.items)
        }
    }

    @Test
    fun reportsIoErrorsAndPreservesExistingTarget() {
        val directory = temporary.newFolder("target")
        val existing = File(directory, "existing.txt")
        existing.writeText("содержимое")
        val storage = FileStorage(directory, clock)
        storage.add(item)
        assertThrows(IOException::class.java) { storage.load() }
        assertThrows(IOException::class.java) { storage.save() }
        assertEquals("содержимое", existing.readText())
        assertEquals(listOf(directory.name), temporary.root.list()?.toList())
    }

    @Test
    fun externalMutationsDoNotAffectStorage() {
        val storage = FileStorage(file, clock)
        storage.add(item)
        storage.add(another)
        val oldSnapshot = storage.items
        (storage.items as MutableList).clear()
        assertEquals(listOf(item, another), storage.items)
        storage.remove(item.uid)
        assertEquals(listOf(item, another), oldSnapshot)
    }

    @Test
    fun androidFactoryWritesIntoFilesDir() {
        val context = RuntimeEnvironment.getApplication()
        FileStorage.inFilesDir(context, clock).apply {
            add(item)
            save()
        }
        assertTrue(File(context.filesDir, "todos.json").isFile)
        assertFalse(File(context.cacheDir, "todos.json").exists())
        val reader = FileStorage.inFilesDir(context, clock)
        reader.load()
        assertEquals(listOf(item), reader.items)
    }

    @Test
    fun loadingDiscardsExpiredIncompleteTasksOnly() {
        val past = clock.now.minusMillis(1)
        val expired = item.copy(deadline = past)
        val done = another.copy(deadline = past, isDone = true)
        val timeless = TodoItem(text = "Без срока", importance = Importance.NORMAL)
        val future = TodoItem(text = "Будущее", importance = Importance.NORMAL, deadline = clock.now.plusMillis(1))
        file.writeText(JSONArray().put(expired.json).put(done.json).put(timeless.json).put(future.json).toString())
        val storage = FileStorage(file, clock)
        storage.load()
        assertEquals(listOf(done, timeless, future), storage.items)
    }

    @Test
    fun expiresExactlyAtDeadlineOnAccess() {
        val deadline = clock.now.plusMillis(1)
        val expiring = item.copy(deadline = deadline)
        val storage = FileStorage(file, clock)
        storage.add(expiring)
        clock.now = deadline.minusNanos(1)
        assertEquals(listOf(expiring), storage.items)
        clock.now = deadline
        assertTrue(storage.items.isEmpty())
    }

    @Test
    fun expiredTasksCannotReappearAfterSavingAndReloading() {
        val storage = FileStorage(file, clock)
        val deadline = clock.now.plusMillis(1)
        storage.add(item.copy(deadline = deadline))
        storage.add(item.copy(deadline = clock.now))
        assertTrue(storage.items.isEmpty())
        storage.add(item.copy(deadline = deadline))
        storage.save()
        clock.now = deadline
        storage.load()
        assertTrue(storage.items.isEmpty())
        storage.save()
        clock.now = deadline.minusMillis(1)
        val reader = FileStorage(file, clock)
        reader.load()
        assertTrue(reader.items.isEmpty())
        assertEquals("[]", file.readText())
    }

    @Test
    fun savePrunesTasksEvenWithoutReadingItems() {
        val storage = FileStorage(file, clock)
        val deadline = clock.now.plusMillis(1)
        storage.add(item.copy(deadline = deadline))
        clock.now = deadline
        storage.save()
        assertEquals("[]", file.readText())
    }

    @Test
    fun snapshotSaveReplacesPreviousItemsAndReturnsExactlyPersistedRecords() {
        val storage = FileStorage(file, clock)
        storage.add(item)
        storage.save()
        val expired = item.copy(deadline = clock.now)
        val completed = another.copy(deadline = clock.now, isDone = true, createdAt = clock.now)
        val desired = listOf(expired, completed)

        assertEquals(listOf(completed), storage.saveSnapshot(desired))
        assertEquals(listOf(completed), storage.items)
        assertEquals(listOf(completed), FileStorage(file, clock).loadSnapshot())
        assertEquals(listOf(expired, completed), desired)
    }

    private class TestClock : Clock() {
        var now: Instant = Instant.parse("2030-01-01T00:00:00Z")

        override fun instant(): Instant = now

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
    }
}
