package app.routinity.ui

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.routinity.ui.editor.TaskEditorRoute
import app.routinity.ui.tasks.TaskEntry
import app.routinity.ui.tasks.TaskListViewModel
import app.routinity.ui.tasks.TasksScreen
import app.routinity.ui.tasks.UnavailableTaskScreen
import kotlinx.coroutines.delay

@Composable
internal fun RoutinityApp(tasks: TaskListViewModel) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = TaskRoutes.list) {
        composable(TaskRoutes.list) { entry ->
            TasksScreen(
                items = tasks.entries.map(TaskEntry::item),
                onOpen = { uid ->
                    if (nav.currentBackStackEntry == entry && entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        nav.navigate(TaskRoutes.edit(uid)) { launchSingleTop = true }
                    }
                },
                onToggle = tasks::toggleTask,
                onDelete = tasks::deleteTask,
            )
        }
        composable(TaskRoutes.editPattern, TaskRoutes.editArguments) { entry ->
            val rawId = entry.arguments?.getString(TaskRoutes.id)
            when (val target = TaskRoutes.editorTarget(rawId, tasks::findTask)) {
                EditorTarget.Unavailable -> {
                    UnavailableTaskScreen { if (nav.currentBackStackEntry == entry) nav.popBackStack() }
                }
                is EditorTarget.Available -> {
                    val creating = target.item == null
                    val lifecycleState by entry.lifecycle.currentStateFlow.collectAsState()
                    val acceptsSaveAfter = remember(entry) {
                        SystemClock.uptimeMillis() + if (creating) ViewConfiguration.getDoubleTapTimeout() else 0
                    }
                    var tapWindowElapsed by remember(entry) { mutableStateOf(!creating) }
                    LaunchedEffect(acceptsSaveAfter) {
                        delay((acceptsSaveAfter - SystemClock.uptimeMillis()).coerceAtLeast(0))
                        tapWindowElapsed = true
                    }
                    TaskEditorRoute(
                        initialItem = target.item,
                        creationSessionId = entry.id,
                        saveEnabled = tapWindowElapsed && lifecycleState == Lifecycle.State.RESUMED,
                        onSave = { item ->
                            if (canSaveEditor(
                                    isCurrent = nav.currentBackStackEntry == entry,
                                    lifecycle = entry.lifecycle.currentState,
                                    now = SystemClock.uptimeMillis(),
                                    acceptsSaveAfter = acceptsSaveAfter,
                                )
                            ) {
                                if (creating) tasks.addTask(item) else tasks.updateTask(item)
                                nav.popBackStack()
                            }
                        },
                    )
                }
            }
        }
    }
}

internal fun canSaveEditor(isCurrent: Boolean, lifecycle: Lifecycle.State, now: Long, acceptsSaveAfter: Long): Boolean =
    isCurrent && lifecycle == Lifecycle.State.RESUMED && now >= acceptsSaveAfter
