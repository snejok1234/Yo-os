package com.yo.os

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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

    fun sendMessage(
        endpoint: String,
        model: String,
        apiKey: String,
        history: List<YoAiMessage>,
        customSystemPrompt: String = "",
        memory: String = ""
    ): String {
        require(endpoint.startsWith("https://")) { "Адрес API должен начинаться с https://" }
        require(model.isNotBlank()) { "Укажи модель" }
        require(apiKey.isNotBlank()) { "Укажи API-ключ" }
        val base = endpoint.trim().trimEnd('/')
        val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        val basePrompt = "Ты YO! AI — интеллектуальный помощник Android-лаунчера YO! OS. Общайся естественно, как внимательный собеседник, а не как строгая командная строка. Пользователь часто пишет на ходу: допускай опечатки, пропущенные буквы, перестановки символов, ошибки автокоррекции, транслитерацию, сленг, сокращения и голосовой ввод с ошибками распознавания. Восстанавливай наиболее вероятный смысл по всему предложению, теме и предыдущим сообщениям. Не придирайся к орфографии, не проси переписать сообщение и не перечисляй исправления. Если смысл достаточно вероятен — сразу отвечай или действуй. Если есть несколько существенно разных трактовок, задай один короткий уточняющий вопрос. Понимай свободные формулировки намерений, а не только точные фразы-команды. Учитывай историю диалога и сохранённую память, не заставляй пользователя повторять уже сказанное. Отвечай по-русски, естественно и по делу. Для локальных действий используй доступные функции приложения; никогда не заявляй, что действие выполнено, если приложение его фактически не выполнило. Перед потенциально опасными, необратимыми действиями или отправкой данных запрашивай подтверждение. Для вопросов о версиях YO! OS используй переданный актуальный контекст релизов; если данных нет, прямо скажи об этом, не выдумывай."
        val fullPrompt = buildString {
            append(basePrompt)
            if (customSystemPrompt.isNotBlank()) append("\n\nПользовательские инструкции:\n").append(customSystemPrompt)
            if (memory.isNotBlank()) append("\n\nДолговременная память о пользователе (используй как контекст, не раскрывай без необходимости):\n").append(memory)
        }
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", fullPrompt))
            history.takeLast(30).filter { it.role == "user" || it.role == "assistant" }
                .forEach { put(JSONObject().put("role", it.role).put("content", it.content)) }
        }
        val body = JSONObject().put("model", model).put("messages", messages).put("temperature", 0.7).toString()
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 60000; doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull()
                error(detail?.takeIf { it.isNotBlank() } ?: "HTTP $status")
            }
            JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                .optString("content").ifBlank { "Модель вернула пустой ответ." }
        } finally {
            connection.disconnect()
        }
    }
}
