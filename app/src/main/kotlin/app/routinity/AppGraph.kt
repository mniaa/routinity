package app.routinity

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.routinity.storage.FileStorage
import app.routinity.tasks.FileTaskStorage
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
    private val storage = FileTaskStorage(FileStorage(file, clock))
    private val service = StorageService(store, storage, ioDispatcher)

    init {
        service.observeIn(scope)
    }

    val viewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer { TaskListViewModel(store) }
    }
}
