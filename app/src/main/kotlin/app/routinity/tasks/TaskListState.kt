package app.routinity.tasks

import app.routinity.data.RepositorySnapshot
import app.routinity.data.ImmutableSnapshot
import app.routinity.data.ImmutableTaskItems
import app.routinity.data.TodoChange
import app.routinity.data.immutableSnapshot
import app.routinity.model.TodoItem

internal data class LoadRequest(val id: Long, val revision: Long)

internal sealed interface LoadState {
    data class InitialLoading(val request: LoadRequest) : LoadState
    data class InitialFailed(val operationId: Long) : LoadState
    data object Ready : LoadState
    data class Refreshing(val request: LoadRequest) : LoadState
    data class RefreshFailed(val operationId: Long) : LoadState

    val hasLoaded: Boolean
        get() = when (this) {
            is InitialLoading, is InitialFailed -> false
            Ready, is Refreshing, is RefreshFailed -> true
        }

    val pendingRequest: LoadRequest?
        get() = when (this) {
            is InitialLoading -> request
            is Refreshing -> request
            is InitialFailed, Ready, is RefreshFailed -> null
        }
}

internal data class SaveRequest(val id: Long, val changes: ImmutableSnapshot<TodoChange>) {
    constructor(id: Long, changes: List<TodoChange>) :
        this(id, changes.immutableSnapshot())

    fun copy(id: Long = this.id, changes: List<TodoChange>): SaveRequest =
        SaveRequest(id, changes)
}

internal sealed interface WriteState {
    data object Idle : WriteState
    data class Saving(val request: SaveRequest) : WriteState
    data class Failed(val operationId: Long) : WriteState
}

internal enum class SyncState { Idle, Sending }

internal data class TaskListState(
    val items: ImmutableTaskItems = ImmutableTaskItems(emptyList()),
    val load: LoadState = LoadState.InitialLoading(LoadRequest(1, 0)),
    val write: WriteState = WriteState.Idle,
    val revision: Long = 0,
    val nextOperationId: Long = 2,
    val confirmed: RepositorySnapshot? = null,
    val pendingChanges: ImmutableSnapshot<TodoChange> = ImmutableSnapshot(emptyList()),
    val sync: SyncState = SyncState.Idle,
) {
    constructor(
        items: List<TodoItem>,
        load: LoadState = LoadState.InitialLoading(LoadRequest(1, 0)),
        write: WriteState = WriteState.Idle,
        revision: Long = 0,
        nextOperationId: Long = 2,
        confirmed: RepositorySnapshot? = null,
        pendingChanges: List<TodoChange> = emptyList(),
        sync: SyncState = SyncState.Idle,
    ) : this(
        items.immutableSnapshot(), load, write, revision, nextOperationId, confirmed,
        pendingChanges.immutableSnapshot(), sync,
    )

    fun copy(
        items: List<TodoItem>,
        load: LoadState = this.load,
        write: WriteState = this.write,
        revision: Long = this.revision,
        nextOperationId: Long = this.nextOperationId,
        confirmed: RepositorySnapshot? = this.confirmed,
        pendingChanges: List<TodoChange> = this.pendingChanges,
        sync: SyncState = this.sync,
    ): TaskListState = TaskListState(items, load, write, revision, nextOperationId, confirmed, pendingChanges, sync)
}
