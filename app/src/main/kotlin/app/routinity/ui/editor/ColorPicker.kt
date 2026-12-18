package app.routinity.ui.editor

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.routinity.R
import app.routinity.ui.DeferSnackbarForDialog
import kotlin.math.roundToInt

@Composable
internal fun ColorPickerDialog(
    color: HsvColor?,
    onColorChange: (HsvColor) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    var lastColor by remember { mutableStateOf(color) }
    SideEffect { if (color != null) lastColor = color }
    if (color == null && visibility.isIdle && !visibility.currentState) return
    val displayedColor = color ?: lastColor ?: return
    DeferSnackbarForDialog()
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        var laidOut by remember { mutableStateOf(false) }
        val open = color != null
        SideEffect {
            if (window != null && window.attributes.windowAnimations != 0) window.setWindowAnimations(0)
        }
        LaunchedEffect(open, laidOut, windowFocused) {
            if (!open) {
                visibility.targetState = false
            } else if (laidOut && windowFocused) {
                // Give the dialog a frame to show its initial state before starting Compose motion.
                withFrameNanos { }
                withFrameNanos { }
                visibility.targetState = true
            }
        }
        Box(Modifier.fillMaxSize().onGloballyPositioned { laidOut = true }) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = fadeIn(tween(320)) +
                    scaleIn(spring(dampingRatio = 0.46f, stiffness = 100f, visibilityThreshold = 0.002f), initialScale = 0.72f),
                exit = fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.88f),
            ) {
                ColorPicker(displayedColor, onColorChange, onConfirm, onCancel, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
internal fun ColorPicker(
    color: HsvColor,
    onColorChange: (HsvColor) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    CosmicForm(
        footer = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onCancel, Modifier.heightIn(min = 50.dp).weight(1f)) {
                    Text(stringResource(R.string.action_cancel))
                }
                GradientAction(stringResource(R.string.action_done), onConfirm, Modifier.weight(1f))
            }
        },
        modifier = modifier,
        pinFooter = landscape,
    ) { viewportHeight ->
        Column(verticalArrangement = Arrangement.spacedBy(if (landscape) 8.dp else 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.task_close), stringResource(R.string.action_cancel), Modifier.size(22.dp))
                }
                Text(stringResource(R.string.color_custom), style = MaterialTheme.typography.titleLarge)
            }
            ColorPreview(color)
            val paletteHeight = if (landscape) (viewportHeight * 0.42f).coerceIn(72.dp, 160.dp) else 280.dp
            ColorPalette(color, onColorChange, Modifier.fillMaxWidth().height(paletteHeight))
            BrightnessSlider(color, { onColorChange(color.copy(value = it)) })
        }
    }
}

@Composable
private fun ColorPreview(color: HsvColor, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val scheme = MaterialTheme.colorScheme
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(72.dp).background(color.toColor().compositeOver(scheme.surface), shape)
            .border(1.dp, scheme.outline, shape))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle(stringResource(R.string.color_current))
            Text(colorCode(color),
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.color_palette_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ColorPalette(color: HsvColor, onColorChange: (HsvColor) -> Unit, modifier: Modifier = Modifier) {
    val latestColor by rememberUpdatedState(color)
    val update by rememberUpdatedState(onColorChange)
    val description = stringResource(R.string.color_palette_description)
    val hex = colorCode(color)
    val hueMore = stringResource(R.string.color_hue_more)
    val hueLess = stringResource(R.string.color_hue_less)
    val saturationMore = stringResource(R.string.color_saturation_more)
    val saturationLess = stringResource(R.string.color_saturation_less)
    val shape = RoundedCornerShape(20.dp)
    val outline = MaterialTheme.colorScheme.outline
    val previewBackground = MaterialTheme.colorScheme.surface
    Box(
        modifier.border(1.dp, outline, shape).semantics {
            contentDescription = description
            stateDescription = hex
            customActions = listOf(
                CustomAccessibilityAction(hueMore) { update(latestColor.copy(hue = (latestColor.hue + 15f) % 360f)); true },
                CustomAccessibilityAction(hueLess) { update(latestColor.copy(hue = (latestColor.hue + 345f) % 360f)); true },
                CustomAccessibilityAction(saturationMore) {
                    update(latestColor.copy(saturation = (latestColor.saturation + 0.1f).coerceAtMost(1f)))
                    true
                },
                CustomAccessibilityAction(saturationLess) {
                    update(latestColor.copy(saturation = (latestColor.saturation - 0.1f).coerceAtLeast(0f)))
                    true
                },
            )
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                update(latestColor.at(down.position.x, down.position.y, size.width, size.height))
                drag(down.id) { change ->
                    change.consume()
                    update(latestColor.at(change.position.x, change.position.y, size.width, size.height))
                }
            }
        },
    ) {
        Canvas(Modifier.matchParentSize().clip(shape)) {
            drawRect(Brush.horizontalGradient((0..6).map { HsvColor(it * 60f, 1f, color.value).toColor() }))
            // At a fixed V, HSV interpolates from the saturated hue to RGB(V, V, V).
            val gray = Color(color.value, color.value, color.value)
            drawRect(Brush.verticalGradient(listOf(gray.copy(alpha = 0f), gray)))
        }
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * color.hue / 360f, size.height * (1f - color.saturation))
            val current = color.toColor().compositeOver(previewBackground)
            val ink = contrastInk(current)
            val radius = 8.dp.toPx()
            drawCircle(if (ink == Color.White) Color.Black else Color.White, radius + 2.dp.toPx(), center)
            drawCircle(current, radius, center)
            drawCircle(ink, radius, center, style = Stroke(1.5.dp.toPx()))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrightnessSlider(color: HsvColor, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.color_brightness)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorIcon(R.drawable.task_brightness, 18.dp, tint = MaterialTheme.colorScheme.primary)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.color_brightness_value, (color.value * 100).roundToInt()))
        }
        Spacer(Modifier.height(4.dp))
        Slider(
            value = color.value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = label },
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary),
            track = {
                Box(Modifier.fillMaxWidth().height(10.dp).background(
                    Brush.horizontalGradient(listOf(Color.Black, color.copy(value = 1f, alpha = 255).toColor())),
                    RoundedCornerShape(8.dp),
                ).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)))
            },
        )
    }
}

@Composable
private fun colorCode(color: HsvColor): String =
    if (color.alpha == 255) stringResource(R.string.color_hex, color.toArgb() and 0xFFFFFF)
    else stringResource(R.string.color_argb, color.toArgb())
