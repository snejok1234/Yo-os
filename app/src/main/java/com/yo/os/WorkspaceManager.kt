package com.yo.os

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent model for the modular YO! OS workspace.
 * Module keys are stable identifiers so future releases can add modules without
 * changing the user's existing layout.
 */
data class WorkspaceConfig(
    val pageCount: Int = 1,
    val enabledModules: Set<String> = WorkspaceManager.defaultModules,
    val moduleOrder: List<String> = WorkspaceManager.defaultModules.toList(),
    val moduleSizes: Map<String, Int> = WorkspaceManager.defaultModules.associateWith { 1 },
    val gestures: Map<String, String> = WorkspaceManager.defaultGestures
)

object WorkspaceManager {
    private const val PREFS = "yo_workspace"
    private const val CONFIG = "config_json"

    val defaultModules = linkedSetOf("music", "calendar", "weather", "battery", "torch")
    val moduleLabels = linkedMapOf(
        "music" to "Музыка",
        "calendar" to "Календарь",
        "weather" to "Погода",
        "battery" to "Батарея",
        "torch" to "Фонарик"
    )
    val defaultGestures = linkedMapOf(
        "swipe_up" to "apps",
        "swipe_down" to "control",
        "swipe_left" to "next_page",
        "swipe_right" to "previous_page",
        "double_tap" to "edit",
        "long_press" to "edit"
    )
    val gestureLabels = linkedMapOf(
        "swipe_up" to "Свайп вверх",
        "swipe_down" to "Свайп вниз",
        "swipe_left" to "Свайп влево",
        "swipe_right" to "Свайп вправо",
        "double_tap" to "Двойное нажатие",
        "long_press" to "Долгое нажатие"
    )
    val actionLabels = linkedMapOf(
        "none" to "Отключено",
        "apps" to "Каталог приложений",
        "control" to "Центр управления",
        "next_page" to "Следующая страница",
        "previous_page" to "Предыдущая страница",
        "edit" to "Редактирование"
    )

    fun load(context: Context): WorkspaceConfig {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CONFIG, null)
            ?: return WorkspaceConfig()
        return runCatching {
            val json = JSONObject(raw)
            val schema = json.optInt("schema", 1)
            val modulesJson = json.optJSONArray("enabledModules") ?: JSONArray()
            val modules = (0 until modulesJson.length()).map { modulesJson.optString(it) }
                .filter { it in moduleLabels.keys }.toSet() + if (schema < 3) setOf("torch") else emptySet()
            val orderJson = json.optJSONArray("moduleOrder") ?: JSONArray()
            val savedOrder = (0 until orderJson.length()).map { orderJson.optString(it) }
                .filter { it in moduleLabels.keys }.distinct()
            val order = savedOrder + moduleLabels.keys.filterNot { it in savedOrder }
            val sizesJson = json.optJSONObject("moduleSizes") ?: JSONObject()
            val sizes = moduleLabels.keys.associateWith { key -> sizesJson.optInt(key, 1).coerceIn(1, 2) }
            val gesturesJson = json.optJSONObject("gestures") ?: JSONObject()
            val gestures = defaultGestures.mapValues { (key, default) ->
                gesturesJson.optString(key, default).takeIf { it in actionLabels.keys } ?: default
            }
            WorkspaceConfig(
                pageCount = 1,
                enabledModules = modules,
                moduleOrder = order,
                moduleSizes = sizes,
                gestures = gestures
            )
        }.getOrDefault(WorkspaceConfig())
    }

    fun save(context: Context, config: WorkspaceConfig) {
        val modules = JSONArray()
        config.enabledModules.filter { it in moduleLabels.keys }.sorted().forEach(modules::put)
        val order = JSONArray()
        (config.moduleOrder.filter { it in moduleLabels.keys }.distinct() +
            moduleLabels.keys.filterNot { it in config.moduleOrder }).forEach { order.put(it) }
        val sizes = JSONObject()
        moduleLabels.keys.forEach { key -> sizes.put(key, config.moduleSizes[key]?.coerceIn(1, 2) ?: 1) }
        val gestures = JSONObject()
        defaultGestures.keys.forEach { key ->
            gestures.put(key, config.gestures[key]?.takeIf { it in actionLabels.keys } ?: defaultGestures.getValue(key))
        }
        val json = JSONObject()
            .put("schema", 3)
            .put("pageCount", 1)
            .put("enabledModules", modules)
            .put("moduleOrder", order)
            .put("moduleSizes", sizes)
            .put("gestures", gestures)
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(CONFIG, json.toString()).commit()) { "Не удалось сохранить рабочее пространство" }
    }
}
