package app.routinity.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.routinity.R
import app.routinity.ui.DeferSnackbarForDialog

internal val taskDeleteRed = Color(0xFFD63850)

@Composable
internal fun TaskDeleteDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    DeferSnackbarForDialog()
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val buttonPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
    Dialog(onDismissRequest = onDismiss) {
        Surface(Modifier.widthIn(max = 400.dp).fillMaxWidth(), shape = shape, color = scheme.surfaceContainerHigh) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.task_delete_title), Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(stringResource(R.string.task_delete_message), Modifier.fillMaxWidth(),
                    color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp).height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onDismiss, Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp),
                        shape = shape, contentPadding = buttonPadding,
                    ) {
                        Text(stringResource(R.string.action_cancel), textAlign = TextAlign.Center)
                    }
                    Button(
                        onConfirm, Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp),
                        shape = shape, contentPadding = buttonPadding,
                        colors = ButtonDefaults.buttonColors(containerColor = taskDeleteRed, contentColor = Color.White),
                    ) {
                        Text(stringResource(R.string.task_delete), textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
