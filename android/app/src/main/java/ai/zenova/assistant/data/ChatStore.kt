package ai.zenova.assistant.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class Message(
    val role: String,
    val text: String,
    val time: Long = System.currentTimeMillis(),
)

data class Conversation(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messages: List<Message>,
)

/** Conversations, notes and command history, all stored on device as JSON. */
class ChatStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("chats", Context.MODE_PRIVATE)

    fun loadConversations(): List<Conversation> {
        val raw = prefs.getString("conversations", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val msgs = o.optJSONArray("messages")?.let { a ->
                    (0 until a.length()).mapNotNull { j ->
                        val m = a.optJSONObject(j) ?: return@mapNotNull null
                        Message(m.optString("role"), m.optString("text"), m.optLong("time"))
                    }
                }.orEmpty()
                Conversation(o.optString("id"), o.optString("title"), o.optLong("updated_at"), msgs)
            }.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveConversations(list: List<Conversation>) {
        val arr = JSONArray()
        list.sortedByDescending { it.updatedAt }.forEach { c ->
            val msgs = JSONArray()
            c.messages.forEach { m ->
                msgs.put(JSONObject().put("role", m.role).put("text", m.text).put("time", m.time))
            }
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("title", c.title)
                    .put("updated_at", c.updatedAt)
                    .put("messages", msgs),
            )
        }
        prefs.edit().putString("conversations", arr.toString()).apply()
    }

    fun loadNotes(): List<String> {
        val raw = prefs.getString("notes", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveNotes(notes: List<String>) {
        prefs.edit().putString("notes", JSONArray(notes).toString()).apply()
    }

    fun loadCommandHistory(): List<String> {
        val raw = prefs.getString("command_history", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addCommandHistory(text: String) {
        val list = (listOf(text) + loadCommandHistory().filter { it != text }).take(60)
        prefs.edit().putString("command_history", JSONArray(list).toString()).apply()
    }

    fun clearHistory() {
        prefs.edit().remove("conversations").remove("command_history").apply()
    }
}
