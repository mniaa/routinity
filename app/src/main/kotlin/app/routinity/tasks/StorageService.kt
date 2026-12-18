package app.routinity.tasks

import app.routinity.data.TodoRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import timber.log.Timber

internal class StorageService(
    private val store: TaskStore,
    private val repository: TodoRepository,
) {
    fun observeIn(scope: CoroutineScope) = scope.launch(CoroutineName("TaskStorage")) {
        launch(CoroutineName("TaskLoads")) {
            val loadsJob = currentCoroutineContext().job
            store.state.map { it.load }.distinctUntilChanged().collect { loading ->
                when (loading) {
                    is LoadState.InitialLoading -> launch { load(loading.request, refresh = false) }
                    is LoadState.Refreshing -> launch { load(loading.request, refresh = true) }
                        .invokeOnCompletion { error ->
                            if (error is CancellationException && loadsJob.isActive) {
                                store.dispatch(TaskAction.NotifyRefreshCancelled(loading.request.id))
                            }
                        }
                    LoadState.Ready, is LoadState.InitialFailed, is LoadState.RefreshFailed -> Unit
                }
            }
        }
        launch(CoroutineName("TaskSnapshots")) {
            store.state.first { it.load.hasLoaded }
            repository.observeSnapshots().collect {
                currentCoroutineContext().ensureActive()
                store.dispatch(TaskAction.NotifyRepositorySnapshot(it))
            }
        }
        launch(CoroutineName("TaskSaves")) {
            store.state.map { (it.write as? WriteState.Saving)?.request }.distinctUntilChanged().collect { request ->
                if (request != null) save(request)
            }
        }
        launch(CoroutineName("TaskSyncStatus")) {
            repository.pendingRemoteWrites.map { if (it == 0) SyncState.Idle else SyncState.Sending }
                .distinctUntilChanged().collect { sync ->
                    currentCoroutineContext().ensureActive()
                    store.dispatch(TaskAction.NotifySyncState(sync))
                }
        }
    }

    private suspend fun load(request: LoadRequest, refresh: Boolean) {
        val snapshot = try {
            repository.reloadLocal()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag("StorageService").e("Local load %d failed (%s)", request.id, error.javaClass.simpleName)
            currentCoroutineContext().ensureActive()
            store.dispatch(TaskAction.NotifyLoadFailed(request.id))
            return
        }
        if (refresh) {
            try {
                repository.refreshFromBackend()
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                store.dispatch(TaskAction.NotifyRefreshFailed(request.id))
                return
            }
        }
        currentCoroutineContext().ensureActive()
        store.dispatch(TaskAction.NotifyLoadSucceeded(request.id, snapshot))
    }

    private suspend fun save(request: SaveRequest) {
        val result = try {
            val saved = repository.applyChanges(request.changes)
            TaskAction.NotifySaveSucceeded(request.id, saved)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag("StorageService").e("Local save %d failed (%s)", request.id, error.javaClass.simpleName)
            TaskAction.NotifySaveFailed(request.id)
        }
        currentCoroutineContext().ensureActive()
        store.dispatch(result)
    }
}
