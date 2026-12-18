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
import app.routinity.tasks.TaskAction
import app.routinity.tasks.TaskStore
import app.routinity.ui.tasks.EditorLoadScreen
import app.routinity.ui.tasks.TasksScreen
import app.routinity.ui.tasks.UnavailableTaskScreen
import kotlinx.coroutines.delay
import java.time.Instant

@Composable
internal fun RoutinityApp(store: TaskStore) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = TaskRoutes.list) {
        composable(TaskRoutes.list) { entry ->
            val state by store.state.collectAsState()
            TasksScreen(
                state = state,
                onOpen = { uid ->
                    if (nav.currentBackStackEntry == entry && entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        nav.navigate(TaskRoutes.edit(uid)) { launchSingleTop = true }
                    }
                },
                onAction = store::dispatch,
            )
        }
        composable(TaskRoutes.editPattern, TaskRoutes.editArguments) { entry ->
            val state by store.state.collectAsState()
            val rawId = entry.arguments?.getString(TaskRoutes.id)
            when (val target = TaskRoutes.editorTarget(rawId, state)) {
                EditorTarget.AwaitingLoad, EditorTarget.LoadFailed -> EditorLoadScreen(
                    load = state.load,
                    onRetry = { store.dispatch(TaskAction.RetryLoad) },
                    onBack = { if (nav.currentBackStackEntry == entry) nav.popBackStack() },
                )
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
                                store.dispatch(
                                    if (creating) TaskAction.CreateTask(item, Instant.ofEpochMilli(System.currentTimeMillis()))
                                    else TaskAction.UpdateTask(item),
                                )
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
