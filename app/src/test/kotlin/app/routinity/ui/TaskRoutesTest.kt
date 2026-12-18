package app.routinity.ui

import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import app.routinity.model.Importance
import app.routinity.model.TodoItem
import app.routinity.tasks.TaskAction
import app.routinity.tasks.loadSucceeded
import app.routinity.tasks.TaskListState
import app.routinity.tasks.reduce
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE, application = android.app.Application::class)
class TaskRoutesTest {
    @Test
    fun `restored editor waits for successful initial load before resolving UID`() {
        val task = TodoItem(text = "Задача", importance = Importance.NORMAL)
        val rawId = task.uid.value.toString()
        val initial = TaskListState()
        assertEquals(EditorTarget.AwaitingLoad, TaskRoutes.editorTarget(rawId, initial))
        assertEquals(EditorTarget.LoadFailed, TaskRoutes.editorTarget(rawId,
            reduce(initial, TaskAction.NotifyLoadFailed(1))))
        val loaded = reduce(initial, loadSucceeded(1, listOf(task)))
        assertEquals(EditorTarget.Available(task), TaskRoutes.editorTarget(rawId, loaded))
        assertEquals(EditorTarget.Unavailable, TaskRoutes.editorTarget("invalid", loaded))
    }

    @Test
    fun `only omitted ID opens creation through Navigation`() {
        val task = TodoItem(text = "Задача", importance = Importance.NORMAL)
        val store = ViewModelStore()
        try {
            val nav = NavHostController(RuntimeEnvironment.getApplication()).apply {
                setViewModelStore(store)
                navigatorProvider.addNavigator(ComposeNavigator())
                graph = createGraph(startDestination = TaskRoutes.list) {
                    composable(TaskRoutes.list) {}
                    composable(TaskRoutes.editPattern, TaskRoutes.editArguments) {}
                }
            }
            val createRoute = TaskRoutes.edit(null)
            val argument = TaskRoutes.id
            fun target(route: String): EditorTarget {
                nav.navigate(route)
                val rawId = checkNotNull(nav.currentBackStackEntry).arguments?.getString(argument)
                return TaskRoutes.editorTarget(rawId) { uid -> task.takeIf { it.uid == uid } }.also {
                    nav.popBackStack()
                }
            }
            assertEquals(EditorTarget.Available(null), target(createRoute))
            assertEquals(EditorTarget.Available(task), target(TaskRoutes.edit(task.uid)))
            for (invalid in listOf("null", "", "invalid", "1-1-1-1-1", UUID.randomUUID().toString())) {
                assertEquals(invalid, EditorTarget.Unavailable, target("$createRoute?$argument=$invalid"))
            }
        } finally {
            store.clear()
        }
    }
}
