package app.routinity.data

import app.routinity.model.TodoId
import app.routinity.model.TodoItem

internal sealed interface TodoChange {
    val uid: TodoId

    data class Create(val item: TodoItem) : TodoChange {
        override val uid get() = item.uid
    }

    data class Update(val item: TodoItem) : TodoChange {
        override val uid get() = item.uid
    }

    // The repository's save(item) contract explicitly permits insertion and replacement.
    data class Upsert(val item: TodoItem) : TodoChange {
        override val uid get() = item.uid
    }

    data class SetCompleted(override val uid: TodoId, val completed: Boolean) : TodoChange
    data class Delete(override val uid: TodoId) : TodoChange

    fun applyTo(items: List<TodoItem>): List<TodoItem> = when (this) {
        is Create -> if (items.any { it.uid == uid }) items else items + item
        is Update -> items.map {
            if (it.uid == uid) item.copy(createdAt = it.createdAt) else it
        }
        is Upsert -> if (items.any { it.uid == uid }) {
            items.map { if (it.uid == uid) item else it }
        } else items + item
        is SetCompleted -> items.map {
            if (it.uid == uid) it.copy(isDone = completed) else it
        }
        is Delete -> items.filterNot { it.uid == uid }
    }
}
