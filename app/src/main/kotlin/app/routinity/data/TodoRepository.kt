package app.routinity.data

import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.io.IOException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

internal data class RepositorySnapshot(val revision: Long, val items: ImmutableTaskItems)

internal interface TodoRepository {
    fun observeTodos(): Flow<List<TodoItem>> = observeSnapshots().map { it.items }
    fun observeSnapshots(): Flow<RepositorySnapshot>
    val syncFailures: Flow<SyncFailureEvent>
    fun acknowledgeSyncFailure(id: Long)
    val pendingRemoteWrites: Flow<Int>
    suspend fun getTodo(uid: TodoId): TodoItem?
    suspend fun save(item: TodoItem)
    suspend fun delete(uid: TodoId)
    suspend fun refreshFromBackend()
    suspend fun reloadLocal(): RepositorySnapshot
    suspend fun applyChanges(changes: List<TodoChange>): RepositorySnapshot
}

internal class LocalFirstTodoRepository(
    private val local: LocalTodoSource,
    private val remote: RemoteTodoSource,
    scope: CoroutineScope,
) : TodoRepository {
    private val mutex = Mutex()
    private val snapshots = MutableStateFlow<RepositorySnapshot?>(null)
    private val failures = SyncFailureEvents()
    override val syncFailures: Flow<SyncFailureEvent> = failures.events
    private val remoteWriteCount = MutableStateFlow(0)
    override val pendingRemoteWrites = remoteWriteCount.asStateFlow()
    private val writes = Channel<RemoteWrite>(Channel.UNLIMITED, onUndeliveredElement = {
        remoteWriteCount.update { it - 1 }
    })

    override fun acknowledgeSyncFailure(id: Long) = failures.acknowledge(id)

    init {
        // Only this worker sends mutations to the remote source, in local commit order.
        scope.launch(CoroutineName("RemoteTodoWrites")) {
            for (write in writes) {
                try {
                    // Cancellation belongs to the individual command. Joining its child
                    // keeps FIFO order, while cancellation of this worker also cancels it.
                    launch(CoroutineName("RemoteTodoWrite")) {
                        try {
                            when (write) {
                                is RemoteWrite.Save -> remote.save(write.item)
                                is RemoteWrite.Delete -> remote.delete(write.uid)
                            }
                        } catch (error: IOException) {
                            currentCoroutineContext().ensureActive()
                            reportFailure(write.failure, error)
                        }
                    }.join()
                } finally {
                    remoteWriteCount.update { it - 1 }
                }
            }
        }.invokeOnCompletion { writes.cancel() }
    }

    override fun observeSnapshots(): Flow<RepositorySnapshot> = flow {
        mutex.withLock { loadIfNeeded() }
        emitAll(snapshots.filterNotNull())
    }

    override suspend fun getTodo(uid: TodoId): TodoItem? = mutex.withLock {
        loadIfNeeded().items.firstOrNull { it.uid == uid }
    }

    override suspend fun save(item: TodoItem) {
        applyChanges(listOf(TodoChange.Upsert(item)))
    }

    override suspend fun delete(uid: TodoId) {
        applyChanges(listOf(TodoChange.Delete(uid)))
    }

    override suspend fun reloadLocal(): RepositorySnapshot = mutex.withLock {
        publish(local.load())
    }

    override suspend fun refreshFromBackend() {
        try {
            remote.load()
        } catch (error: IOException) {
            currentCoroutineContext().ensureActive()
            reportFailure(SyncFailure.Refresh, error)
            throw error
        }
    }

    override suspend fun applyChanges(changes: List<TodoChange>): RepositorySnapshot {
        val ordered = changes.immutableSnapshot()
        return mutex.withLock {
            val initial = loadIfNeeded()
            if (ordered.isEmpty()) return@withLock initial
            var desired: List<TodoItem> = initial.items
            val remoteWrites = mutableListOf<RemoteWrite>()
            for (change in ordered) {
                val before = desired.firstOrNull { it.uid == change.uid }
                desired = change.applyTo(desired)
                val after = desired.firstOrNull { it.uid == change.uid }
                if (before != after) {
                    remoteWrites.add(if (after == null) RemoteWrite.Delete(change.uid) else RemoteWrite.Save(after))
                }
            }
            currentCoroutineContext().ensureActive()
            // Once disk replacement starts, publish its result and enqueue the matching
            // remote mutations even if the caller is cancelled during the commit.
            withContext(NonCancellable) {
                val saved = publish(local.save(desired))
                val newIds = saved.items.mapTo(hashSetOf(), TodoItem::uid)
                // FileStorage can additionally prune expired incomplete tasks at commit.
                desired.filterNot { it.uid in newIds }.forEach { remoteWrites.add(RemoteWrite.Delete(it.uid)) }
                enqueue(remoteWrites)
                saved
            }.also { currentCoroutineContext().ensureActive() }
        }
    }

    private suspend fun loadIfNeeded(): RepositorySnapshot = snapshots.value ?: publish(local.load())

    private fun enqueue(batch: List<RemoteWrite>) {
        remoteWriteCount.update { it + batch.size }
        for (write in batch) {
            if (writes.trySend(write).isFailure) {
                remoteWriteCount.update { it - 1 }
                Timber.tag("TodoRepository").d("Remote %s skipped: worker has stopped", write.failure)
            }
        }
    }

    private fun publish(items: List<TodoItem>): RepositorySnapshot {
        val previous = snapshots.value
        if (previous != null && previous.items == items) return previous
        return RepositorySnapshot((previous?.revision ?: 0) + 1, items.immutableSnapshot())
            .also { snapshots.value = it }
    }

    private fun reportFailure(failure: SyncFailure, error: IOException) {
        Timber.tag("TodoRepository").e("Remote %s failed (%s)", failure, error.javaClass.simpleName)
        failures.report(failure)
    }

    private sealed interface RemoteWrite {
        val failure: SyncFailure

        data class Save(val item: TodoItem) : RemoteWrite {
            override val failure = SyncFailure.Save
        }
        data class Delete(val uid: TodoId) : RemoteWrite {
            override val failure = SyncFailure.Delete
        }
    }
}
