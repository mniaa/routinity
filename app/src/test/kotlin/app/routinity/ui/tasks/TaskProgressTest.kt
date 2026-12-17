package app.routinity.ui.tasks

import app.routinity.model.Importance
import app.routinity.model.TodoItem
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE, application = android.app.Application::class)
class TaskProgressTest {
    private val now = Instant.parse("2026-12-18T07:00:00Z")
    private val zone = ZoneId.of("Asia/Yekaterinburg")

    @Test
    fun `nearest today excludes overdue due now completed and next local day`() {
        val expected = Instant.parse("2026-12-18T09:00:00Z")
        val items = listOf(
            task("2026-12-18T11:00:00Z"), task("2026-12-18T03:00:00Z"),
            task("2026-12-18T08:00:00Z", done = true), task("2026-12-18T07:00:00Z"),
            task("2026-12-18T19:00:00Z"), task(expected.toString()), task(null),
        )
        val upcoming = upcomingDeadlinesToday(items, now, zone)
        assertEquals(2, upcoming.size)
        assertEquals(expected, upcoming.minOrNull()?.toInstant())
    }

    @Test
    fun `summary has no deadline when only past completed and future days remain`() {
        val items = listOf(
            task("2026-12-18T06:00:00Z"), task("2026-12-18T09:00:00Z", done = true),
            task("2026-12-18T19:00:00Z"),
        )
        assertTrue(upcomingDeadlinesToday(items, now, zone).isEmpty())
    }

    private fun task(deadline: String?, done: Boolean = false) =
        TodoItem(text = "Срок", importance = Importance.NORMAL, deadline = deadline?.let(Instant::parse), isDone = done)
}
