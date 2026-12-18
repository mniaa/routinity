package app.routinity.tasks

import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.time.Instant

internal sealed interface TaskAction {
    data class CreateTask(val item: TodoItem, val createdAt: Instant) : TaskAction
    data class UpdateTask(val item: TodoItem) : TaskAction
    data class DeleteTask(val uid: TodoId) : TaskAction
    data class ToggleTaskCompleted(val uid: TodoId) : TaskAction

    data object Refresh : TaskAction
    data object RetryLoad : TaskAction
    data object RetrySave : TaskAction
    data class NotifyLoadSucceeded(val operationId: Long, val items: ImmutableTaskItems) : TaskAction {
        constructor(operationId: Long, items: List<TodoItem>) : this(operationId, items.immutableSnapshot())
    }
    data class NotifyLoadFailed(val operationId: Long) : TaskAction
    data class NotifySaveSucceeded(val operationId: Long, val items: ImmutableTaskItems) : TaskAction {
        constructor(operationId: Long, items: List<TodoItem>) : this(operationId, items.immutableSnapshot())
    }
    data class NotifySaveFailed(val operationId: Long) : TaskAction
}
