package com.yo.os

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

class YoNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        activeNotifications.orEmpty().forEach { onNotificationPosted(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = (extras.getCharSequence("android.bigText")
            ?: extras.getCharSequence("android.text")
            ?: extras.getCharSequence("android.subText"))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        synchronized(LOCK) {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val current = runCatching { JSONArray(prefs.getString(KEY_ITEMS, "[]") ?: "[]") }
                .getOrDefault(JSONArray())
            val next = JSONArray()
            for (index in 0 until current.length()) {
                val item = current.optJSONObject(index) ?: continue
                if (item.optString("key") != sbn.key) next.put(item)
            }
            next.put(JSONObject().apply {
                put("key", sbn.key)
                put("packageName", sbn.packageName)
                put("title", title.take(240))
                put("text", text.take(600))
                put("postedAt", sbn.postTime)
            })
            val trimmed = JSONArray()
            val start = (next.length() - MAX_ITEMS).coerceAtLeast(0)
            for (index in start until next.length()) trimmed.put(next.getJSONObject(index))
            prefs.edit().putString(KEY_ITEMS, trimmed.toString()).apply()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        synchronized(LOCK) {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val current = runCatching { JSONArray(prefs.getString(KEY_ITEMS, "[]") ?: "[]") }
                .getOrDefault(JSONArray())
            val next = JSONArray()
            for (index in 0 until current.length()) {
                val item = current.optJSONObject(index) ?: continue
                if (item.optString("key") != sbn.key) next.put(item)
            }
            prefs.edit().putString(KEY_ITEMS, next.toString()).apply()
        }
    }

    companion object {
        private const val PREFS = "yo_notifications"
        private const val KEY_ITEMS = "items_json"
        private const val MAX_ITEMS = 40
        private val LOCK = Any()
    }
}
