package app.routinity.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class SnackbarLayoutTest {
    @Test
    fun `normal portrait and landscape keep space above the add button`() {
        assertEquals(80.dp, snackbarBottomPadding(700.dp, imeVisible = false))
        assertEquals(80.dp, snackbarBottomPadding(340.dp, imeVisible = false))
    }

    @Test
    fun `keyboard and compact available height leave space for the actual message`() {
        assertEquals(8.dp, snackbarBottomPadding(126.dp, imeVisible = true))
        assertEquals(8.dp, snackbarBottomPadding(350.dp, imeVisible = true))
        assertEquals(8.dp, snackbarBottomPadding(160.dp, imeVisible = false))
    }
}
