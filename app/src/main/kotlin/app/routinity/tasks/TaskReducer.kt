package app.routinity.tasks

import app.routinity.model.TodoItem

internal fun reduce(state: TaskListState, action: TaskAction): TaskListState = when (action) {
    is TaskAction.CreateTask -> {
        if (state.items.any { it.uid == action.item.uid }) state
        else state.changeItems(state.items + action.item.copy(createdAt = action.createdAt))
    }
    is TaskAction.UpdateTask -> state.changeItems(state.items.map {
        if (it.uid == action.item.uid) action.item.copy(createdAt = it.createdAt) else it
    })
    is TaskAction.DeleteTask -> state.changeItems(state.items.filterNot { it.uid == action.uid })
    is TaskAction.ToggleTaskCompleted -> state.changeItems(state.items.map {
        if (it.uid == action.uid) it.copy(isDone = !it.isDone) else it
    })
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
            else -> state.copy(items = action.items, load = LoadState.Ready)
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
    is TaskAction.NotifySaveSucceeded -> {
        val request = (state.write as? WriteState.Saving)?.request
        when {
            request?.id != action.operationId -> state
            request.revision != state.revision -> state.startSave()
            else -> state.copy(items = action.items, write = WriteState.Idle)
        }
    }
    is TaskAction.NotifySaveFailed -> {
        val request = (state.write as? WriteState.Saving)?.request
        if (request?.id == action.operationId) state.copy(write = WriteState.Failed(action.operationId))
        else state
    }
}

private fun TaskListState.changeItems(updated: List<TodoItem>): TaskListState {
    if (!load.hasLoaded || updated == items) return this
    val changed = copy(items = updated, revision = revision + 1)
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
    write = WriteState.Saving(SaveRequest(nextOperationId, revision, items)),
    nextOperationId = nextOperationId + 1,
)
