package app.routinity.tasks

import app.routinity.data.RepositorySnapshot
import app.routinity.data.TodoChange
import app.routinity.data.immutableSnapshot
import app.routinity.model.TodoItem

internal fun reduce(state: TaskListState, action: TaskAction): TaskListState = when (action) {
    is TaskAction.CreateTask -> state.changeItems(TodoChange.Create(action.item.copy(createdAt = action.createdAt)))
    is TaskAction.UpdateTask -> state.changeItems(TodoChange.Update(action.item))
    is TaskAction.DeleteTask -> state.changeItems(TodoChange.Delete(action.uid))
    is TaskAction.ToggleTaskCompleted -> state.items.firstOrNull { it.uid == action.uid }?.let {
        state.changeItems(TodoChange.SetCompleted(it.uid, !it.isDone))
    } ?: state
    TaskAction.Refresh -> state.startLoad()
    TaskAction.RetryLoad -> when (state.load) {
        is LoadState.InitialFailed, is LoadState.RefreshFailed -> state.startLoad()
        is LoadState.InitialLoading, LoadState.Ready, is LoadState.Refreshing -> state
    }
    TaskAction.RetrySave -> if (state.write is WriteState.Failed) state.startSave() else state
    is TaskAction.NotifyLoadSucceeded -> {
        val request = state.load.pendingRequest
        when {
            request?.id != action.operationId -> state
            request.revision != state.revision -> state.copy(load = LoadState.Ready)
            else -> state.confirm(action.snapshot).let {
                it.copy(items = checkNotNull(it.confirmed).items, load = LoadState.Ready)
            }
        }
    }
    is TaskAction.NotifyLoadFailed -> {
        val request = state.load.pendingRequest
        when {
            request?.id != action.operationId -> state
            request.revision != state.revision -> state.copy(load = LoadState.Ready)
            state.load.hasLoaded -> state.copy(load = LoadState.RefreshFailed(action.operationId))
            else -> state.copy(load = LoadState.InitialFailed(action.operationId))
        }
    }
    is TaskAction.NotifyRefreshFailed -> {
        if (state.load.pendingRequest?.id == action.operationId && state.load.hasLoaded) {
            state.copy(load = LoadState.Ready)
        } else state
    }
    is TaskAction.NotifyRefreshCancelled -> {
        if ((state.load as? LoadState.Refreshing)?.request?.id == action.operationId) {
            state.copy(load = LoadState.Ready)
        } else state
    }
    is TaskAction.NotifySaveSucceeded -> {
        val request = (state.write as? WriteState.Saving)?.request
        if (request?.id != action.operationId) state
        else {
            // Only the acknowledged prefix is removed. Later accepted actions are
            // projected onto the newest confirmed repository snapshot, then submitted.
            val remaining = state.pendingChanges.drop(request.changes.size).immutableSnapshot()
            val confirmed = state.confirm(action.snapshot).copy(pendingChanges = remaining, write = WriteState.Idle)
            val projected = confirmed.rebasePendingChanges()
            if (remaining.isEmpty()) projected else projected.startSave()
        }
    }
    is TaskAction.NotifySaveFailed -> {
        val request = (state.write as? WriteState.Saving)?.request
        if (request?.id == action.operationId) {
            state.copy(write = WriteState.Failed(action.operationId)).rebasePendingChanges()
        } else state
    }
    is TaskAction.NotifyRepositorySnapshot -> {
        val snapshot = action.snapshot
        if (snapshot.revision <= (state.confirmed?.revision ?: 0)) state
        else state.copy(confirmed = snapshot).let {
            // During a write, an emission may already include its in-flight prefix.
            // Wait for the matching acknowledgement before replaying pending changes.
            if (state.load.hasLoaded && state.write !is WriteState.Saving) it.rebasePendingChanges() else it
        }
    }
    is TaskAction.NotifySyncState -> if (state.sync == action.sync) state else state.copy(sync = action.sync)
}

private fun TaskListState.confirm(snapshot: RepositorySnapshot): TaskListState =
    if (snapshot.revision > (confirmed?.revision ?: 0)) copy(confirmed = snapshot) else this

private fun TaskListState.rebasePendingChanges(): TaskListState {
    val base: List<TodoItem> = checkNotNull(confirmed).items
    return copy(items = pendingChanges.fold(base) { items, change -> change.applyTo(items) })
}

private fun TaskListState.changeItems(change: TodoChange): TaskListState {
    val updated = change.applyTo(items)
    if (!load.hasLoaded || updated == items) return this
    val changed = copy(items = updated, revision = revision + 1, pendingChanges = pendingChanges + change)
    return when (write) {
        WriteState.Idle -> changed.startSave()
        is WriteState.Saving, is WriteState.Failed -> changed
    }
}

private fun TaskListState.startLoad(): TaskListState {
    if (write != WriteState.Idle) return this
    val request = LoadRequest(nextOperationId, revision)
    val loading = if (load.hasLoaded) LoadState.Refreshing(request) else LoadState.InitialLoading(request)
    return copy(load = loading, nextOperationId = nextOperationId + 1)
}

private fun TaskListState.startSave(): TaskListState = copy(
    write = WriteState.Saving(SaveRequest(nextOperationId, pendingChanges)),
    nextOperationId = nextOperationId + 1,
)
