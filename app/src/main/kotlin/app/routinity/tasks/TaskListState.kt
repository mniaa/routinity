package app.routinity.tasks

import app.routinity.model.TodoItem

// Every instance owns its backing list. AbstractList exposes only read operations.
internal class ImmutableTaskItems(items: List<TodoItem>) : AbstractList<TodoItem>() {
    private val snapshot = ArrayList(items)

    override val size: Int get() = snapshot.size
    override fun get(index: Int): TodoItem = snapshot[index]
}

internal fun List<TodoItem>.immutableSnapshot(): ImmutableTaskItems =
    if (this is ImmutableTaskItems) this else ImmutableTaskItems(this)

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

internal data class SaveRequest(val id: Long, val revision: Long, val items: ImmutableTaskItems) {
    constructor(id: Long, revision: Long, items: List<TodoItem>) :
        this(id, revision, items.immutableSnapshot())

    fun copy(id: Long = this.id, revision: Long = this.revision, items: List<TodoItem>): SaveRequest =
        SaveRequest(id, revision, items)
}

internal sealed interface WriteState {
    data object Idle : WriteState
    data class Saving(val request: SaveRequest) : WriteState
    data class Failed(val operationId: Long) : WriteState
}

internal data class TaskListState(
    val items: ImmutableTaskItems = ImmutableTaskItems(emptyList()),
    val load: LoadState = LoadState.InitialLoading(LoadRequest(1, 0)),
    val write: WriteState = WriteState.Idle,
    val revision: Long = 0,
    val nextOperationId: Long = 2,
) {
    constructor(
        items: List<TodoItem>,
        load: LoadState = LoadState.InitialLoading(LoadRequest(1, 0)),
        write: WriteState = WriteState.Idle,
        revision: Long = 0,
        nextOperationId: Long = 2,
    ) : this(items.immutableSnapshot(), load, write, revision, nextOperationId)

    fun copy(
        items: List<TodoItem>,
        load: LoadState = this.load,
        write: WriteState = this.write,
        revision: Long = this.revision,
        nextOperationId: Long = this.nextOperationId,
    ): TaskListState = TaskListState(items, load, write, revision, nextOperationId)
}
