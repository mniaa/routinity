package app.routinity.tasks

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class TaskStore(
    initialState: TaskListState,
    private val reducer: (TaskListState, TaskAction) -> TaskListState,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<TaskListState> = mutableState.asStateFlow()

    fun dispatch(action: TaskAction) {
        mutableState.update { reducer(it, action) }
    }
}
