package app.routinity.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.routinity.R

internal val taskColors = listOf(
    0xFFFFFFFF.toInt() to R.string.color_white,
    0xFFC4B5FD.toInt() to R.string.color_lavender,
    0xFF8B5CF6.toInt() to R.string.color_violet,
    0xFF5B8CFF.toInt() to R.string.color_blue,
    0xFF6EC7FF.toInt() to R.string.color_cyan,
    0xFFF29AC0.toInt() to R.string.color_rose,
)

private val rainbowStops = listOf(
    Color(0xFFFF80B5), Color(0xFFFFDB7F), Color(0xFF6BE3E2), Color(0xFF897AFF), Color(0xFFFF80B5),
)

@Composable
internal fun ColorSelector(
    selectedArgb: Int,
    customArgb: Int?,
    isCustomSelected: Boolean,
    onPreset: (Int) -> Unit,
    onCustom: () -> Unit,
    onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.task_color), muted = muted)
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            taskColors.forEach { (argb, label) ->
                ColorSwatch(
                    Color(argb), stringResource(label), !isCustomSelected && argb == selectedArgb, { onPreset(argb) },
                    muted = muted,
                )
            }
            ColorSwatch(
                color = customArgb?.let { Color(it) },
                label = stringResource(R.string.color_custom),
                selected = isCustomSelected,
                onClick = onCustom,
                onLongClick = onOpenPicker,
                muted = muted,
            )
        }
        Text(stringResource(R.string.color_editor_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ColorSwatch(
    color: Color?,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    muted: Boolean = false,
) {
    val shape = RoundedCornerShape(8.dp)
    val scheme = MaterialTheme.colorScheme
    val outline = when {
        !selected -> scheme.outlineVariant
        muted -> scheme.onSurfaceVariant
        else -> scheme.primary
    }
    val dimAmount = if (muted) 0.4f else 0f
    val fill = color?.let { lerp(it.compositeOver(scheme.surface), scheme.surface, dimAmount) }
    val brush = fill?.let(::SolidColor) ?: Brush.sweepGradient(rainbowStops.map { lerp(it, scheme.surface, dimAmount) })
    Box(
        modifier = modifier.size(48.dp)
            .combinedClickable(
                role = Role.Button, onClick = onClick, onLongClick = onLongClick,
                onLongClickLabel = stringResource(R.string.color_open_palette),
            )
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).border(1.dp, outline, shape), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(32.dp)
                    .background(brush, shape)
                    .border(1.dp, Color.Black, shape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected && fill != null) {
                    EditorIcon(R.drawable.task_check, 18.dp, tint = contrastInk(fill))
                }
            }
        }
    }
}

internal fun contrastInk(background: Color): Color =
    if (background.luminance() > 0.179f) Color.Black else Color.White
