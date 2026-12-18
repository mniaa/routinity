package app.routinity.data

import app.routinity.storage.FileStorage
import app.routinity.tasks.task
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE, application = android.app.Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class FileTodoSourceTest {
    @get:Rule val temporary = TemporaryFolder()
    private val clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `CRUD uses existing JSON file and preserves legacy record fields`() = runTest {
        val file = File(temporary.root, "todos.json")
        file.writeText("""[{"uid":"00000000-0000-0000-0000-000000000001","text":"old","isDone":true,"color":"#77123456","deadline":1800000000000}]""")
        val dispatcher = StandardTestDispatcher(testScheduler)
        val source = FileTodoSource(FileStorage(file, clock), dispatcher)
        val legacy = source.load().single()
        assertEquals(task(1).uid, legacy.uid)
        assertNull(legacy.createdAt)
        assertEquals(0x77123456, legacy.argb)
        assertEquals(Instant.ofEpochMilli(1800000000000), legacy.deadline)
        assertEquals(legacy, source.getTodo(legacy.uid))
        val edited = legacy.copy(text = "edited")
        source.upsert(edited)
        source.upsert(task(2))
        assertEquals(listOf(edited, task(2)), source.load())
        source.delete(task(2).uid)
        assertNull(source.getTodo(task(2).uid))
        assertEquals(listOf(edited), source.load())
        source.save(listOf(task(3)))
        assertEquals(listOf(task(3)), FileStorage(file, clock).loadSnapshot())
    }

    @Test
    fun `concurrent upserts and deletes persist all remaining records`() = runTest {
        val file = File(temporary.root, "todos.json")
        val source = FileTodoSource(FileStorage(file, clock), Dispatchers.IO)
        (1L..40).map { id -> launch { source.upsert(task(id)) } }.forEach { it.join() }
        (1L..20).map { id -> launch { source.delete(task(id).uid) } }.forEach { it.join() }
        assertEquals((21L..40).map { task(it) }.toSet(), source.load().toSet())
        assertEquals(source.load(), FileStorage(file, clock).loadSnapshot())
    }
}
