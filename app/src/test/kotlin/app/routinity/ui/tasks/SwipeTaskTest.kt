package app.routinity.ui.tasks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalFoundationApi::class)
class SwipeTaskTest {
    @Test
    fun `dismissing delete confirmation animates the affected row to closed`() = runBlocking(TestFrameClock()) {
        val anchors = DraggableAnchors {
            Reveal.Closed at 0f
            Reveal.Open at -112f
        }
        val row = AnchoredDraggableState(Reveal.Open, anchors)
        val neighbor = AnchoredDraggableState(Reveal.Open, anchors)

        row.closeAfterDeleteDialog(confirmationVisible = true)
        assertEquals(Reveal.Open, row.settledValue)
        row.closeAfterDeleteDialog(confirmationVisible = false)

        assertEquals(Reveal.Closed, row.settledValue)
        assertEquals(0f, row.requireOffset(), 0.01f)
        assertEquals(Reveal.Open, neighbor.settledValue)
    }

    private class TestFrameClock : MonotonicFrameClock {
        private var nanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            nanos += 16_000_000L
            return onFrame(nanos)
        }
    }
}
