package app.routinity.data

import app.routinity.model.TodoItem

// Every instance owns its backing list. AbstractList exposes only read operations.
internal class ImmutableSnapshot<T>(items: List<T>) : AbstractList<T>() {
    private val snapshot = ArrayList(items)

    override val size: Int get() = snapshot.size
    override fun get(index: Int): T = snapshot[index]
}

internal typealias ImmutableTaskItems = ImmutableSnapshot<TodoItem>

internal fun <T> List<T>.immutableSnapshot(): ImmutableSnapshot<T> =
    if (this is ImmutableSnapshot<T>) this else ImmutableSnapshot(this)
