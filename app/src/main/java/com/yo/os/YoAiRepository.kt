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

data class YoAiMessage(val role:String,val content:String)
object YoAiRepository {
 private const val PREFS="yo_ai"; private const val KEY_PREF="encrypted_api_key"; private const val KEY_ALIAS="yo_ai_api_key_v1"
 private fun key():SecretKey{
  val store=java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  (store.getKey(KEY_ALIAS,null) as? SecretKey)?.let{return it}
  val gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
  gen.init(KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
  return gen.generateKey()
 }
 fun saveApiKey(context:Context,value:String){
  val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
  if(value.isBlank()){p.edit().remove(KEY_PREF).apply();return}
  val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key())
  p.edit().putString(KEY_PREF,Base64.encodeToString(c.iv+c.doFinal(value.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP)).apply()
 }
 fun getApiKey(context:Context):String{
  val value=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString(KEY_PREF,null)?:return ""
  return runCatching{val b=Base64.decode(value,Base64.NO_WRAP);require(b.size>12);val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,b.copyOfRange(0,12)));String(c.doFinal(b.copyOfRange(12,b.size)),Charsets.UTF_8)}.getOrDefault("")
 }
 fun sendMessage(endpoint:String,model:String,apiKey:String,history:List<YoAiMessage>):String{
  require(endpoint.startsWith("https://")){"Адрес API должен начинаться с https://"};require(model.isNotBlank()){"Укажи модель"};require(apiKey.isNotBlank()){"Укажи API-ключ"}
  val base=endpoint.trim().trimEnd('/');val url=if(base.endsWith("/chat/completions"))base else "$base/chat/completions"
  val msgs=JSONArray().apply{
   put(JSONObject().put("role","system").put("content","Ты YO! AI — помощник Android-лаунчера YO! OS. Отвечай по-русски, ясно и по делу. Локальные команды «открой [приложение]», «настройки», «библиотека» выполняются приложением. Не утверждай, что выполнил действие, если оно не было выполнено."))
   history.takeLast(24).filter{it.role=="user"||it.role=="assistant"}.forEach{put(JSONObject().put("role",it.role).put("content",it.content))}
  }
  val body=JSONObject().put("model",model).put("messages",msgs).put("temperature",0.7).toString()
  val c=(URL(url).openConnection() as HttpURLConnection).apply{requestMethod="POST";connectTimeout=20000;readTimeout=60000;doOutput=true;setRequestProperty("Authorization","Bearer $apiKey");setRequestProperty("Content-Type","application/json; charset=utf-8");setRequestProperty("Accept","application/json")}
  return try{
   c.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))}
   val status=c.responseCode;val stream=if(status in 200..299)c.inputStream else c.errorStream
   val raw=stream?.bufferedReader()?.use{it.readText()}.orEmpty()
   if(status !in 200..299){val detail=runCatching{JSONObject(raw).optJSONObject("error")?.optString("message")}.getOrNull();error(detail?.takeIf{it.isNotBlank()}?:"HTTP $status")}
   JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").ifBlank{"Модель вернула пустой ответ."}
  }finally{c.disconnect()}
 }
}
