package com.yo.os

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class Category(
    val id: String,
    val name: String,
    val color: Int,
    val parentId: String? = null,
    val order: Int = 0,
    val hidden: Boolean = false,
    val pinned: Boolean = false,
    val size: Int = 1,
    val page: Int = 0,
    val iconKey: String = "folder",
    val appPackages: Set<String> = emptySet()
)

object CategoryDefaults {
    val names = listOf(
        "Банки", "Мессенджеры", "Музыка", "Маркетплейсы",
        "Поиск", "Жизнь", "Работа", "Развлечения", "Инструменты"
    )
    val colors = listOf(
        0xFFA855F7.toInt(), 0xFFFF851B.toInt(), 0xFF22D3EE.toInt(),
        0xFFE879F9.toInt(), 0xFF60A5FA.toInt(), 0xFF34D399.toInt(),
        0xFFFACC15.toInt(), 0xFFFB7185.toInt(), 0xFF9CA3AF.toInt()
    )
}

class CategoryManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("yo_categories", Context.MODE_PRIVATE)

    fun load(apps: List<Launchable>): List<Category> {
        val raw = prefs.getString("categories_json", null)
        val parsed = if (raw.isNullOrBlank()) {
            null
        } else {
            runCatching { parse(raw) }.getOrNull()
        }
        val categories = parsed ?: defaultCategories()
        if (parsed == null) {
            // Recover from a damaged or unsupported local category payload instead of crashing the launcher.
            return categorizeApps(categories, apps)
        }
        return categories
    }

    fun save(categories: List<Category>) {
        val array = JSONArray()
        categories.forEach { category ->
            array.put(JSONObject().apply {
                put("id", category.id)
                put("name", category.name)
                put("color", category.color)
                put("parentId", category.parentId ?: "")
                put("order", category.order)
                put("hidden", category.hidden)
                put("pinned", category.pinned)
                put("size", category.size)
                put("page", category.page)
                put("iconKey", category.iconKey)
                put("appPackages", JSONArray(category.appPackages.toList()))
            })
        }
        prefs.edit().putString("categories_json", array.toString()).apply()
    }

    fun exportJson(categories: List<Category>): String = JSONObject().apply {
        put("schema", 1)
        put("categories", JSONArray(categories.map { category ->
            JSONObject().apply {
                put("id", category.id)
                put("name", category.name)
                put("color", category.color)
                put("parentId", category.parentId ?: "")
                put("order", category.order)
                put("hidden", category.hidden)
                put("pinned", category.pinned)
                put("size", category.size)
                put("page", category.page)
                put("iconKey", category.iconKey)
                put("appPackages", JSONArray(category.appPackages.toList()))
            }
        }))
    }.toString(2)

    fun importJson(json: String): List<Category> {
        val root = JSONObject(json)
        val array = root.optJSONArray("categories") ?: throw IllegalArgumentException("Missing categories")
        return parseArray(array)
    }

    private fun defaultCategories(): List<Category> =
        CategoryDefaults.names.mapIndexed { index, name ->
            Category(
                id = "default-${index + 1}",
                name = name,
                color = CategoryDefaults.colors[index],
                order = index,
                page = 0,
                pinned = name == "Банки" || name == "Мессенджеры" || name == "Поиск"
            )
        }

    fun categorizeApps(categories: List<Category>, apps: List<Launchable>): List<Category> =
        categories.map { category ->
            if (category.appPackages.isNotEmpty()) category
            else {
                val matches = apps.filter { app ->
                    val text = "${app.label} ${app.packageName}".lowercase()
                    when (category.name) {
                        "Банки" -> text.matchesBank()
                        "Мессенджеры" -> text.matchesMessenger()
                        "Музыка" -> text.matchesMusic()
                        "Маркетплейсы" -> text.matchesMarket()
                        "Поиск" -> text.matchesSearch()
                        "Работа" -> text.matchesWork()
                        "Развлечения" -> text.matchesEntertainment()
                        "Инструменты" -> text.matchesTools()
                        else -> false
                    }
                }.map { it.packageName }.toSet()
                category.copy(appPackages = matches)
            }
        }.also { save(it) }

    private fun parse(raw: String): List<Category> =
        if (raw.trimStart().startsWith("[")) {
            parseArray(JSONArray(raw))
        } else {
            parseArray(JSONObject(raw).optJSONArray("categories") ?: JSONArray())
        }

    private fun parseArray(array: JSONArray): List<Category> =
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").trim()
            val name = item.optString("name").trim()
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            val packages = item.optJSONArray("appPackages") ?: JSONArray()
            val packageSet = (0 until packages.length()).mapNotNull { packages.optString(it).takeIf(String::isNotBlank) }.toSet()
            Category(
                id = id,
                name = name.take(60),
                color = item.optInt("color"),
                parentId = item.optString("parentId").trim().takeIf { it.isNotBlank() && it != id },
                order = item.optInt("order").coerceAtLeast(0),
                hidden = item.optBoolean("hidden"),
                pinned = item.optBoolean("pinned"),
                size = item.optInt("size", 1).coerceIn(1, 3),
                page = item.optInt("page", 0).coerceIn(0, 11),
                iconKey = item.optString("iconKey", "folder").take(40),
                appPackages = packageSet
            )
        }.distinctBy { it.id }.sortedWith(compareBy<Category> { it.page }.thenBy { it.order })
}

private fun String.matchesBank() =
    Regex("(bank|sber|tinkoff|vbank|alfabank|банк|credit|pay)").containsMatchIn(this)

private fun String.matchesMessenger() =
    Regex("(telegram|whatsapp|messenger|discord|slack|teams|чат|viber|vk)").containsMatchIn(this)

private fun String.matchesMusic() =
    Regex("(music|spotify|deezer|yandex.music|музык|sound|bandcamp|youtube.music)").containsMatchIn(this)

private fun String.matchesMarket() =
    Regex("(market|shop|store|ozon|wildberries|aliexpress|amazon|авито|авито)").containsMatchIn(this)

private fun String.matchesSearch() =
    Regex("(chrome|browser|firefox|opera|search|поиск|browser|yandex|google)").containsMatchIn(this)

private fun String.matchesWork() =
    Regex("(office|docs|document|excel|word|drive|notion|zoom|meet|calendar|mail|почт|работ)").containsMatchIn(this)

private fun String.matchesEntertainment() =
    Regex("(youtube|game|игр|cinema|netflix|kinopoisk|twitch|video|gallery)").containsMatchIn(this)

private fun String.matchesTools() =
    Regex("(camera|settings|calculator|clock|clock|files|файл|настрой|календар|компас|download|phone|contacts)").containsMatchIn(this)
