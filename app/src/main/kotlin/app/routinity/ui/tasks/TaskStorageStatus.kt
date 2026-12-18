package app.routinity.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.routinity.R
import app.routinity.tasks.LoadState
import app.routinity.tasks.SyncState
import app.routinity.tasks.WriteState

internal data class TaskStoragePresentation(
    val showLoadPanel: Boolean,
    val showWriteError: Boolean,
    val backgroundMessages: List<Int>,
)

internal fun taskStoragePresentation(load: LoadState, write: WriteState, sync: SyncState = SyncState.Idle) = TaskStoragePresentation(
    showLoadPanel = when (load) {
        is LoadState.InitialLoading, is LoadState.InitialFailed, is LoadState.RefreshFailed -> true
        LoadState.Ready, is LoadState.Refreshing -> false
    },
    showWriteError = write is WriteState.Failed,
    backgroundMessages = buildList {
        if (load is LoadState.Refreshing) add(R.string.tasks_refreshing)
        if (write is WriteState.Saving) add(R.string.tasks_saving)
        if (sync == SyncState.Sending) add(R.string.tasks_syncing)
    },
)

@Composable
internal fun TaskBackgroundProgress(messages: List<Int>) {
    // Keep the header's measured size identical while background operations are active.
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        if (messages.isNotEmpty()) {
            val description = messages.map { stringResource(it) }.joinToString(" ")
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp).semantics { contentDescription = description },
                strokeWidth = 2.dp,
            )
        }
    }
}

@Composable
internal fun TaskLoadStatus(load: LoadState, retryEnabled: Boolean, onRetry: () -> Unit) {
    when (load) {
        is LoadState.InitialLoading -> StorageStatus(R.string.tasks_loading)
        is LoadState.InitialFailed, is LoadState.RefreshFailed ->
            StorageStatus(R.string.tasks_load_error, onRetry, retryEnabled)
        LoadState.Ready, is LoadState.Refreshing -> Unit
    }
}

@Composable
internal fun TaskWriteStatus(write: WriteState, onRetry: () -> Unit) {
    when (write) {
        WriteState.Idle, is WriteState.Saving -> Unit
        is WriteState.Failed -> StorageStatus(R.string.tasks_save_error, onRetry)
    }
}

@Composable
private fun StorageStatus(message: Int, onRetry: (() -> Unit)? = null, retryEnabled: Boolean = true) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = taskCardShape,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onRetry == null) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(stringResource(message), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (onRetry != null) {
                TextButton(onClick = onRetry, enabled = retryEnabled) { Text(stringResource(R.string.tasks_retry)) }
            }
        }
    }
}
