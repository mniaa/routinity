package app.routinity.model

import android.graphics.Color
import java.time.Instant
import java.util.UUID

data class TodoItem(
    val uid: TodoId = TodoId(UUID.randomUUID()),
    val text: String,
    val importance: Importance,
    val argb: Int = -1,
    val deadline: Instant? = null,
    val isDone: Boolean = false,
    val createdAt: Instant? = null,
) {
    // Keep the Android color boundary compatible with the original model.
    constructor(
        uid: TodoId = TodoId(UUID.randomUUID()),
        text: String,
        importance: Importance,
        color: Color,
        deadline: Instant? = null,
        isDone: Boolean = false,
        createdAt: Instant? = null,
    ) : this(uid, text, importance, color.exactArgb(), deadline, isDone, createdAt)

    val color: Color get() = Color.valueOf(argb)

    fun copy(
        uid: TodoId = this.uid,
        text: String = this.text,
        importance: Importance = this.importance,
        color: Color,
        deadline: Instant? = this.deadline,
        isDone: Boolean = this.isDone,
        createdAt: Instant? = this.createdAt,
    ): TodoItem = copy(uid, text, importance, color.exactArgb(), deadline, isDone, createdAt)

    init {
        requireMillisecondPrecision(deadline)
        requireMillisecondPrecision(createdAt)
    }

    companion object
}

private fun Color.exactArgb(): Int = toArgb().also {
    require(colorSpace.isSrgb && this == Color.valueOf(it)) {
        "Color must be exactly representable as 8-bit sRGB ARGB."
    }
}

private fun requireMillisecondPrecision(value: Instant?) {
    if (value == null) return
    require(value.nano % 1_000_000 == 0) { "Instant must have millisecond precision." }
    try {
        value.toEpochMilli()
    } catch (error: ArithmeticException) {
        throw IllegalArgumentException("Instant is outside the epoch-millisecond range.", error)
    }
}
