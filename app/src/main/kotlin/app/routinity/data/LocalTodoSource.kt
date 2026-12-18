package app.routinity.data

import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import app.routinity.storage.FileStorage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal interface LocalTodoSource {
    suspend fun load(): List<TodoItem>
    suspend fun save(items: List<TodoItem>): List<TodoItem>
    suspend fun getTodo(uid: TodoId): TodoItem?
    suspend fun upsert(item: TodoItem): List<TodoItem>
    suspend fun delete(uid: TodoId): List<TodoItem>
}

internal class FileTodoSource(
    private val fileStorage: FileStorage,
    private val ioDispatcher: CoroutineDispatcher,
) : LocalTodoSource {
    private val mutex = Mutex()

    override suspend fun load(): List<TodoItem> = withContext(ioDispatcher) {
        mutex.withLock { fileStorage.loadSnapshot().immutableSnapshot() }
    }

    override suspend fun save(items: List<TodoItem>): List<TodoItem> {
        val snapshot = items.immutableSnapshot()
        return withContext(ioDispatcher) {
            mutex.withLock { fileStorage.saveSnapshot(snapshot).immutableSnapshot() }
        }
    }

    override suspend fun getTodo(uid: TodoId): TodoItem? =
        load().firstOrNull { it.uid == uid }

    override suspend fun upsert(item: TodoItem): List<TodoItem> = withContext(ioDispatcher) {
        mutex.withLock {
            val items = fileStorage.loadSnapshot().associateByTo(linkedMapOf(), TodoItem::uid)
            items[item.uid] = item
            fileStorage.saveSnapshot(items.values.toList()).immutableSnapshot()
        }
    }

    override suspend fun delete(uid: TodoId): List<TodoItem> = withContext(ioDispatcher) {
        mutex.withLock {
            val items = fileStorage.loadSnapshot().filterNot { it.uid == uid }
            fileStorage.saveSnapshot(items).immutableSnapshot()
        }
    }
}
