package app.routinity.data

import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import timber.log.Timber

// This module has no server snapshot. In particular, this is not an empty server list.
internal data object NoServerData

internal interface RemoteTodoSource {
    suspend fun load(): NoServerData
    suspend fun save(item: TodoItem)
    suspend fun delete(uid: TodoId)
}

internal class StubRemoteTodoSource(
    private val delayMillis: Long,
    private val failRefresh: (Int) -> Boolean,
) : RemoteTodoSource {
    private val refreshCount = AtomicInteger()

    override suspend fun load(): NoServerData {
        val number = refreshCount.incrementAndGet()
        Timber.tag(TAG).d("Load tasks; request=%d", number)
        delay(delayMillis)
        if (failRefresh(number)) throw IOException("Simulated network failure")
        Timber.tag(TAG).d("Load completed; request=%d, no server data", number)
        return NoServerData
    }

    override suspend fun save(item: TodoItem) {
        Timber.tag(TAG).d(
            "Save task; uid=%s, importance=%s, done=%s, hasDeadline=%s",
            item.uid.value, item.importance, item.isDone, item.deadline != null,
        )
        delay(delayMillis)
        Timber.tag(TAG).d("Save completed; uid=%s", item.uid.value)
    }

    override suspend fun delete(uid: TodoId) {
        Timber.tag(TAG).d("Delete task; uid=%s", uid.value)
        delay(delayMillis)
        Timber.tag(TAG).d("Delete completed; uid=%s", uid.value)
    }

    private companion object {
        const val TAG = "RemoteTodoSource"
    }
}
