package app.routinity.tasks

import androidx.lifecycle.ViewModel
import app.routinity.data.SyncFailureEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

internal class TaskListViewModel(
    private val store: TaskStore,
    val events: Flow<SyncFailureEvent>,
    private val acknowledgeFailure: (Long) -> Unit,
) : ViewModel() {
    val state: StateFlow<TaskListState> = store.state

    fun dispatch(action: TaskAction) = store.dispatch(action)

    fun acknowledgeEvent(id: Long) = acknowledgeFailure(id)
}
