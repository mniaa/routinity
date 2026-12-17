package app.routinity.ui

import android.os.Bundle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.util.UUID

internal object TaskRoutes {
    const val list = "list"
    const val id = "todoId"
    private const val editor = "edit"
    const val editPattern = "$editor?$id={$id}"

    val editArguments = listOf(navArgument(id) {
        type = RawTodoIdType
        nullable = true
        defaultValue = null
    })

    fun edit(todoId: TodoId?) = if (todoId == null) editor else "$editor?$id=${todoId.value}"

    fun editorTarget(rawId: String?, find: (TodoId) -> TodoItem?): EditorTarget {
        if (rawId == null) return EditorTarget.Available(null)
        val item = parseId(rawId)?.let(find) ?: return EditorTarget.Unavailable
        return EditorTarget.Available(item)
    }

    private fun parseId(value: String): TodoId? {
        val uuid = try {
            UUID.fromString(value)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return if (uuid.toString().equals(value, ignoreCase = true)) TodoId(uuid) else null
    }
}

internal sealed interface EditorTarget {
    data class Available(val item: TodoItem?) : EditorTarget
    data object Unavailable : EditorTarget
}

private object RawTodoIdType : NavType<String?>(isNullableAllowed = true) {
    override fun put(bundle: Bundle, key: String, value: String?) = bundle.putString(key, value)
    override fun get(bundle: Bundle, key: String): String? = bundle.getString(key)

    // A missing argument uses the default null. An explicit argument must reach UID validation.
    override fun parseValue(value: String): String = value
}
