package app.routinity.ui.editor

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.routinity.model.Importance
import app.routinity.model.TodoId
import app.routinity.ui.RoutinityTheme
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

private val previewZone = ZoneId.of("Asia/Yekaterinburg")
private val previewDraft = TaskDraft(TodoId(UUID.fromString("ba289551-92c7-4af3-9050-cf5e856002f4")))
private val previewDeadline = previewDraft.copy(
    deadlineMillis = Instant.parse("2026-12-21T13:30:00Z").toEpochMilli(),
    hasTime = true,
)
private val previewColor = HsvColor(280f, 0.6f, 0.8f)

@Preview(name = "Пустой редактор · обычный телефон", widthDp = 360, heightDp = 800, locale = "ru")
@Preview(name = "Пустой редактор · маленький телефон", widthDp = 320, heightDp = 560, locale = "ru")
@Composable
private fun EmptyEditorPreview() = PreviewEditor(previewDraft)

@Preview(name = "Длинный текст · альбомная", widthDp = 800, heightDp = 360, locale = "ru")
@Preview(name = "Длинный текст · портретная", widthDp = 384, heightDp = 800, locale = "ru")
@Composable
private fun LongEditorPreview() = PreviewEditor(
    previewDraft.copy(text = List(12) { "Строка ${it + 1}. Подготовить материалы для занятия." }.joinToString("\n")),
)

@Preview(name = "Выполнено · планшет", widthDp = 840, heightDp = 920, locale = "ru")
@Preview(name = "Выполнено · крупный текст", widthDp = 360, heightDp = 800, locale = "ru", fontScale = 1.5f)
@Composable
private fun DoneEditorPreview() = PreviewEditor(
    previewDeadline.copy(text = "Подготовить отчёт", importance = Importance.HIGH, isDone = true),
    editing = true,
)

@Preview(name = "Выбранный дедлайн", locale = "ru", widthDp = 360)
@Composable
private fun DeadlinePreview() {
    RoutinityTheme {
        Surface {
            DeadlineSection(previewDeadline.localDeadline(previewZone), true, false, {}, {}, {}, Modifier.padding(12.dp))
        }
    }
}

@Preview(name = "Цвета · выбран свой", locale = "ru", widthDp = 360)
@Preview(name = "Цвета · семь в ряд", locale = "ru", widthDp = 384)
@Composable
private fun ColorsPreview() {
    RoutinityTheme {
        Surface {
            ColorSelector(previewColor.toArgb(), previewColor.toArgb(), true, {}, {}, {}, Modifier.padding(12.dp))
        }
    }
}

@Preview(name = "ColorPicker", locale = "ru", widthDp = 360, heightDp = 800)
@Composable
private fun ColorPickerPreview() {
    RoutinityTheme { ColorPicker(previewColor, {}, {}, {}) }
}

@Composable
private fun PreviewEditor(draft: TaskDraft, editing: Boolean = false) {
    RoutinityTheme {
        TaskEditorScreen(
            draft = draft,
            editing = editing,
            zone = previewZone,
            confirmedArgb = null,
            isCustomSelected = false,
            textField = rememberTextFieldState(initialText = draft.text),
            onImportanceChange = {},
            onDoneChange = {},
            onDeadlineToggle = {},
            onPickDate = {},
            onPickTime = {},
            onPresetColor = {},
            onCustomColor = {},
            onOpenPicker = {},
            onSave = {},
        )
    }
}
