package com.yo.os

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class YoAiChat(val id: String, val title: String, val updatedAt: Long, val messages: List<YoAiMessage>)

object YoAiChatRepository {
    private const val PREFS = "yo_ai_chats"
    private const val DATA = "chats"
    private const val ACTIVE = "active_chat"

    fun load(context: Context): List<YoAiChat> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(DATA, "[]") ?: "[]"
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("id")
            if (id.isBlank()) return@mapNotNull null
            val msgs = item.optJSONArray("messages") ?: JSONArray()
            val messages = (0 until msgs.length()).mapNotNull { j ->
                val m = msgs.optJSONObject(j) ?: return@mapNotNull null
                val role = m.optString("role")
                val content = m.optString("content")
                if ((role == "user" || role == "assistant") && content.isNotBlank()) YoAiMessage(role, content) else null
            }.takeLast(100)
            YoAiChat(id, item.optString("title", "Новый диалог"), item.optLong("updatedAt"), messages)
        }.sortedByDescending { it.updatedAt }
    }.getOrDefault(emptyList())

    fun activeId(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ACTIVE, "") ?: ""

    fun activate(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ACTIVE, id).apply()
    }

    fun save(context: Context, chat: YoAiChat) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val all = load(context).filterNot { it.id == chat.id }.toMutableList()
        all.add(chat)
        val array = JSONArray()
        all.sortedByDescending { it.updatedAt }.take(100).forEach { c ->
            val messages = JSONArray()
            c.messages.takeLast(100).forEach { messages.put(JSONObject().put("role", it.role).put("content", it.content)) }
            array.put(JSONObject().put("id", c.id).put("title", c.title).put("updatedAt", c.updatedAt).put("messages", messages))
        }
        prefs.edit().putString(DATA, array.toString()).putString(ACTIVE, chat.id).apply()
    }

    fun create(context: Context): YoAiChat {
        val chat = YoAiChat(UUID.randomUUID().toString(), "Новый диалог", System.currentTimeMillis(),
            listOf(YoAiMessage("assistant", "Новый диалог. Чем помочь?")))
        save(context, chat)
        return chat
    }

    fun rename(context: Context, id: String, title: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val all = load(context)
        val target = all.firstOrNull { it.id == id } ?: return
        val renamed = target.copy(title = title.trim().ifBlank { "Новый диалог" }, updatedAt = System.currentTimeMillis())
        val array = JSONArray()
        (all.filterNot { it.id == id } + renamed).sortedByDescending { it.updatedAt }.forEach { chat ->
            val messages = JSONArray()
            chat.messages.forEach { messages.put(JSONObject().put("role", it.role).put("content", it.content)) }
            array.put(JSONObject().put("id", chat.id).put("title", chat.title).put("updatedAt", chat.updatedAt).put("messages", messages))
        }
        prefs.edit().putString(DATA, array.toString()).apply()
    }

    fun delete(context: Context, id: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val remaining = load(context).filterNot { it.id == id }
        val array = JSONArray()
        remaining.forEach { c ->
            val messages = JSONArray()
            c.messages.forEach { messages.put(JSONObject().put("role", it.role).put("content", it.content)) }
            array.put(JSONObject().put("id", c.id).put("title", c.title).put("updatedAt", c.updatedAt).put("messages", messages))
        }
        val editor = prefs.edit().putString(DATA, array.toString())
        if (activeId(context) == id) editor.putString(ACTIVE, remaining.firstOrNull()?.id ?: "")
        editor.apply()
    }
}
