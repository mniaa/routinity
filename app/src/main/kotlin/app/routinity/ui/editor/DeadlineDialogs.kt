package app.routinity.ui.editor

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.routinity.R
import app.routinity.ui.DeferSnackbarForDialog
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeadlineDialogs(
    dialog: DeadlineDialog?,
    draft: TaskDraft,
    zone: ZoneId,
    onConfirm: (DeadlineSelection.Valid) -> Unit,
    onDismiss: () -> Unit,
) {
    val deadline = draft.localDeadline(zone)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (dialog != null) DeferSnackbarForDialog()
    when (dialog) {
        null -> Unit
        DeadlineDialog.DATE -> {
            val currentDate = deadline?.toLocalDate()?.takeIf { it.year in DatePickerDefaults.YearRange }
            val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
            val compact = windowHeight < 540.dp
            val state = rememberDatePickerState(
                initialSelectedDateMillis = currentDate?.let(::datePickerMillis),
                initialDisplayMode = if (compact && !landscape) DisplayMode.Input else DisplayMode.Picker,
            )
            val selection = state.selectedDateMillis?.let { draft.selectDate(dateFromPicker(it), zone) }
            val valid = selection as? DeadlineSelection.Valid
            val dateContent: @Composable () -> Unit = {
                DeadlineSelectionMessage(selection, forDate = true, modifier = Modifier.padding(horizontal = 24.dp))
                DatePicker(
                    state = state,
                    title = { Text(stringResource(R.string.date_dialog_title), Modifier.padding(start = 24.dp, top = 16.dp)) },
                )
            }
            if (landscape) {
                LandscapeDeadlineDialog(onDismiss, valid != null, { valid?.let(onConfirm) }) { dateContent() }
            } else {
                DatePickerDialog(
                    onDismissRequest = onDismiss,
                    confirmButton = {
                        TextButton(
                            onClick = { valid?.let(onConfirm) },
                            enabled = valid != null,
                        ) { Text(stringResource(R.string.action_done)) }
                    },
                    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
                ) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        dateContent()
                    }
                }
            }
        }
        DeadlineDialog.TIME -> {
            val context = LocalContext.current
            val time = deadline?.toLocalTime() ?: LocalTime.NOON
            val state = rememberTimePickerState(time.hour, time.minute, android.text.format.DateFormat.is24HourFormat(context))
            val selectedTime = LocalTime.of(state.hour, state.minute)
            val selection = draft.selectTime(selectedTime, zone)
            val valid = selection as? DeadlineSelection.Valid
            val timeContent: @Composable (TimePickerLayoutType) -> Unit = { layout ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.time_dialog_title), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.Start).padding(start = 8.dp, bottom = 16.dp))
                    DeadlineSelectionMessage(selection, forDate = false, modifier = Modifier.padding(horizontal = 8.dp))
                    TimePicker(state, layoutType = layout)
                }
            }
            if (landscape) {
                LandscapeDeadlineDialog(onDismiss, valid != null, { valid?.let(onConfirm) }, wide = true) {
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
                        timeContent(if (maxWidth >= 520.dp) TimePickerLayoutType.Horizontal else TimePickerLayoutType.Vertical)
                    }
                }
            } else {
                Dialog(
                    onDismissRequest = onDismiss,
                    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
                ) {
                    Box(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier.widthIn(max = 368.dp).fillMaxWidth(),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                timeContent(TimePickerLayoutType.Vertical)
                                Row(Modifier.align(Alignment.End)) {
                                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                                    TextButton(onClick = { valid?.let(onConfirm) }, enabled = valid != null) {
                                        Text(stringResource(R.string.action_done))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LandscapeDeadlineDialog(
    onDismiss: () -> Unit,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    wide: Boolean = false,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.widthIn(max = if (wide) 620.dp else 368.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column {
                    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        content()
                    }
                    Row(Modifier.align(Alignment.End).padding(horizontal = 8.dp)) {
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                        TextButton(onClick = onConfirm, enabled = confirmEnabled) {
                            Text(stringResource(R.string.action_done))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeadlineSelectionMessage(
    selection: DeadlineSelection?,
    forDate: Boolean,
    modifier: Modifier = Modifier,
) {
    val message = when (selection) {
        null -> return
        DeadlineSelection.Invalid.SKIPPED_DATE -> stringResource(R.string.deadline_skipped_date)
        DeadlineSelection.Invalid.TIME_GAP -> stringResource(
            if (forDate) R.string.deadline_date_time_gap else R.string.deadline_time_gap,
        )
        DeadlineSelection.Invalid.OUT_OF_RANGE -> stringResource(R.string.deadline_out_of_range)
        is DeadlineSelection.Valid -> {
            val offset = selection.overlapOffset ?: return
            val label = if (offset.id == "Z") "+00:00" else offset.id
            stringResource(
                if (selection.keepsExistingTime) R.string.deadline_overlap_kept else R.string.deadline_overlap_first,
                label,
            )
        }
    }
    Text(
        message,
        modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (selection is DeadlineSelection.Invalid) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
    )
}
