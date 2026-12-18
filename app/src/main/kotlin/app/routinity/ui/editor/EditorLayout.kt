package app.routinity.ui.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.routinity.R

@Composable
internal fun CosmicForm(
    footer: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    pinFooter: Boolean = false,
    content: @Composable (viewportHeight: Dp) -> Unit,
) {
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box {
            Image(
                painter = painterResource(R.drawable.task_space),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = if (muted) 0.6f else 1f },
            )
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                val viewport = maxHeight
                val scroll = rememberScrollState()
                if (pinFooter) {
                    Column(
                        Modifier.fillMaxSize().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                                content(viewport)
                            }
                        }
                        Box(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) { footer() }
                    }
                } else {
                    Box(
                        Modifier.fillMaxWidth().verticalScroll(scroll),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()
                                .heightIn(min = viewport)
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            content(viewport)
                            Box(Modifier.padding(top = 24.dp)) { footer() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditorIcon(
    @DrawableRes icon: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    Icon(painterResource(icon), contentDescription = null, modifier = modifier.size(size), tint = tint)
}

@Composable
internal fun GradientAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(24.dp)
    val background = Brush.linearGradient(listOf(Color(0xFF7450E8), Color(0xFF4A5AE8)))
    Box(
        modifier.heightIn(min = 50.dp).clip(shape).background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val foreground = if (enabled) Color.White else Color.White.copy(alpha = 0.65f)
            EditorIcon(R.drawable.task_check, 18.dp, tint = foreground)
            Text(label, textAlign = TextAlign.Center, color = foreground, style = MaterialTheme.typography.labelLarge)
        }
    }
}
