package com.yo.os

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Portable backup for YO! OS preferences. Android widget IDs and runtime permissions stay on-device. */
object AppBackupManager {
    private val preferenceFiles = listOf(
        "yo_launcher",
        "yo_categories",
        "yo_weather",
        "yo_app_library",
        "yo_search",
        "yo_workspace"
    )

    fun exportJson(context: Context): String {
        val root = JSONObject()
            .put("format", "yo-os-backup")
            .put("schema", 3)
            .put("createdAt", System.currentTimeMillis())
        val allPreferences = JSONObject()
        preferenceFiles.forEach { fileName ->
            val values = context.getSharedPreferences(fileName, Context.MODE_PRIVATE).all
            val encoded = JSONObject()
            values.forEach entryLoop@{ (key, value) ->
                if (key == "widget_id" || key == "widget_ids_json") return@entryLoop
                val entry = JSONObject()
                when (value) {
                    is String -> entry.put("type", "string").put("value", value)
                    is Int -> entry.put("type", "int").put("value", value)
                    is Long -> entry.put("type", "long").put("value", value)
                    is Float -> entry.put("type", "float").put("value", value.toDouble())
                    is Boolean -> entry.put("type", "boolean").put("value", value)
                    is Set<*> -> entry.put("type", "string_set")
                        .put("value", JSONArray(value.filterIsInstance<String>()))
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
        require(schema in 1..3) { "Неподдерживаемая версия резервной копии" }
        val encodedPreferences = root.optJSONObject("preferences")
            ?: throw IllegalArgumentException("В резервной копии нет настроек")

        // Decode and validate the complete backup before touching current preferences.
        val decoded = linkedMapOf<String, Map<String, Any>>()
        preferenceFiles.forEach { fileName ->
            val encoded = encodedPreferences.optJSONObject(fileName)
            if (encoded == null) {
                if (fileName == "yo_workspace" && schema == 1) decoded[fileName] = emptyMap()
                return@forEach
            }
            val values = linkedMapOf<String, Any>()
            val keys = encoded.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key == "widget_id" || key == "widget_ids_json") continue
                val entry = encoded.optJSONObject(key)
                    ?: throw IllegalArgumentException("Повреждён параметр $key")
                val value = entry.opt("value")
                val decodedValue: Any = when (entry.optString("type")) {
                    "string" -> value as? String
                        ?: throw IllegalArgumentException("Некорректное значение $key")
                    "int" -> (value as? Number)?.toInt()
                        ?: throw IllegalArgumentException("Некорректное значение $key")
                    "long" -> (value as? Number)?.toLong()
                        ?: throw IllegalArgumentException("Некорректное значение $key")
                    "float" -> (value as? Number)?.toFloat()
                        ?: throw IllegalArgumentException("Некорректное значение $key")
                    "boolean" -> value as? Boolean
                        ?: throw IllegalArgumentException("Некорректное значение $key")
                    "string_set" -> {
                        val array = value as? JSONArray
                            ?: throw IllegalArgumentException("Некорректный список $key")
                        (0 until array.length()).map { index ->
                            array.opt(index) as? String
                                ?: throw IllegalArgumentException("Некорректный список $key")
                        }.toSet()
                    }
                    else -> throw IllegalArgumentException("Неизвестный тип параметра $key")
                }
                values[key] = decodedValue
            }
            decoded[fileName] = values
        }

        val snapshots = preferenceFiles.associateWith { fileName ->
            context.getSharedPreferences(fileName, Context.MODE_PRIVATE).all.toMap()
        }
        val launcherPrefs = context.getSharedPreferences("yo_launcher", Context.MODE_PRIVATE)
        val currentWidgetIds = runCatching {
            val array = JSONArray(launcherPrefs.getString("widget_ids_json", "[]") ?: "[]")
            (0 until array.length()).map { array.optInt(it) }
                .filter { it != AppWidgetManager.INVALID_APPWIDGET_ID &&
                    AppWidgetManager.getInstance(context).getAppWidgetInfo(it) != null }
        }.getOrDefault(emptyList()).ifEmpty {
            val legacy = launcherPrefs.getInt("widget_id", AppWidgetManager.INVALID_APPWIDGET_ID)
            if (legacy != AppWidgetManager.INVALID_APPWIDGET_ID &&
                AppWidgetManager.getInstance(context).getAppWidgetInfo(legacy) != null) listOf(legacy)
            else emptyList()
        }

        try {
            preferenceFiles.forEach { fileName ->
                val values = decoded[fileName] ?: return@forEach
                val editor = context.getSharedPreferences(fileName, Context.MODE_PRIVATE).edit().clear()
                values.forEach { (key, value) ->
                    when (value) {
                        is String -> editor.putString(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value)
                        is Boolean -> editor.putBoolean(key, value)
                        is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
                if (fileName == "yo_launcher") {
                    val ids = JSONArray().apply { currentWidgetIds.forEach(::put) }
                    editor.putString("widget_ids_json", ids.toString())
                        .putInt("widget_id", currentWidgetIds.firstOrNull()
                            ?: AppWidgetManager.INVALID_APPWIDGET_ID)
                }
                check(editor.commit()) { "Не удалось восстановить настройки $fileName" }
            }
        } catch (error: Exception) {
            // Roll back every preference file if any write fails.
            snapshots.forEach { (fileName, values) ->
                val editor = context.getSharedPreferences(fileName, Context.MODE_PRIVATE).edit().clear()
                values.forEach { (key, value) ->
                    when (value) {
                        is String -> editor.putString(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value)
                        is Boolean -> editor.putBoolean(key, value)
                        is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
                editor.commit()
            }
            throw IllegalStateException("Восстановление отменено, прежние настройки возвращены", error)
        }
        return manager.load(emptyList())
    }
}
