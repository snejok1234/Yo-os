package com.yo.os

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class YoAiProfile(
    val id: String,
    val name: String,
    val endpoint: String,
    val model: String,
    val apiKey: String
)

object YoAiProfileRepository {
    private const val PREFS = "yo_ai_profiles"
    private const val DATA = "profiles"
    private const val ACTIVE = "active_profile"
    private const val KEY_ALIAS = "yo_ai_profiles_key_v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private fun encrypt(value: String): String {
        if (value.isBlank()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String = if (value.isBlank()) "" else runCatching {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        require(bytes.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }.getOrDefault("")

    fun load(context: Context): List<YoAiProfile> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(DATA, "[]") ?: "[]"
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("id")
            if (id.isBlank()) return@mapNotNull null
            YoAiProfile(id, item.optString("name"), item.optString("endpoint"),
                item.optString("model"), decrypt(item.optString("key")))
        }
    }.getOrDefault(emptyList())

    fun activeId(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ACTIVE, "") ?: ""

    fun active(context: Context): YoAiProfile? = load(context).firstOrNull { it.id == activeId(context) }

    fun save(context: Context, profile: YoAiProfile, activate: Boolean = true) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = load(context).filterNot { it.id == profile.id }.toMutableList()
        current.add(profile)
        val array = JSONArray()
        current.forEach { item ->
            array.put(JSONObject().put("id", item.id).put("name", item.name)
                .put("endpoint", item.endpoint).put("model", item.model).put("key", encrypt(item.apiKey)))
        }
        prefs.edit().putString(DATA, array.toString()).apply()
        if (activate) prefs.edit().putString(ACTIVE, profile.id).apply()
    }

    fun activate(context: Context, id: String): YoAiProfile? {
        val profile = load(context).firstOrNull { it.id == id } ?: return null
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ACTIVE, id).apply()
        return profile
    }

    fun delete(context: Context, id: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val remaining = load(context).filterNot { it.id == id }
        val array = JSONArray()
        remaining.forEach { item ->
            array.put(JSONObject().put("id", item.id).put("name", item.name)
                .put("endpoint", item.endpoint).put("model", item.model).put("key", encrypt(item.apiKey)))
        }
        val editor = prefs.edit().putString(DATA, array.toString())
        if (activeId(context) == id) editor.putString(ACTIVE, remaining.firstOrNull()?.id ?: "")
        editor.apply()
    }
}
