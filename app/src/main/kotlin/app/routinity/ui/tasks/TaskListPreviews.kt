package app.routinity.ui.tasks

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.routinity.model.Importance
import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import app.routinity.tasks.LoadState
import app.routinity.tasks.TaskListState
import app.routinity.ui.RoutinityTheme
import java.time.Instant
import java.util.UUID

@Preview(name = "Пустой список", widthDp = 360, heightDp = 800, locale = "ru")
@Composable
private fun EmptyListPreview() {
    RoutinityTheme { TasksScreen(TaskListState(load = LoadState.Ready), {}, {}) }
}

@Preview(name = "Короткое, длинное и выполненное дело", widthDp = 360, heightDp = 800, locale = "ru")
@Preview(name = "Широкий список", widthDp = 840, heightDp = 620, locale = "ru")
@Composable
private fun TaskListPreview() {
    val items = listOf(
        TodoItem(TodoId(UUID(0L, 1L)), "Созвон", Importance.HIGH, Color.valueOf(0xFF8B5CF6.toInt())),
        TodoItem(
            TodoId(UUID(0L, 2L)), "Подготовить план\nСверить даты\nПроверить макеты\nСобрать вопросы\nОтправить команде",
            Importance.NORMAL, Color.valueOf(0xFFC4B5FD.toInt()), Instant.parse("2026-12-18T12:00:00Z"),
        ),
        TodoItem(TodoId(UUID(0L, 3L)), "Медитация 10 минут", Importance.LOW, isDone = true),
    )
    RoutinityTheme { TasksScreen(TaskListState(items = items, load = LoadState.Ready), {}, {}) }
}
