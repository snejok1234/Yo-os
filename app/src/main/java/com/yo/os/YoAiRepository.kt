package com.yo.os

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class YoAiMessage(val role: String, val content: String)

object YoAiRepository {
    private const val PREFS = "yo_ai"
    private const val KEY_PREF = "encrypted_api_key"
    private const val KEY_ALIAS = "yo_ai_api_key_v1"
    private const val HISTORY_PREF = "chat_history"
    private const val PROMPT_PREF = "system_prompt"
    private const val MEMORY_PREF = "long_term_memory"

    private fun key(): SecretKey {
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return gen.generateKey()
    }

    fun saveApiKey(context: Context, value: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (value.isBlank()) { prefs.edit().remove(KEY_PREF).apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        prefs.edit().putString(KEY_PREF, Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)).apply()
    }

    fun getApiKey(context: Context): String {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PREF, null) ?: return ""
        return runCatching {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            require(bytes.size > 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun getSystemPrompt(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PROMPT_PREF, "") ?: ""

    fun saveSystemPrompt(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PROMPT_PREF, value).apply()
    }

    fun getMemory(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(MEMORY_PREF, "") ?: ""

    fun saveMemory(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(MEMORY_PREF, value).apply()
    }

    fun loadMessages(context: Context): List<YoAiMessage> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(HISTORY_PREF, "[]") ?: "[]"
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val role = item.optString("role")
            val content = item.optString("content")
            if ((role == "user" || role == "assistant") && content.isNotBlank()) YoAiMessage(role, content) else null
        }.takeLast(100)
    }.getOrDefault(emptyList())

    fun saveMessages(context: Context, messages: List<YoAiMessage>) {
        val array = JSONArray()
        messages.takeLast(100).forEach { message ->
            array.put(JSONObject().put("role", message.role).put("content", message.content))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(HISTORY_PREF, array.toString()).apply()
    }

    private fun systemPrompt(customSystemPrompt: String, memory: String): String = buildString {
        append("Ты YO! AI — интеллектуальный помощник Android-лаунчера YO! OS. Общайся естественно, как внимательный собеседник, а не как строгая командная строка. Пользователь часто пишет на ходу: допускай опечатки, пропущенные буквы, перестановки символов, ошибки автокоррекции, транслитерацию, сленг, сокращения и голосовой ввод с ошибками распознавания. Восстанавливай наиболее вероятный смысл по всему предложению, теме и предыдущим сообщениям. Не придирайся к орфографии, не проси переписать сообщение и не перечисляй исправления. Если смысл достаточно вероятен — сразу отвечай или действуй. Если есть несколько существенно разных трактовок, задай один короткий уточняющий вопрос. Понимай свободные формулировки намерений, а не только точные фразы-команды. Учитывай историю диалога и сохранённую память, не заставляй пользователя повторять уже сказанное. Отвечай по-русски, естественно и по делу. Для действий на телефоне используй предоставленные функции. Вызывай функцию, когда пользователь явно просит выполнить соответствующее действие. Не утверждай, что действие выполнено, пока функция не вернула успешный результат. Если инструмент сообщает неоднозначность — уточни выбор. Не выполняй отправку сообщений, платежи, удаление данных или другие внешние/необратимые действия без отдельного подтверждения. Для вопросов о версиях YO! OS используй переданный актуальный контекст релизов; если данных нет, прямо скажи об этом, не выдумывай.")
        if (customSystemPrompt.isNotBlank()) append("\n\nПользовательские инструкции:\n").append(customSystemPrompt)
        if (memory.isNotBlank()) append("\n\nДолговременная память о пользователе (используй как контекст, не раскрывай без необходимости):\n").append(memory)
    }

    private fun tools(): JSONArray = JSONArray().apply {
        put(tool("open_app", "Найти и открыть установленное приложение по его названию или разговорному обозначению.",
            stringProperty("Название приложения, например Telegram или телега.")))
        put(tool("open_settings", "Открыть настройки YO! OS.", JSONObject().put("type", "object").put("properties", JSONObject()).put("additionalProperties", false)))
        put(tool("open_app_library", "Открыть библиотеку установленных приложений.", JSONObject().put("type", "object").put("properties", JSONObject()).put("additionalProperties", false)))
        put(tool("get_date_time", "Получить текущие системные дату, время и часовой пояс телефона.", JSONObject().put("type", "object").put("properties", JSONObject()).put("additionalProperties", false)))
        put(tool("list_apps", "Получить список установленных приложений, доступных для запуска.", JSONObject().put("type", "object").put("properties", JSONObject()).put("additionalProperties", false)))
    }

    private fun stringProperty(description: String) = JSONObject()
        .put("type", "object")
        .put("properties", JSONObject().put("query", JSONObject().put("type", "string").put("description", description)))
        .put("required", JSONArray().put("query"))
        .put("additionalProperties", false)

    private fun tool(name: String, description: String, parameters: JSONObject) = JSONObject()
        .put("type", "function")
        .put("function", JSONObject().put("name", name).put("description", description).put("parameters", parameters))

    private fun apiUrl(endpoint: String): String {
        val normalized = endpoint.trim().trimEnd('/')
        val uri = java.net.URI(normalized)
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
            "Адрес API должен быть корректным HTTPS-адресом"
        }
        require(uri.userInfo == null && uri.query == null && uri.fragment == null) {
            "В адресе API не должно быть логина, пароля, параметров или фрагмента"
        }
        return if (normalized.endsWith("/chat/completions")) normalized else "$normalized/chat/completions"
    }

