package app.routinity.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

// Keep hue and saturation even when value is zero and ARGB no longer encodes either.
internal data class HsvColor(val hue: Float, val saturation: Float, val value: Float, val alpha: Int = 255) {
    fun toColor(): Color = Color.hsv(hue % 360f, saturation, value, alpha / 255f)

    fun toArgb(): Int = toColor().toArgb()

    fun at(x: Float, y: Float, width: Int, height: Int): HsvColor {
        if (width <= 0 || height <= 0) return this
        return copy(
            hue = (x / width).coerceIn(0f, 1f) * 360f,
            saturation = 1f - (y / height).coerceIn(0f, 1f),
        )
    }

    companion object {
        fun fromArgb(argb: Int): HsvColor {
            val red = (argb ushr 16 and 255) / 255f
            val green = (argb ushr 8 and 255) / 255f
            val blue = (argb and 255) / 255f
            val max = maxOf(red, green, blue)
            val delta = max - minOf(red, green, blue)
            val sector = when {
                delta == 0f -> 0f
                max == red -> (green - blue) / delta
                max == green -> 2f + (blue - red) / delta
                else -> 4f + (red - green) / delta
            }
            return HsvColor((sector * 60f + 360f) % 360f, if (max == 0f) 0f else delta / max, max, argb ushr 24)
        }
    }
}
