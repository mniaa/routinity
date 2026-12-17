package app.routinity.ui.tasks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.time.Instant

// Creation time belongs to the list entry. The homework 1 model and JSON contract stay intact.
internal data class TaskEntry(val item: TodoItem, val createdAt: Instant)

internal class TaskListViewModel : ViewModel() {
    var entries by mutableStateOf(emptyList<TaskEntry>())
        private set

    fun findTask(uid: TodoId): TodoItem? = entries.firstOrNull { it.item.uid == uid }?.item

    fun addTask(item: TodoItem, createdAt: Instant = Instant.ofEpochMilli(System.currentTimeMillis())) {
        if (findTask(item.uid) == null) entries = entries + TaskEntry(item, createdAt)
    }

    fun updateTask(item: TodoItem) {
        entries = entries.map { if (it.item.uid == item.uid) it.copy(item = item) else it }
    }

    fun toggleTask(uid: TodoId) {
        entries = entries.map { if (it.item.uid == uid) it.copy(item = it.item.copy(isDone = !it.item.isDone)) else it }
    }

    fun deleteTask(uid: TodoId) {
        entries = entries.filterNot { it.item.uid == uid }
    }
}
