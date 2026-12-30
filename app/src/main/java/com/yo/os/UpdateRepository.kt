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
    private const val API = "https://api.github.com/repos/snejok1234/Yo-os/releases?per_page=50"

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
            return (0 until array.length()).mapNotNull { index ->
                val release = array.optJSONObject(index) ?: return@mapNotNull null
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

    fun releaseContext(releases: List<YoRelease>, installedName: String, installedCode: Int): String =
        buildString {
            append("Актуальные сведения о версиях YO! OS. Установлена версия ")
            append(installedName).append(" (versionCode ").append(installedCode).append(").")
            releases.take(12).forEach { release ->
                append("\\n\\n").append(release.versionName ?: release.title)
                    .append(" (versionCode ").append(release.versionCode).append("):\\n")
                append(release.notes.ifBlank { "Описание изменений не опубликовано." })
            }
            append("\\n\\nИспользуй эти данные для вопросов об обновлениях и истории версий. Не выдумывай изменения, которых нет в списке.")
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
        val uri = (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).getUriForDownloadedFile(id) ?: return false
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
            return false
        }
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
