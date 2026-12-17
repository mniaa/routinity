package app.routinity.ui.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.routinity.R
import app.routinity.model.TodoItem
import java.time.ZoneId
import kotlinx.coroutines.launch

@Composable
internal fun TaskEditorDemo(modifier: Modifier = Modifier) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val message = stringResource(R.string.task_confirmed)
    val bottomInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
    val saveButtonRequester = remember { BringIntoViewRequester() }
    var snackbarHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(snackbarHeight) {
        if (snackbarHeight > 0) saveButtonRequester.bringIntoView()
    }

    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        val editorInsets = if (snackbar.currentSnackbarData != null) {
            Modifier.consumeWindowInsets(bottomInsets)
        } else {
            Modifier
        }
        TaskEditorRoute(
            onSave = {
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(message)
                }
            },
            modifier = Modifier.weight(1f).then(editorInsets),
            saveButtonModifier = Modifier.bringIntoViewRequester(saveButtonRequester),
        )
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().onSizeChanged { snackbarHeight = it.height },
        ) { data ->
            Snackbar(
                snackbarData = data,
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun TaskEditorRoute(
    onSave: (TodoItem) -> Unit,
    modifier: Modifier = Modifier,
    initialItem: TodoItem? = null,
    creationSessionId: String = "default",
    saveButtonModifier: Modifier = Modifier,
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
        saveButtonModifier = saveButtonModifier,
    )

    DeadlineDialogs(
        dialog = state.deadlineDialog,
        draft = state.draft,
        zone = zone,
        onConfirm = { state = state.copy(draft = state.draft.withDeadline(it), deadlineDialog = null) },
        onDismiss = { state = state.copy(deadlineDialog = null) },
    )

    state.pickerColor?.let { color ->
        ColorPickerDialog(
            color = color,
            onColorChange = { state = state.copy(pickerColor = it) },
            onConfirm = { state = state.confirmPicker() },
            onCancel = { state = state.cancelPicker() },
        )
    }
}
