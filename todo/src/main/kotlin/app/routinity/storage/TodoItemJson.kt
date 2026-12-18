package app.routinity.storage

import app.routinity.model.Importance
import app.routinity.model.TodoId
import app.routinity.model.TodoItem
import java.time.Instant
import java.util.UUID
import org.json.JSONObject

private val uuidPattern = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
private val argbPattern = Regex("#[0-9a-fA-F]{8}")

fun TodoItem.Companion.parse(json: JSONObject): TodoItem? = parseTodoItem(json::opt)

internal fun parseTodoItem(readField: (String) -> Any?): TodoItem? {
    val rawUid = readField("uid") as? String ?: return null
    if (!uuidPattern.matches(rawUid)) return null
    val uid = TodoId(UUID.fromString(rawUid))
    val text = readField("text") as? String ?: return null

    val importance = when (val value = readField("importance")) {
        null -> Importance.NORMAL
        is String -> Importance.entries.firstOrNull { it.name == value } ?: return null
        else -> return null
    }

    val color = when (val value = readField("color")) {
        null -> -1
        is String -> {
            if (!argbPattern.matches(value)) return null
            value.substring(1).toUInt(16).toInt()
        }
        else -> return null
    }

    val rawDeadline = readField("deadline")
    val deadline = when {
        rawDeadline == null || rawDeadline === JSONObject.NULL -> null
        rawDeadline is Int -> Instant.ofEpochMilli(rawDeadline.toLong())
        rawDeadline is Long -> Instant.ofEpochMilli(rawDeadline)
        else -> return null
    }

    val isDone = when (val value = readField("isDone")) {
        null -> false
        is Boolean -> value
        else -> return null
    }

    val rawCreatedAt = readField("createdAt")
    val createdAt = when {
        rawCreatedAt == null || rawCreatedAt === JSONObject.NULL -> null
        rawCreatedAt is Int -> Instant.ofEpochMilli(rawCreatedAt.toLong())
        rawCreatedAt is Long -> Instant.ofEpochMilli(rawCreatedAt)
        else -> return null
    }

    return TodoItem(uid, text, importance, color, deadline, isDone, createdAt)
}

val TodoItem.json: JSONObject
    get() = JSONObject().apply {
        put("uid", uid.value.toString())
        put("text", text)
        if (importance != Importance.NORMAL) put("importance", importance.name)
        if (argb != -1) {
            put("color", "#" + argb.toUInt().toString(16).padStart(8, '0').uppercase())
        }
        deadline?.let { put("deadline", it.toEpochMilli()) }
        createdAt?.let { put("createdAt", it.toEpochMilli()) }
        put("isDone", isDone)
    }
