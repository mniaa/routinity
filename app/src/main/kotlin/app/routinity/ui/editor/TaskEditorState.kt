package app.routinity.ui.editor

import android.graphics.Color
import androidx.compose.runtime.saveable.mapSaver
import app.routinity.model.Importance
import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

internal data class TaskDraft(
    val uid: TodoId,
    val text: String = "",
    val importance: Importance = Importance.NORMAL,
    val argb: Int = 0xFFFFFFFF.toInt(),
    val deadlineMillis: Long? = null,
    val hasTime: Boolean = false,
    val isDone: Boolean = false,
) {
    fun toTodoItem(): TodoItem = TodoItem(
        uid = uid,
        text = text,
        importance = importance,
        color = Color.valueOf(argb),
        deadline = deadlineMillis?.let(Instant::ofEpochMilli),
        isDone = isDone,
    )

    fun selectDate(date: LocalDate, zone: ZoneId): DeadlineSelection {
        val previous = localDeadline(zone).takeIf { hasTime }
        return resolveDeadline(date, previous?.toLocalTime(), zone, previous)
    }

    fun selectTime(time: LocalTime, zone: ZoneId): DeadlineSelection? {
        val previous = localDeadline(zone) ?: return null
        return resolveDeadline(previous.toLocalDate(), time, zone, previous.takeIf { hasTime })
    }

    fun withDeadline(selection: DeadlineSelection.Valid) =
        copy(deadlineMillis = selection.instant.toEpochMilli(), hasTime = selection.hasTime)

    fun localDeadline(zone: ZoneId) = deadlineMillis?.let { Instant.ofEpochMilli(it).atZone(zone) }

    companion object {
        fun create(item: TodoItem?, zone: ZoneId): TaskDraft {
            if (item == null) return TaskDraft(TodoId(UUID.randomUUID()))
            val deadline = item.deadline?.toEpochMilli()
            val date = item.deadline?.atZone(zone)?.toLocalDate()
            return TaskDraft(
                uid = item.uid,
                text = item.text,
                importance = item.importance,
                argb = item.color.toArgb(),
                deadlineMillis = deadline,
                hasTime = date != null && item.deadline !=
                    (resolveDeadline(date, null, zone) as? DeadlineSelection.Valid)?.instant,
                isDone = item.isDone,
            )
        }
    }
}

internal enum class DeadlineDialog { DATE, TIME }

internal data class EditorState(
    val draft: TaskDraft,
    val confirmedColor: HsvColor? = null,
    val confirmedArgb: Int? = null,
    val isCustomSelected: Boolean = false,
    val pickerColor: HsvColor? = null,
    val deadlineDialog: DeadlineDialog? = null,
) {
    fun selectPreset(argb: Int) = copy(draft = draft.copy(argb = argb), isCustomSelected = false)

    private fun pickerStartColor() = confirmedColor ?: HsvColor.fromArgb(draft.argb)

    fun openPicker() = copy(pickerColor = pickerStartColor())

    fun selectCustom(): EditorState {
        val argb = confirmedArgb ?: return openPicker()
        return copy(draft = draft.copy(argb = argb), isCustomSelected = true)
    }

    fun confirmPicker(): EditorState {
        val color = pickerColor ?: return this
        val argb = if (color == pickerStartColor()) confirmedArgb ?: draft.argb else color.toArgb()
        return copy(confirmedColor = color, confirmedArgb = argb, pickerColor = null).selectCustom()
    }

    fun cancelPicker() = copy(pickerColor = null)

    companion object {
        fun create(item: TodoItem?, zone: ZoneId): EditorState {
            val draft = TaskDraft.create(item, zone)
            if (taskColors.any { (color, _) -> color == draft.argb }) return EditorState(draft)
            return EditorState(draft, HsvColor.fromArgb(draft.argb), draft.argb, isCustomSelected = true)
        }

        fun saver(itemId: TodoId?, creationSessionId: String) = mapSaver(
            save = { state ->
                mapOf(
                    "owner" to draftOwner(itemId, creationSessionId),
                    "uid" to state.draft.uid.value.toString(),
                    "text" to state.draft.text,
                    "importance" to state.draft.importance.name,
                    "argb" to state.draft.argb,
                    "deadline" to state.draft.deadlineMillis,
                    "hasTime" to state.draft.hasTime,
                    "done" to state.draft.isDone,
                    "confirmed" to state.confirmedColor?.components(),
                    "confirmedArgb" to state.confirmedArgb,
                    "customSelected" to state.isCustomSelected,
                    "picker" to state.pickerColor?.components(),
                    "deadlineDialog" to state.deadlineDialog?.name,
                )
            },
            restore = { fields ->
                if (fields["owner"] != draftOwner(itemId, creationSessionId)) return@mapSaver null
                val uid = TodoId(UUID.fromString(fields.getValue("uid") as String))
                if (itemId != null && itemId != uid) return@mapSaver null
                EditorState(
                    draft = TaskDraft(
                        uid = uid,
                        text = fields.getValue("text") as String,
                        importance = Importance.valueOf(fields.getValue("importance") as String),
                        argb = fields.getValue("argb") as Int,
                        deadlineMillis = fields["deadline"] as Long?,
                        hasTime = fields.getValue("hasTime") as Boolean,
                        isDone = fields.getValue("done") as Boolean,
                    ),
                    confirmedColor = (fields["confirmed"] as FloatArray?)?.toHsv(),
                    confirmedArgb = fields["confirmedArgb"] as Int?,
                    isCustomSelected = fields.getValue("customSelected") as Boolean,
                    pickerColor = (fields["picker"] as FloatArray?)?.toHsv(),
                    deadlineDialog = (fields["deadlineDialog"] as String?)?.let(DeadlineDialog::valueOf),
                )
            },
        )
    }
}

private fun draftOwner(itemId: TodoId?, creationSessionId: String): String =
    if (itemId == null) "new:$creationSessionId" else "item:${itemId.value}"

private fun HsvColor.components() = floatArrayOf(hue, saturation, value, alpha.toFloat())

private fun FloatArray.toHsv() = HsvColor(this[0], this[1], this[2], this[3].toInt())
