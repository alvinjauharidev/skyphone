package dev.skyphone.app

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class ChatMessage(val id: String = UUID.randomUUID().toString(), val role: String, val text: String)

class ChatHistoryStore(context: Context) {
    private val file = File(context.filesDir, "chat-history.json")

    fun load(): List<ChatMessage> = runCatching {
        val array = JSONArray(file.readText())
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val role = item.optString("role")
            val text = item.optString("text")
            if (role !in setOf("user", "assistant") || text.isBlank()) null
            else ChatMessage(item.optString("id").ifBlank { UUID.randomUUID().toString() }, role, text)
        }
    }.getOrDefault(emptyList())

    fun save(messages: List<ChatMessage>) {
        val recent = messages.takeLast(400)
        val array = JSONArray()
        recent.forEach { message ->
            array.put(JSONObject().put("id", message.id).put("role", message.role).put("text", message.text.take(48_000)))
        }
        val temp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(temp).use { stream ->
            stream.write(array.toString().toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        if (!temp.renameTo(file)) {
            temp.delete()
            error("Could not save chat history")
        }
    }
}
