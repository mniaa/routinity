package app.routinity.ui.tasks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.routinity.R
import app.routinity.ui.editor.EditorIcon
import kotlin.math.roundToInt

internal enum class Reveal { Closed, Open }

@OptIn(ExperimentalFoundationApi::class)
internal suspend fun AnchoredDraggableState<Reveal>.closeAfterDeleteDialog(confirmationVisible: Boolean) {
    if (!confirmationVisible && settledValue == Reveal.Open) animateTo(Reveal.Closed)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SwipeTask(confirmationVisible: Boolean, onDelete: () -> Unit, content: @Composable () -> Unit) {
    val width = 112.dp
    val gap = 8.dp
    val offset = with(LocalDensity.current) { width.toPx() }
    val anchors = remember(offset) { DraggableAnchors { Reveal.Closed at 0f; Reveal.Open at -offset } }
    val state = remember { AnchoredDraggableState(Reveal.Closed, anchors) }
    SideEffect { state.updateAnchors(anchors) }
    LaunchedEffect(confirmationVisible) { state.closeAfterDeleteDialog(confirmationVisible) }
    val label = stringResource(R.string.task_delete)
    Box(
        Modifier.fillMaxWidth().clip(taskCardShape)
            .anchoredDraggable(state, reverseDirection = false, orientation = Orientation.Horizontal)
            .semantics { customActions = listOf(CustomAccessibilityAction(label) { onDelete(); true }) },
    ) {
        Box(
            Modifier.matchParentSize().drawWithContent {
                clipRect(left = (size.width + state.requireOffset() + gap.toPx()).coerceIn(0f, size.width)) {
                    this@drawWithContent.drawContent()
                }
            },
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (state.offset < 0f) {
                Column(
                    Modifier.width(width - gap).fillMaxHeight().clip(taskCardShape).background(taskDeleteRed)
                        .clickable(role = Role.Button, enabled = state.settledValue == Reveal.Open, onClick = onDelete),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EditorIcon(R.drawable.list_delete, 22.dp, tint = Color.White)
                    Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Box(Modifier.offset { IntOffset(state.requireOffset().roundToInt(), 0) }) { content() }
    }
}