    private fun post(
        url: String,
        apiKey: String,
        model: String,
        messages: JSONArray,
        useTools: Boolean,
        temperature: Double = 0.7
    ): JSONObject {
        val payload = JSONObject().put("model", model).put("messages", messages).put("temperature", temperature.coerceIn(0.0, 2.0))
        if (useTools) payload.put("tools", tools()).put("tool_choice", "auto")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 90000; doOutput = true
            useCaches = false
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull()
                error((detail?.takeIf { it.isNotBlank() } ?: "HTTP $status").take(600))
            }
            val body = runCatching { JSONObject(raw) }
                .getOrElse { error("API вернул некорректный JSON-ответ") }
            body.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                ?: error("API вернул ответ без сообщения. Проверь совместимость endpoint и модели.")
        } finally {
            connection.disconnect()
        }
    }

    suspend fun sendAgentMessage(
        endpoint: String,
        model: String,
        apiKey: String,
        history: List<YoAiMessage>,
        customSystemPrompt: String = "",
        memory: String = "",
        temperature: Double = 0.7,
        executeTool: suspend (String, JSONObject) -> String
    ): String {
        val url = apiUrl(endpoint)
        require(model.isNotBlank()) { "Укажи модель" }
        require(apiKey.isNotBlank()) { "Укажи API-ключ" }
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt(customSystemPrompt, memory)))
            history.takeLast(30).filter { it.role == "user" || it.role == "assistant" }
                .forEach { put(JSONObject().put("role", it.role).put("content", it.content)) }
        }
        repeat(5) {
            val response = withContext(Dispatchers.IO) { post(url, apiKey, model, messages, true, temperature) }
            val calls = response.optJSONArray("tool_calls")
            if (calls == null || calls.length() == 0) {
                return response.optString("content").ifBlank { "Модель вернула пустой ответ." }
            }
            messages.put(response)
            for (index in 0 until calls.length()) {
                val call = calls.optJSONObject(index) ?: continue
                val function = call.optJSONObject("function") ?: continue
                val name = function.optString("name")
                val arguments = runCatching { JSONObject(function.optString("arguments", "{}")) }.getOrDefault(JSONObject())
                val result = runCatching { executeTool(name, arguments) }
                    .getOrElse { "Ошибка выполнения действия: ${it.message ?: "неизвестная ошибка"}" }
                messages.put(JSONObject()
                    .put("role", "tool")
                    .put("tool_call_id", call.optString("id"))
                    .put("content", result))
            }
        }
        return "Я выполнил доступные действия, но модель не завершила ответ. Сформулируй следующий шаг."
    }

    fun sendMessage(
        endpoint: String,
        model: String,
        apiKey: String,
        history: List<YoAiMessage>,
        customSystemPrompt: String = "",
        memory: String = ""
    ): String {
        val url = apiUrl(endpoint)
        require(model.isNotBlank()) { "Укажи модель" }
        require(apiKey.isNotBlank()) { "Укажи API-ключ" }
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt(customSystemPrompt, memory)))
            history.takeLast(30).filter { it.role == "user" || it.role == "assistant" }
                .forEach { put(JSONObject().put("role", it.role).put("content", it.content)) }
        }
        val response = post(url, apiKey, model, messages, false)
        return response.optString("content").ifBlank { "Модель вернула пустой ответ." }
    }
}
