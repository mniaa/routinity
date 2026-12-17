package app.routinity.ui.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.routinity.R
import app.routinity.model.Importance
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun TaskEditorScreen(
    draft: TaskDraft,
    editing: Boolean,
    zone: ZoneId,
    confirmedArgb: Int?,
    isCustomSelected: Boolean,
    textField: TextFieldState,
    onImportanceChange: (Importance) -> Unit,
    onDoneChange: (Boolean) -> Unit,
    onDeadlineToggle: (Boolean) -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    onPresetColor: (Int) -> Unit,
    onCustomColor: () -> Unit,
    onOpenPicker: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    saveEnabled: Boolean = true,
) {
    CosmicForm(
        footer = {
            GradientAction(
                stringResource(R.string.action_save),
                onSave,
                Modifier.fillMaxWidth(),
                enabled = saveEnabled,
            )
        },
        modifier = modifier,
        muted = draft.isDone,
    ) { viewportHeight ->
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(
                stringResource(if (editing) R.string.editor_edit else R.string.editor_new),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            TaskTextField(textField, draft.isDone, viewportHeight, Modifier.fillMaxWidth())
            ImportanceSelector(draft.importance, draft.isDone, onImportanceChange)
            DeadlineSection(
                draft.localDeadline(zone), draft.hasTime, draft.isDone,
                onDeadlineToggle, onPickDate, onPickTime,
            )
            ToggleCard(
                title = stringResource(R.string.task_done),
                subtitle = stringResource(if (draft.isDone) R.string.task_done_on else R.string.task_done_off),
                icon = R.drawable.task_done,
                checked = draft.isDone,
                muted = false,
                onChange = onDoneChange,
            )
            ColorSelector(
                draft.argb, confirmedArgb, isCustomSelected, onPresetColor, onCustomColor, onOpenPicker,
                muted = draft.isDone,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskTextField(
    state: TextFieldState,
    muted: Boolean,
    viewportHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val fieldRequester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var fieldHeight by remember { mutableIntStateOf(0) }

    // The text field follows the caret inside its own viewport. Resize moves the frame in the form.
    val minHeight = minOf(120.dp, viewportHeight)
    val maxHeight = maxOf(minHeight, viewportHeight * 0.6f)
    LaunchedEffect(focused, fieldHeight, viewportHeight) {
        if (focused && fieldHeight > 0) fieldRequester.bringIntoView()
    }

    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(22.dp)
    val fill = if (muted) listOf(Color(0xFF17162E), Color(0xFF111125))
        else listOf(Color(0xFF241953), scheme.surface)
    val colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = scheme.outlineVariant)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val label = stringResource(R.string.task_text_label)
        SectionTitle(label, muted = muted)
        CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
            BasicTextField(
                state = state,
                modifier = Modifier.fillMaxWidth().heightIn(min = minHeight, max = maxHeight)
                    .bringIntoViewRequester(fieldRequester)
                    .onFocusChanged { focused = it.isFocused }
                    .onSizeChanged { fieldHeight = it.height }
                    .clip(shape).background(Brush.linearGradient(fill))
                    .semantics { contentDescription = label },
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = if (muted) scheme.onSurfaceVariant else scheme.onSurface,
                ),
                interactionSource = interaction,
                cursorBrush = SolidColor(scheme.primary),
                decorator = { innerTextField ->
                    OutlinedTextFieldDefaults.DecorationBox(
                        value = state.text.toString(),
                        innerTextField = innerTextField,
                        enabled = true,
                        singleLine = false,
                        visualTransformation = VisualTransformation.None,
                        interactionSource = interaction,
                        placeholder = { Text(stringResource(R.string.task_text_hint)) },
                        colors = colors,
                        container = {
                            OutlinedTextFieldDefaults.Container(
                                enabled = true, isError = false, interactionSource = interaction,
                                colors = colors, shape = shape,
                            )
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun ImportanceSelector(
    selected: Importance,
    muted: Boolean,
    onSelect: (Importance) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.task_importance), muted = muted)
        val shape = RoundedCornerShape(20.dp)
        Surface(shape = shape, color = panelColor(muted)) {
            BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup().padding(4.dp)) {
                if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.2f) {
                    Column {
                        Importance.entries.forEach { option ->
                            ImportanceOption(option, selected == option, muted, { onSelect(option) }, Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    Row {
                        Importance.entries.forEach { option ->
                            ImportanceOption(option, selected == option, muted, { onSelect(option) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportanceOption(
    option: Importance,
    selected: Boolean,
    muted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (label, accent) = when (option) {
        Importance.LOW -> R.string.importance_low to Color(0xFF8FB0FF)
        Importance.NORMAL -> R.string.importance_normal to Color(0xFFC4B5FD)
        Importance.HIGH -> R.string.importance_high to Color(0xFFFF8FB8)
    }
    val shape = RoundedCornerShape(16.dp)
    val highlight = if (muted) Color(0xFF2C274C) else Color(0xFF3A296D)
    Column(
        modifier = modifier.heightIn(min = 50.dp).clip(shape)
            .background(if (selected) highlight else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(20.dp, 3.dp).background(accent.copy(alpha = if (muted) 0.65f else 1f), shape))
        Text(
            stringResource(label),
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun DeadlineSection(
    deadline: ZonedDateTime?,
    hasTime: Boolean,
    muted: Boolean,
    onToggle: (Boolean) -> Unit,
    onDate: () -> Unit,
    onTime: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val date = deadline?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val time = if (hasTime) deadline?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) else null
    val subtitle = when {
        date == null -> stringResource(R.string.deadline_missing)
        time == null -> stringResource(R.string.deadline_end_of_day)
        else -> "$date · $time"
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ToggleCard(stringResource(R.string.task_deadline), subtitle, R.drawable.task_calendar,
            deadline != null, muted, onToggle)
        if (date != null) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DeadlineAction(R.drawable.task_date, date, R.string.deadline_date_description, muted, onDate)
                DeadlineAction(
                    R.drawable.task_clock, time ?: stringResource(R.string.deadline_pick_time),
                    R.string.deadline_time_description, muted, onTime,
                )
            }
        }
    }
}

@Composable
private fun DeadlineAction(
    @DrawableRes icon: Int,
    label: String,
    description: Int,
    muted: Boolean,
    onClick: () -> Unit,
) {
    val accessibleLabel = stringResource(description, label)
    val scheme = MaterialTheme.colorScheme
    val foreground = if (muted) scheme.onSurfaceVariant else scheme.primary
    OutlinedButton(
        onClick,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = accessibleLabel },
        colors = ButtonDefaults.outlinedButtonColors(contentColor = foreground),
        border = BorderStroke(1.dp, if (muted) scheme.outlineVariant else scheme.outline),
    ) {
        EditorIcon(icon, 18.dp, tint = foreground)
        Text(label, Modifier.weight(1f, fill = false).padding(start = 8.dp, end = 4.dp))
        EditorIcon(R.drawable.task_chevron, 16.dp, tint = foreground)
    }
}

@Composable
private fun ToggleCard(
    title: String,
    subtitle: String,
    @DrawableRes icon: Int,
    checked: Boolean,
    muted: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().clip(shape).background(panelColor(muted))
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(36.dp).background(scheme.surfaceContainerHigh, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            EditorIcon(icon, 20.dp, tint = if (muted) scheme.onSurfaceVariant else scheme.primary)
        }
        Column(Modifier.weight(1f)) {
            SectionTitle(title, muted = muted)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        val colors = if (muted) {
            SwitchDefaults.colors(checkedThumbColor = scheme.onSurfaceVariant, checkedTrackColor = scheme.surfaceContainerHighest)
        } else {
            SwitchDefaults.colors()
        }
        Switch(checked = checked, onCheckedChange = null, colors = colors)
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier, muted: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Text(text, modifier, style = MaterialTheme.typography.titleMedium,
        color = if (muted) scheme.onSurfaceVariant else scheme.onSurface)
}

@Composable
private fun panelColor(muted: Boolean) = if (muted) Color(0xFF17162E) else MaterialTheme.colorScheme.surfaceContainer
