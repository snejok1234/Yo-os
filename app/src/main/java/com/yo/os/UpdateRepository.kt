package com.yo.os

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class YoRelease(val title: String, val versionName: String?, val versionCode: Int, val notes: String, val apkUrl: String)

object UpdateRepository {
    private const val API = "https://api.github.com/repos/snejok1234/Yo-os/releases?per_page=100"

    fun currentVersionCode(context: Context): Int {
        val p = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) p.longVersionCode.toInt() else @Suppress("DEPRECATION") p.versionCode
    }

    fun currentVersionName(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—"

    fun fetchReleases(): List<YoRelease> {
        val connection = (URL(API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 20000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "YO-OS-Android-Updater")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) error("GitHub вернул HTTP $status")
            val array = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            val orderedReleases = (0 until array.length())
                .mapNotNull { array.optJSONObject(it) }
                .sortedByDescending { it.optString("published_at", "") }
            return orderedReleases.mapNotNull { release ->
                if (release.optBoolean("draft", false)) return@mapNotNull null
                val body = release.optString("body", "")
                val versionCode = Regex("(?m)^YOOS_VERSION_CODE=(\\d+)\\s*$")
                    .find(body)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                val versionName = Regex("(?m)^YOOS_VERSION_NAME=([^\\r\\n]+)")
                    .find(body)?.groupValues?.get(1)?.trim()
                val assets = release.optJSONArray("assets") ?: JSONArray()
                var apkUrl: String? = null
                for (assetIndex in 0 until assets.length()) {
                    val asset = assets.optJSONObject(assetIndex) ?: continue
                    if (asset.optString("name") == "app-release.apk" &&
                        asset.optString("state", "uploaded") == "uploaded") {
                        apkUrl = asset.optString("browser_download_url").takeIf { it.startsWith("https://") }
                        break
                    }
                }
                val url = apkUrl ?: return@mapNotNull null
                val notes = body.lineSequence()
                    .filterNot { it.startsWith("YOOS_VERSION_NAME=") || it.startsWith("YOOS_VERSION_CODE=") }
                    .joinToString("\n").trim()
                YoRelease(release.optString("name", "YO! OS"), versionName, versionCode, notes, url)
            }
                .sortedByDescending { it.versionCode }
                // Keep only the newest release entry for each app version; CI build numbers are not app versions.
                .distinctBy { it.versionCode }
        } finally {
            connection.disconnect()
        }
    }

    fun localReleaseNotes(versionCode: Int): String = when (versionCode) {
        41 -> "• Исправлен запуск YO! VOICE: добавлена отдельная кнопка запуска и понятный запрос разрешения на микрофон.\n• Убрано ошибочное обязательное требование разрешения на отображение поверх других приложений — оно не нужно для фонового прослушивания.\n• Добавлена диагностика ошибок распознавания в постоянном уведомлении; сервис сообщает, если Android не может распознавать речь.\n• Исправлена инициализация синтеза речи и очередь ответов до готовности голосового движка.\n• Настройки сетки категорий и размера карточек теперь управляют реальным расположением и размерами карточек."\n        40 -> "• Добавлен экспериментальный YO! VOICE и базовые голосовые команды.\n• Добавлен переключатель фонарика.\n• Добавлена сетка категорий рабочего стола; в версии 3.8.1 настройки количества колонок и размеров карточек подключены к фактическому макету.\n• Улучшена обработка Android-виджетов."
        39 -> "• Рабочий стол стал единым вертикально прокручиваемым пространством: все категории находятся на одной странице.\n• Убраны дополнительные секторы и собственные жесты YO! OS — навигация Android остаётся стандартной.\n• Кнопка добавления Android-виджетов стала заметнее, а ошибки открытия системного выбора теперь показываются явно.\n• Удалён непонятный модуль статистики экранного времени.\n• Центр управления расширен отдельными регуляторами громкости музыки, звонка и будильника, а также быстрыми системными переходами.\n• Окно «Что нового» показывает фактическую установленную версию и изменения текущего выпуска."
        38 -> "• Полноэкранные настройки YO! AI с разделами подключения, поведения, памяти, голоса и платформ.\n• Добавлена проверка подключения к Chat Completions API и настройка Temperature.\n• Добавлен адаптивный YO! AI Web/PWA-клиент для iOS, Windows, macOS, Linux и Android-браузеров.\n• Добавлена публикация веб-клиента через GitHub Pages."
        else -> "Исправления стабильности, интерфейса и системных компонентов YO! OS."
    }
    fun releaseContext(releases: List<YoRelease>, installedName: String, installedCode: Int): String =
        buildString {
            append("Актуальные сведения о версиях YO! OS. Установлена версия ")
            append(installedName).append(" (versionCode ").append(installedCode).append(").")
            releases.take(12).forEach { release ->
                append("\n\n").append(release.versionName ?: release.title)
                    .append(" (versionCode ").append(release.versionCode).append("):\n")
                append(release.notes.ifBlank { "Описание изменений не опубликовано." })
            }
            append("\n\nИспользуй эти данные для вопросов об обновлениях и истории версий. Не выдумывай изменения, которых нет в списке.")
        }

    fun enqueueDownload(context: Context, release: YoRelease): Long {
        val request = DownloadManager.Request(Uri.parse(release.apkUrl))
            .setTitle("YO! OS " + (release.versionName ?: "update"))
            .setDescription("Загрузка обновления")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "yo-os-update.apk")
        return (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
    }

    fun openDownloadedInstaller(context: Context, id: Long): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query().setFilterById(id))
        val status: Int
        val reason: Int
        cursor.use {
            if (it == null || !it.moveToFirst()) {
                android.widget.Toast.makeText(context, "Загрузка не найдена. Скачай обновление ещё раз.", android.widget.Toast.LENGTH_LONG).show()
                return false
            }
            status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
        }
        if (status != DownloadManager.STATUS_SUCCESSFUL) {
            val message = when (status) {
                DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED -> "Загрузка ещё не завершена. Подожди уведомления о завершении."
                DownloadManager.STATUS_FAILED -> "Не удалось скачать APK (код ошибки $reason). Проверь интернет и попробуй снова."
                else -> "Файл обновления пока недоступен."
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
            return false
        }
        val uri = manager.getUriForDownloadedFile(id)
        if (uri == null) {
            android.widget.Toast.makeText(context, "Скачанный APK не найден. Запусти загрузку ещё раз.", android.widget.Toast.LENGTH_LONG).show()
            return false
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            android.widget.Toast.makeText(context, "Разреши установку приложений для YO! OS, затем снова нажми «Установить APK».", android.widget.Toast.LENGTH_LONG).show()
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
