package app.routinity.ui.editor

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class HsvColorTest {
    @Test
    fun `selection marker contrasts with the light and dark palette extremes`() {
        assertEquals(Color.White, contrastInk(Color.Black))
        assertEquals(Color.Black, contrastInk(Color.White))
    }

    @Test
    fun `hue maps to the RGB primaries including wraparound`() {
        assertEquals(0xFFFF0000.toInt(), HsvColor(0f, 1f, 1f).toArgb())
        assertEquals(0xFF00FF00.toInt(), HsvColor(120f, 1f, 1f).toArgb())
        assertEquals(0xFF0000FF.toInt(), HsvColor(240f, 1f, 1f).toArgb())
        assertEquals(0xFFFF0000.toInt(), HsvColor(360f, 1f, 1f).toArgb())
    }

    @Test
    fun `ARGB values round trip through HSV including alpha`() {
        val samples = listOf(0xFF000000, 0xFFFFFFFF, 0xFF7F7F7F, 0xFF8B5CF6, 0xFF12E43B, 0x77123456, 0x00123456)
        for (sample in samples) {
            assertEquals(sample.toInt(), HsvColor.fromArgb(sample.toInt()).toArgb())
        }
    }

    @Test
    fun `palette clamps both axes and keeps brightness`() {
        val seed = HsvColor(42f, 0.3f, 0.5f)
        assertEquals(HsvColor(0f, 1f, 0.5f), seed.at(-5f, -10f, 360, 300))
        assertEquals(HsvColor(360f, 0f, 0.5f), seed.at(365f, 310f, 360, 300))
        val middle = seed.at(120f, 150f, 360, 300)
        assertEquals(HsvColor(120f, 0.5f, 0.5f), middle)
        assertEquals(0xFF408040.toInt(), middle.toArgb())
        assertEquals(0xFF000000.toInt(), middle.copy(value = 0f).toArgb())
    }

    @Test
    fun `palette with zero width or height keeps the previous color`() {
        val seed = HsvColor(42f, 0.3f, 0.5f)
        assertEquals(seed, seed.at(2f, 2f, 0, 300))
        assertEquals(seed, seed.at(2f, 2f, 360, 0))
    }
}
