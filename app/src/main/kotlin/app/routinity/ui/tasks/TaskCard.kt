package app.routinity.ui.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.routinity.R
import app.routinity.model.Importance
import app.routinity.model.TodoItem
import app.routinity.ui.editor.EditorIcon
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val taskCardShape = RoundedCornerShape(20.dp)
private val dateFormat = DateTimeFormatter.ofPattern("EEE, d MMMM", taskLocale)
internal val taskTimeFormat = DateTimeFormatter.ofPattern("HH:mm", taskLocale)

@Composable
internal fun TaskCard(item: TodoItem, zone: ZoneId, today: LocalDate, onOpen: () -> Unit, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val accent = Color(item.color.toArgb()).compositeOver(scheme.surfaceContainer)
    val end = if (item.isDone) scheme.surface else Color(0xFF100F29)
    val start = accent.copy(alpha = if (item.isDone) 0.06f else 0.15f).compositeOver(end)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = taskCardShape,
        color = end,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(start, end)))
                .clickable(role = Role.Button, onClick = onOpen).padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TaskCheckbox(item.isDone, accent, onToggle)
            Column(Modifier.weight(1f).padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.text, style = MaterialTheme.typography.bodyMedium,
                    color = if (item.isDone) scheme.onSurfaceVariant else scheme.onSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item.deadline?.atZone(zone)?.let { deadline ->
                        val date = deadline.toLocalDate()
                        val dateLabel = if (date == today) stringResource(R.string.task_today) else deadline.format(dateFormat)
                        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1)
                        val label = if (item.deadline == dayEnd) dateLabel
                            else stringResource(R.string.task_date_time, dateLabel, deadline.format(taskTimeFormat))
                        TaskBadge(label, scheme.onSurfaceVariant, R.drawable.task_date)
                    }
                    val (importanceLabel, importanceColor) = when (item.importance) {
                        Importance.LOW -> R.string.importance_low to Color(0xFF8FB0FF)
                        Importance.NORMAL -> R.string.importance_normal to scheme.primary
                        Importance.HIGH -> R.string.importance_high to Color(0xFFFF8FB8)
                    }
                    TaskBadge(stringResource(importanceLabel), if (item.isDone) scheme.onSurfaceVariant else importanceColor)
                }
            }
        }
    }
}

@Composable
private fun TaskCheckbox(checked: Boolean, accent: Color, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(R.string.task_done)
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(48.dp).toggleable(
            value = checked, interactionSource = interaction, indication = null,
            role = Role.Checkbox, onValueChange = { onToggle() },
        )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.matchParentSize().clip(CircleShape).indication(interaction, ripple()))
        Box(
            Modifier.size(24.dp)
                .background(if (checked) scheme.primaryContainer else Color.Transparent, CircleShape)
                .border(1.5.dp, if (checked) accent.copy(alpha = 0.45f) else accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) EditorIcon(R.drawable.task_check, 16.dp, tint = scheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun TaskBadge(label: String, tint: Color, icon: Int? = null) {
    Row(
        Modifier.background(tint.copy(alpha = 0.09f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            EditorIcon(icon, 14.dp, tint = tint)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                listOf(4, 6, 8).forEach { height ->
                    Box(Modifier.size(2.dp, height.dp).background(tint, CircleShape))
                }
            }
        }
        Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium, color = tint)
    }
}
