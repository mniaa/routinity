package app.routinity

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.routinity.storage.FileStorage
import app.routinity.data.FileTodoSource
import app.routinity.data.LocalFirstTodoRepository
import app.routinity.data.StubRemoteTodoSource
import app.routinity.tasks.StorageService
import app.routinity.tasks.TaskListState
import app.routinity.tasks.TaskListViewModel
import app.routinity.tasks.TaskStore
import app.routinity.tasks.reduce
import java.io.File
import java.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

internal class AppGraph(
    file: File,
    ioDispatcher: CoroutineDispatcher,
    clock: Clock,
    scope: CoroutineScope,
) {
    private val store = TaskStore(TaskListState(), ::reduce)
    private val storage = FileTodoSource(FileStorage(file, clock), ioDispatcher)
    private val remote = StubRemoteTodoSource(delayMillis = 2500, failRefresh = { it % 2 == 0 })
    private val repository = LocalFirstTodoRepository(storage, remote, scope)
    private val service = StorageService(store, repository)

    init {
        service.observeIn(scope)
    }

    val viewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer { TaskListViewModel(store, repository.syncFailures, repository::acknowledgeSyncFailure) }
    }
}
