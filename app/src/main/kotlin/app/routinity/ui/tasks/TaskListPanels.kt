package app.routinity.ui.tasks

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.routinity.R
import app.routinity.model.TodoItem
import app.routinity.ui.editor.EditorIcon
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

internal val tasksGradient = Brush.linearGradient(listOf(Color(0xFF7450E8), Color(0xFF4A5AE8)))

// Convert the Figma export's opaque #0B0A1F matte to black, the neutral color for Screen blending.
private val orbitMatteFilter = run {
    val red = 255f / (255 - 11)
    val green = 255f / (255 - 10)
    val blue = 255f / (255 - 31)
    ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        red, 0f, 0f, 0f, -11 * red,
        0f, green, 0f, 0f, -10 * green,
        0f, 0f, blue, 0f, -31 * blue,
        0f, 0f, 0f, 1f, 0f,
    )))
}

@Composable
internal fun EmptyTasks(onAdd: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().padding(top = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Image(
            painterResource(R.drawable.empty_orbit),
            contentDescription = null,
            modifier = Modifier.size(240.dp).graphicsLayer { blendMode = BlendMode.Screen },
            colorFilter = orbitMatteFilter,
        )
        Text(stringResource(R.string.tasks_empty_title), style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center)
        Text(stringResource(R.string.tasks_empty_body), style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Box(Modifier.padding(top = 10.dp)) {
            Row(
                modifier = Modifier.heightIn(min = 50.dp).shadow(8.dp, shape)
                    .clip(shape).background(tasksGradient)
                    .clickable(role = Role.Button, onClick = onAdd)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EditorIcon(R.drawable.list_plus, 20.dp, tint = Color.White)
                Text(stringResource(R.string.tasks_add), color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun TaskProgress(items: List<TodoItem>, zone: ZoneId, modifier: Modifier = Modifier) {
    val done = items.count { it.isDone }
    val todayDeadlines by produceState(upcomingDeadlinesToday(items, Instant.now(), zone), items, zone) {
        while (true) {
            val now = Instant.now()
            val upcoming = upcomingDeadlinesToday(items, now, zone)
            value = upcoming
            val nextChange = upcoming.minOrNull()?.toInstant()
                ?: now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
            delay(Duration.between(now, nextChange).toMillis().coerceAtLeast(1))
        }
    }
    val closest = todayDeadlines.minOrNull()
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(taskCardShape)
            .background(Brush.linearGradient(listOf(Color(0xFF2C245C), scheme.surfaceContainer)))
            .border(1.dp, scheme.outlineVariant, taskCardShape).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            val fraction = done.toFloat() / items.size
            val track = scheme.onSurfaceVariant.copy(alpha = 0.24f)
            val arc = scheme.primary
            Canvas(Modifier.matchParentSize()) {
                val stroke = 2.dp.toPx()
                val radius = (size.minDimension - stroke) / 2f
                drawCircle(track, radius, style = Stroke(stroke))
                if (fraction > 0f) {
                    drawArc(arc, -90f, fraction * 360f, false, Offset(stroke / 2, stroke / 2),
                        Size(radius * 2, radius * 2), style = Stroke(stroke, cap = StrokeCap.Round))
                    val radians = (fraction * 2 * Math.PI - Math.PI / 2)
                    drawCircle(Color.White, 3.dp.toPx(),
                        center + Offset((cos(radians) * radius).toFloat(), (sin(radians) * radius).toFloat()))
                }
            }
            Text(stringResource(R.string.tasks_progress_fraction, done, items.size), style = MaterialTheme.typography.labelLarge)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.tasks_progress, done, items.size), style = MaterialTheme.typography.titleMedium)
            Text(
                if (closest == null) stringResource(R.string.tasks_no_deadlines_today)
                else stringResource(R.string.tasks_deadlines_today, todayDeadlines.size, closest.format(taskTimeFormat)),
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            )
        }
    }
}

internal fun upcomingDeadlinesToday(items: List<TodoItem>, now: Instant, zone: ZoneId): List<ZonedDateTime> {
    val today = now.atZone(zone).toLocalDate()
    return items.filterNot(TodoItem::isDone).mapNotNull { item ->
        item.deadline?.takeIf { it.isAfter(now) }?.atZone(zone)?.takeIf { it.toLocalDate() == today }
    }
}
