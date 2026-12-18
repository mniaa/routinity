package app.routinity.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import app.routinity.data.SyncFailureEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

// Owned by the root composition. Count overlapping dialogs until each leaves composition.
internal class SnackbarAvailability {
    private var modalCount by mutableIntStateOf(0)

    fun openModal() { modalCount++ }
    fun closeModal() { modalCount-- }

    fun canShow(windowFocused: Boolean): Boolean = windowFocused && modalCount == 0

    suspend fun collectFailures(
        windowFocused: () -> Boolean,
        events: Flow<SyncFailureEvent>,
        show: suspend (SyncFailureEvent) -> Unit,
    ) {
        snapshotFlow { canShow(windowFocused()) }.collectLatest { available ->
            // Losing availability cancels showSnackbar and releases the queue subscriber.
            // The queue retains any event whose placement has not been acknowledged.
            if (available) events.collect { show(it) }
        }
    }
}

internal val LocalSnackbarAvailability = staticCompositionLocalOf<SnackbarAvailability?> { null }

@Composable
internal fun DeferSnackbarForDialog() {
    val availability = LocalSnackbarAvailability.current
    DisposableEffect(availability) {
        availability?.openModal()
        onDispose { availability?.closeModal() }
    }
}
