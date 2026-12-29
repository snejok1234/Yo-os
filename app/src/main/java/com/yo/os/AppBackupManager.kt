package com.yo.os

import android.appwidget.AppWidgetManager
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Portable local backup for YO! OS settings. Notification contents and Android permissions are excluded. */
object AppBackupManager {
    // Keep user-facing preferences together so a backup really restores the launcher setup.
    private val preferenceFiles = listOf(
        "yo_launcher",
        "yo_categories",
        "yo_weather",
        "yo_app_library",
        "yo_search",
        "yo_workspace"
    )

    fun exportJson(context: Context): String {
        val root = JSONObject().put("format", "yo-os-backup").put("schema", 2)
            .put("createdAt", System.currentTimeMillis())
        val allPreferences = JSONObject()
        preferenceFiles.forEach { fileName ->
            val values = context.getSharedPreferences(fileName, Context.MODE_PRIVATE).all
            val encoded = JSONObject()
            values.forEach entryLoop@{ (key, value) ->
                if (key == "widget_id") return@entryLoop
                val entry = JSONObject()
                when (value) {
                    is String -> entry.put("type", "string").put("value", value)
                    is Int -> entry.put("type", "int").put("value", value)
                    is Long -> entry.put("type", "long").put("value", value)
                    is Float -> entry.put("type", "float").put("value", value.toDouble())
                    is Boolean -> entry.put("type", "boolean").put("value", value)
                    is Set<*> -> entry.put("type", "string_set").put("value",
                        JSONArray(value.filterIsInstance<String>()))
                    else -> return@entryLoop
                }
                encoded.put(key, entry)
            }
            allPreferences.put(fileName, encoded)
        }
        root.put("preferences", allPreferences)
        return root.toString(2)
    }

    fun restore(context: Context, json: String, manager: CategoryManager): List<Category> {
        val root = JSONObject(json)
        require(root.optString("format") == "yo-os-backup") { "Это не резервная копия YO! OS" }
        val schema = root.optInt("schema")
        require(schema in 1..2) { "Неподдерживаемая версия резервной копии" }
        val preferences = root.optJSONObject("preferences")
            ?: throw IllegalArgumentException("В резервной копии нет настроек")
        // Validate every included preference entry before mutating any local settings.
        preferenceFiles.forEach { fileName ->
            val encoded = preferences.optJSONObject(fileName) ?: return@forEach
            val keys = encoded.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = encoded.optJSONObject(key) ?: throw IllegalArgumentException("Повреждён параметр $key")
                val value = entry.opt("value")
                when (entry.optString("type")) {
                    "string" -> require(value is String)
                    "int", "long", "float" -> require(value is Number)
                    "boolean" -> require(value is Boolean)
                    "string_set" -> require(value is JSONArray)
                    else -> throw IllegalArgumentException("Неизвестный тип параметра $key")
                }
            }
        }
        preferenceFiles.forEach { fileName ->
            val encoded = preferences.optJSONObject(fileName)
            if (encoded == null) {
                if (fileName == "yo_workspace" && schema == 1) {
                    check(context.getSharedPreferences(fileName, Context.MODE_PRIVATE).edit().clear().commit()) {
                        "Не удалось сбросить рабочее пространство"
                    }
                }
                return@forEach
            }
            val targetPreferences = context.getSharedPreferences(fileName, Context.MODE_PRIVATE)
            val existingWidgetId = if (fileName == "yo_launcher") {
                targetPreferences.getInt("widget_id", AppWidgetManager.INVALID_APPWIDGET_ID)
            } else AppWidgetManager.INVALID_APPWIDGET_ID
            val editor = targetPreferences.edit().clear()
            val keys = encoded.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = encoded.optJSONObject(key) ?: continue
                val value = entry.opt("value")
                when (entry.optString("type")) {
                    "string" -> editor.putString(key, value as? String ?: "")
                    "int" -> editor.putInt(key, (value as? Number)?.toInt() ?: 0)
                    "long" -> editor.putLong(key, (value as? Number)?.toLong() ?: 0L)
                    "float" -> editor.putFloat(key, (value as? Number)?.toFloat() ?: 0f)
                    "boolean" -> editor.putBoolean(key, value as? Boolean ?: false)
                    "string_set" -> {
                        val array = value as? JSONArray ?: JSONArray()
                        val set = (0 until array.length()).map { array.optString(it) }.toSet()
                        editor.putStringSet(key, set)
                    }
                }
            }
            if (fileName == "yo_launcher" && existingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                AppWidgetManager.getInstance(context).getAppWidgetInfo(existingWidgetId) != null
            ) {
                editor.putInt("widget_id", existingWidgetId)
            }
            check(editor.commit()) { "Не удалось восстановить настройки $fileName" }
        }
        return manager.load(emptyList())
    }
}
