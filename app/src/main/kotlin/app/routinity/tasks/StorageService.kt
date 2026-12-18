package app.routinity.tasks

import app.routinity.model.TodoItem
import app.routinity.storage.FileStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

internal interface TaskStorage {
    suspend fun load(): List<TodoItem>
    suspend fun save(items: List<TodoItem>): List<TodoItem>
}

internal class FileTaskStorage(private val fileStorage: FileStorage) : TaskStorage {
    override suspend fun load(): List<TodoItem> = fileStorage.loadSnapshot()
    override suspend fun save(items: List<TodoItem>): List<TodoItem> = fileStorage.saveSnapshot(items)
}

internal class StorageService(
    private val store: TaskStore,
    private val storage: TaskStorage,
    private val ioDispatcher: CoroutineDispatcher,
) {
    fun observeIn(scope: CoroutineScope) = scope.launch(ioDispatcher + CoroutineName("TaskStorage")) {
        launch(CoroutineName("TaskLoads")) {
            store.state.map { it.load.pendingRequest }.distinctUntilChanged().collect { request ->
                if (request != null) launch { load(request) }
            }
        }
        launch(CoroutineName("TaskSaves")) {
            store.state.map { (it.write as? WriteState.Saving)?.request }.distinctUntilChanged().collect { request ->
                if (request != null) save(request)
            }
        }
    }

    private suspend fun load(request: LoadRequest) {
        val result = try {
            TaskAction.NotifyLoadSucceeded(request.id, storage.load())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag("StorageService").e("Load %d failed (%s)", request.id, error.javaClass.simpleName)
            TaskAction.NotifyLoadFailed(request.id)
        }
        currentCoroutineContext().ensureActive()
        store.dispatch(result)
    }

    private suspend fun save(request: SaveRequest) {
        val result = try {
            TaskAction.NotifySaveSucceeded(request.id, storage.save(request.items))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag("StorageService").e("Save %d failed (%s)", request.id, error.javaClass.simpleName)
            TaskAction.NotifySaveFailed(request.id)
        }
        currentCoroutineContext().ensureActive()
        store.dispatch(result)
    }
}
