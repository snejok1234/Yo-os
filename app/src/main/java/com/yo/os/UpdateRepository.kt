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

data class YoRelease(val title:String,val versionName:String?,val versionCode:Int,val notes:String,val apkUrl:String)
object UpdateRepository {
 private const val API="https://api.github.com/repos/snejok1234/Yo-os/releases?per_page=30"
 fun currentVersionCode(context:Context):Int { val p=context.packageManager.getPackageInfo(context.packageName,0); return if(Build.VERSION.SDK_INT>=28)p.longVersionCode.toInt() else @Suppress("DEPRECATION") p.versionCode }
 fun currentVersionName(context:Context):String=context.packageManager.getPackageInfo(context.packageName,0).versionName ?: "—"
 fun fetchReleases():List<YoRelease>{
  val c=(URL(API).openConnection() as HttpURLConnection).apply{connectTimeout=10000;readTimeout=15000;requestMethod="GET";setRequestProperty("Accept","application/vnd.github+json");setRequestProperty("User-Agent","YO-OS-Android-Updater")}
  try{
   if(c.responseCode !in 200..299)error("GitHub вернул HTTP "+c.responseCode)
   val array=JSONArray(c.inputStream.bufferedReader().use{it.readText()})
   return (0 until array.length()).mapNotNull{i->
    val r=array.optJSONObject(i)?:return@mapNotNull null
    val body=r.optString("body","")
    val code=Regex("YOOS_VERSION_CODE=(\\d+)").find(body)?.groupValues?.get(1)?.toIntOrNull()?:return@mapNotNull null
    val name=Regex("YOOS_VERSION_NAME=([^\\r\\n]+)").find(body)?.groupValues?.get(1)?.trim()
    val assets=r.optJSONArray("assets")?:JSONArray();var apk:String?=null
    for(j in 0 until assets.length()){val asset=assets.optJSONObject(j)?:continue;if(asset.optString("name")=="app-release.apk"){apk=asset.optString("browser_download_url");break}}
    val url=apk?:return@mapNotNull null
    val notes=body.lines().filterNot{it.startsWith("YOOS_VERSION_")}.joinToString("\n").trim()
    YoRelease(r.optString("name","YO! OS"),name,code,notes,url)
   }.sortedByDescending { it.versionCode }
  }finally{c.disconnect()}
 }
 fun enqueueDownload(context:Context,release:YoRelease):Long{
  val request=DownloadManager.Request(Uri.parse(release.apkUrl)).setTitle("YO! OS "+(release.versionName?:"update")).setDescription("Загрузка обновления").setMimeType("application/vnd.android.package-archive").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalFilesDir(context,Environment.DIRECTORY_DOWNLOADS,"yo-os-update.apk")
  return (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
 }
 fun openDownloadedInstaller(context:Context,id:Long):Boolean{
  val uri=(context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).getUriForDownloadedFile(id)?:return false
  if(!context.packageManager.canRequestPackageInstalls()){context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.packageName)));return false}
  context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK));return true
 }
}
