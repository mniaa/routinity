package app.routinity.ui.editor

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import app.routinity.model.TodoItem
import java.time.ZoneId

@Composable
internal fun TaskEditorRoute(
    onSave: (TodoItem) -> Unit,
    modifier: Modifier = Modifier,
    initialItem: TodoItem? = null,
    creationSessionId: String = "default",
    saveEnabled: Boolean = true,
) {
    val zone = ZoneId.systemDefault()
    val focus = LocalFocusManager.current
    val itemId = initialItem?.uid
    // Callers with multiple creation sessions supply a stable ID for each session.
    val creationId = creationSessionId.takeIf { itemId == null }.orEmpty()
    val saver = remember(itemId, creationId) { EditorState.saver(itemId, creationId) }
    var state by rememberSaveable(itemId, creationId, stateSaver = saver) {
        mutableStateOf(EditorState.create(initialItem, zone))
    }
    val textField = key(itemId, creationId, state.draft.uid) {
        rememberTextFieldState(initialText = state.draft.text)
    }

    TaskEditorScreen(
        draft = state.draft,
        editing = initialItem != null,
        zone = zone,
        confirmedArgb = state.confirmedArgb,
        isCustomSelected = state.isCustomSelected,
        textField = textField,
        onImportanceChange = { state = state.copy(draft = state.draft.copy(importance = it)) },
        onDoneChange = { state = state.copy(draft = state.draft.copy(isDone = it)) },
        onDeadlineToggle = { enabled ->
            if (enabled) {
                focus.clearFocus()
                state = state.copy(deadlineDialog = DeadlineDialog.DATE)
            } else {
                state = state.copy(draft = state.draft.copy(deadlineMillis = null, hasTime = false))
            }
        },
        onPickDate = {
            focus.clearFocus()
            state = state.copy(deadlineDialog = DeadlineDialog.DATE)
        },
        onPickTime = {
            focus.clearFocus()
            state = state.copy(deadlineDialog = DeadlineDialog.TIME)
        },
        onPresetColor = { state = state.selectPreset(it) },
        onCustomColor = {
            focus.clearFocus()
            state = state.selectCustom()
        },
        onOpenPicker = {
            focus.clearFocus()
            state = state.openPicker()
        },
        onSave = {
            focus.clearFocus()
            onSave(state.draft.copy(text = textField.text.toString()).toTodoItem())
        },
        modifier = modifier,
        saveEnabled = saveEnabled,
    )

    DeadlineDialogs(
        dialog = state.deadlineDialog,
        draft = state.draft,
        zone = zone,
        onConfirm = { state = state.copy(draft = state.draft.withDeadline(it), deadlineDialog = null) },
        onDismiss = { state = state.copy(deadlineDialog = null) },
    )

    ColorPickerDialog(
        color = state.pickerColor,
        onColorChange = { if (state.pickerColor != null) state = state.copy(pickerColor = it) },
        onConfirm = { state = state.confirmPicker() },
        onCancel = { state = state.cancelPicker() },
    )
}
