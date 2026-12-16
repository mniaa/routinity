package app.routinity.model

import android.graphics.Color
import java.time.Instant
import java.util.UUID

data class TodoItem(
    val uid: TodoId = TodoId(UUID.randomUUID()),
    val text: String,
    val importance: Importance,
    val color: Color = Color.valueOf(Color.WHITE),
    val deadline: Instant? = null,
    val isDone: Boolean = false,
) {
    init {
        require(color.colorSpace.isSrgb && color == Color.valueOf(color.toArgb())) {
            "Color must be exactly representable as 8-bit sRGB ARGB."
        }
        if (deadline != null) {
            require(deadline.nano % 1_000_000 == 0) {
                "Deadline must have millisecond precision."
            }
            try {
                deadline.toEpochMilli()
            } catch (error: ArithmeticException) {
                throw IllegalArgumentException("Deadline is outside the epoch-millisecond range.", error)
            }
        }
    }

    companion object
}
