package app.routinity.ui

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.routinity.ui.editor.TaskEditorRoute
import app.routinity.tasks.TaskAction
import app.routinity.R
import app.routinity.data.SyncFailure
import app.routinity.tasks.TaskListViewModel
import app.routinity.ui.tasks.EditorLoadScreen
import app.routinity.ui.tasks.TasksScreen
import app.routinity.ui.tasks.UnavailableTaskScreen
import kotlinx.coroutines.delay
import java.time.Instant

@Composable
internal fun RoutinityApp(viewModel: TaskListViewModel) {
    val snackbar = remember { SnackbarHostState() }
    val availability = remember { SnackbarAvailability() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(viewModel, lifecycle, snackbar, availability, windowInfo) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            availability.collectFailures({ windowInfo.isWindowFocused }, viewModel.events) { event ->
                val message = when (event.failure) {
                    SyncFailure.Refresh -> R.string.tasks_sync_refresh_error
                    SyncFailure.Save, SyncFailure.Delete -> R.string.tasks_sync_write_error
                }
                snackbar.showSnackbar(FailureSnackbarVisuals(event.id, context.getString(message)))
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSnackbarAvailability provides availability) {
            TaskNavigation(viewModel)
        }
        if (availability.canShow(windowInfo.isWindowFocused)) {
            BoxWithConstraints(
                modifier = Modifier.matchParentSize().windowInsetsPadding(WindowInsets.safeDrawing),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = snackbarBottomPadding(maxHeight, imeVisible)),
                ) { data ->
                    val eventId = (data.visuals as FailureSnackbarVisuals).eventId
                    Snackbar(
                        snackbarData = data,
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            if (coordinates.size.width > 0 && coordinates.size.height > 0 &&
                                lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                                availability.canShow(windowInfo.isWindowFocused) &&
                                snackbar.currentSnackbarData === data
                            ) {
                                viewModel.acknowledgeEvent(eventId)
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private data class FailureSnackbarVisuals(val eventId: Long, override val message: String) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction = false
    override val duration = SnackbarDuration.Short
}

internal fun snackbarBottomPadding(availableHeight: Dp, imeVisible: Boolean): Dp =
    if (imeVisible || availableHeight < 240.dp) 8.dp else 80.dp

@Composable
private fun TaskNavigation(viewModel: TaskListViewModel) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = TaskRoutes.list) {
        composable(TaskRoutes.list) { entry ->
            val state by viewModel.state.collectAsStateWithLifecycle()
            TasksScreen(
                state = state,
                onOpen = { uid ->
                    if (nav.currentBackStackEntry == entry && entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        nav.navigate(TaskRoutes.edit(uid)) { launchSingleTop = true }
                    }
                },
                onAction = viewModel::dispatch,
            )
        }
        composable(TaskRoutes.editPattern, TaskRoutes.editArguments) { entry ->
            val state by viewModel.state.collectAsStateWithLifecycle()
            val rawId = entry.arguments?.getString(TaskRoutes.id)
            when (val target = TaskRoutes.editorTarget(rawId, state)) {
                EditorTarget.AwaitingLoad, EditorTarget.LoadFailed -> EditorLoadScreen(
                    load = state.load,
                    onRetry = { viewModel.dispatch(TaskAction.RetryLoad) },
                    onBack = { if (nav.currentBackStackEntry == entry) nav.popBackStack() },
                )
                EditorTarget.Unavailable -> {
                    UnavailableTaskScreen { if (nav.currentBackStackEntry == entry) nav.popBackStack() }
                }
                is EditorTarget.Available -> {
                    val creating = target.item == null
                    val lifecycleState by entry.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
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
                                viewModel.dispatch(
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
