package app.routinity.ui.tasks

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.routinity.R
import app.routinity.model.TodoId
import app.routinity.tasks.LoadState
import app.routinity.tasks.TaskAction
import app.routinity.tasks.TaskListState
import app.routinity.tasks.WriteState
import app.routinity.ui.editor.EditorIcon
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val taskLocale: Locale = Locale.forLanguageTag("ru-RU")

private fun Modifier.taskContentWidth() = widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp)

@Composable
internal fun TasksScreen(
    state: TaskListState,
    onOpen: (TodoId?) -> Unit,
    onAction: (TaskAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = state.items
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val deleteTarget = items.firstOrNull { it.uid.value.toString() == deleteId }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val onAdd = { onOpen(null) }
    val listState = rememberLazyListState()
    val storageStatus = taskStoragePresentation(state.load, state.write, state.sync)
    TasksBackdrop(empty = state.load.hasLoaded && items.isEmpty(), modifier = modifier) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.taskContentWidth().padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(painterResource(R.drawable.list_logo), null, Modifier.size(28.dp))
                Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TaskBackgroundProgress(storageStatus.backgroundMessages)
            }
            if (storageStatus.showLoadPanel || storageStatus.showWriteError) {
                Column(
                    Modifier.taskContentWidth().padding(bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (storageStatus.showLoadPanel) {
                        TaskLoadStatus(state.load, state.write == WriteState.Idle) { onAction(TaskAction.RetryLoad) }
                    }
                    if (storageStatus.showWriteError) {
                        TaskWriteStatus(state.write) { onAction(TaskAction.RetrySave) }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = if (items.isEmpty()) 24.dp else 84.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    item(key = "header") {
                        Column(Modifier.taskContentWidth().padding(top = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val date = today.format(DateTimeFormatter.ofPattern("EEE · d MMMM", taskLocale))
                            Text(date.uppercase(taskLocale), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.tasks_title), Modifier.weight(1f),
                                    style = MaterialTheme.typography.headlineMedium)
                                if (state.load.hasLoaded) {
                                    TextButton(
                                        onClick = { onAction(TaskAction.Refresh) },
                                        enabled = state.write == WriteState.Idle,
                                    ) { Text(stringResource(R.string.tasks_refresh)) }
                                }
                            }
                        }
                    }
                    if (state.load.hasLoaded) {
                        if (items.isEmpty()) {
                            item(key = "empty") {
                                Box(Modifier.taskContentWidth()) { EmptyTasks(onAdd) }
                            }
                        } else {
                            item(key = "progress") {
                                TaskProgress(items, zone, Modifier.taskContentWidth().padding(bottom = 6.dp))
                            }
                            items(items, key = { it.uid.value.toString() }) { item ->
                                val uid = item.uid.value.toString()
                                Box(Modifier.taskContentWidth()) {
                                    SwipeTask(confirmationVisible = deleteId == uid, onDelete = { deleteId = uid }) {
                                        TaskCard(item, zone, today, { onOpen(item.uid) }, {
                                            onAction(TaskAction.ToggleTaskCompleted(item.uid))
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
                if (items.isNotEmpty()) {
                    Box(Modifier.align(Alignment.BottomCenter).taskContentWidth().padding(bottom = 16.dp),
                        contentAlignment = Alignment.CenterEnd) {
                        AddTaskFab(onAdd)
                    }
                }
            }
        }
    }

    if (deleteTarget != null) {
        TaskDeleteDialog(
            onDismiss = { deleteId = null },
            onConfirm = {
                deleteId = null
                onAction(TaskAction.DeleteTask(deleteTarget.uid))
            },
        )
    }
}

@Composable
internal fun EditorLoadScreen(load: LoadState, onRetry: () -> Unit, onBack: () -> Unit) {
    TasksBackdrop(empty = false) {
        Column(Modifier.align(Alignment.Center).widthIn(max = 600.dp).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TaskLoadStatus(load, true, onRetry)
            TextButton(onClick = onBack) { Text(stringResource(R.string.tasks_return)) }
        }
    }
}

@Composable
internal fun UnavailableTaskScreen(onBack: () -> Unit) {
    TasksBackdrop(empty = false) {
        Column(Modifier.align(Alignment.Center).widthIn(max = 600.dp).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.task_unavailable), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onBack) { Text(stringResource(R.string.tasks_return)) }
        }
    }
}

@Composable
private fun TasksBackdrop(
    empty: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(contentAlignment = Alignment.TopCenter) {
            Image(
                painterResource(if (empty) R.drawable.empty_space else R.drawable.list_space),
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
                content()
            }
        }
    }
}

@Composable
private fun AddTaskFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.tasks_add)
    val shape = MaterialTheme.shapes.large
    Box(
        modifier.size(56.dp).shadow(8.dp, shape).clip(shape).background(tasksGradient)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        EditorIcon(R.drawable.list_plus, 26.dp)
    }
}
