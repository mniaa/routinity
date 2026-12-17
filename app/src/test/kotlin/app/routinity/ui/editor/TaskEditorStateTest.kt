package app.routinity.ui.editor

import android.graphics.Color
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import app.routinity.model.Importance
import app.routinity.model.TodoItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE, application = android.app.Application::class)
class TaskEditorStateTest {
    private val zone = ZoneId.of("Asia/Yekaterinburg")

    @Test
    fun `new draft converts to a valid TodoItem using its initial UID and ARGB`() {
        val original = TaskDraft.create(null, zone)
        assertNotEquals(original.uid, TaskDraft.create(null, zone).uid)
        assertNull(original.toTodoItem().deadline)
        assertFalse(original.toTodoItem().isDone)

        val withDate = original.withDeadline(original.selectDate(LocalDate.of(2026, 12, 21), zone) as DeadlineSelection.Valid)
        val draft = withDate.withDeadline(withDate.selectTime(LocalTime.of(18, 30), zone) as DeadlineSelection.Valid)
            .copy(text = "Проверить сборку", importance = Importance.HIGH, argb = 0xFF5B8CFF.toInt(), isDone = true)
        val result = draft.toTodoItem()
        assertEquals(original.uid, result.uid)
        assertEquals("Проверить сборку", result.text)
        assertEquals(Importance.HIGH, result.importance)
        assertEquals(0xFF5B8CFF.toInt(), result.color.toArgb())
        assertEquals(Instant.parse("2026-12-21T13:30:00Z"), result.deadline)
        assertTrue(result.isDone)
    }

    @Test
    fun `editing keeps original UID custom ARGB and deadline until their fields change`() {
        val item = TodoItem(text = "Исходный текст", importance = Importance.LOW,
            color = Color.valueOf(0x77123456), deadline = Instant.ofEpochMilli(Long.MAX_VALUE))
        val state = EditorState.create(item, zone)
        assertTrue(state.isCustomSelected)
        assertEquals(item, state.draft.toTodoItem())

        val edited = state.selectPreset(0xFFFFFFFF.toInt()).selectCustom().draft.copy(text = "Новый текст").toTodoItem()
        assertEquals(item.copy(text = "Новый текст"), edited)
        assertEquals("Исходный текст", item.text)
    }

    @Test
    fun `cancel and preset selection preserve the confirmed black HSV`() {
        val black = HsvColor(210f, 0.7f, 0f)
        val before = EditorState.create(null, zone)
        val confirmed = before.openPicker().copy(pickerColor = black).confirmPicker()
        assertEquals(0xFF000000.toInt(), confirmed.draft.argb)
        val preset = confirmed.selectPreset(0xFFFFFFFF.toInt())
        assertFalse(preset.isCustomSelected)
        val pending = preset.openPicker()
        assertEquals(black, pending.pickerColor)
        val canceled = pending.copy(pickerColor = black.copy(value = 0.6f)).cancelPicker()
        assertEquals(preset, canceled)
        assertEquals(confirmed, canceled.selectCustom())
    }

    @Test
    fun `saver restores UID draft and open picker including achromatic HSV`() {
        val before = EditorState.create(null, zone)
        val selectedDate = before.draft.selectDate(LocalDate.of(2026, 12, 21), zone) as DeadlineSelection.Valid
        val state = before.copy(draft = before.draft.withDeadline(selectedDate)
            .copy(text = "Задача", importance = Importance.LOW, isDone = true))
            .openPicker().copy(pickerColor = HsvColor(220f, 0.4f, 0f)).confirmPicker()
            .openPicker().copy(pickerColor = HsvColor(305f, 0f, 0.75f))
        assertEquals(state, restore(state))
        val withDateDialog = before.copy(deadlineDialog = DeadlineDialog.DATE)
        assertEquals(withDateDialog, restore(withDateDialog))
    }

    @Test
    fun `confirming an unchanged translucent custom color preserves exact ARGB`() {
        val initial = EditorState.create(itemWithTranslucentColor(), zone)
        val confirmed = initial.openPicker().confirmPicker()
        assertEquals(0x77123456, confirmed.draft.argb)
        assertEquals(0x77123456, confirmed.confirmedArgb)
        assertEquals(initial.confirmedColor, confirmed.confirmedColor)
    }

    @Test
    fun `changing HSV keeps the original alpha and a new custom color is opaque`() {
        val pending = EditorState.create(itemWithTranslucentColor(), zone).openPicker()
        val hsv = requireNotNull(pending.pickerColor)
        val edited = pending.copy(pickerColor = hsv.copy(hue = 120f, saturation = 1f, value = 1f)).confirmPicker()
        assertEquals(0x7700FF00, edited.draft.argb)
        assertEquals(0x77, edited.confirmedColor?.alpha)
        val fresh = EditorState.create(null, zone).openPicker().confirmPicker()
        assertEquals(255, fresh.confirmedColor?.alpha)
    }

    @Test
    fun `restoration keeps translucent picker temp HSV and cancel keeps confirmed ARGB`() {
        val item = itemWithTranslucentColor()
        val initial = EditorState.create(item, zone)
        val pending = initial.openPicker()
        val changed = pending.copy(pickerColor = requireNotNull(pending.pickerColor).copy(value = 0.25f))
        val saver = EditorState.saver(item.uid, "")
        val restored = requireNotNull(saver.restore(save(saver, changed)))
        assertEquals(changed.pickerColor, restored.pickerColor)
        assertEquals(0x77, restored.pickerColor?.alpha)
        assertEquals(initial, restored.cancelPicker())
        assertEquals(0x77123456, restored.cancelPicker().openPicker().confirmPicker().draft.argb)
    }

    @Test
    fun `restore only accepts its existing task UID or original creation session`() {
        val item = itemWithTranslucentColor()
        val other = TodoItem(text = "Другая задача", importance = Importance.NORMAL)
        val editor = EditorState.create(item, zone)
        val edited = editor.copy(draft = editor.draft.copy(text = "Черновик")).openPicker()
        val existingSaver = EditorState.saver(item.uid, "")
        val existing = save(existingSaver, edited)
        assertEquals(edited, existingSaver.restore(existing))
        assertNull(EditorState.saver(other.uid, "").restore(existing))
        assertNull(EditorState.saver(null, "new-a").restore(existing))

        val fresh = EditorState.create(null, zone)
        val newSaver = EditorState.saver(null, "new-a")
        val saved = save(newSaver, fresh)
        assertEquals(fresh.draft.uid, newSaver.restore(saved)?.draft?.uid)
        assertNull(EditorState.saver(null, "new-b").restore(saved))
        assertNull(existingSaver.restore(saved))
    }

    private fun itemWithTranslucentColor() =
        TodoItem(text = "Свой цвет", importance = Importance.NORMAL, color = Color.valueOf(0x77123456))

    private fun restore(state: EditorState): EditorState? {
        val saver = EditorState.saver(null, "default")
        return saver.restore(save(saver, state))
    }

    private fun save(saver: Saver<EditorState, Any>, state: EditorState): Any = with(saver) {
        requireNotNull(SaverScope { true }.save(state))
    }
}
