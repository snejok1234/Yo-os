package com.yo.os

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class YoVoiceWakeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var overlay: TextView? = null
    private var awaitingCommand = false
    private var awaitingTimer = false
    private var restarting = false
    private var torchEnabled = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // Floating status overlay is optional; the foreground notification keeps the service observable.
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }
        showOverlay("YO! • слушаю")
        tts = TextToSpeech(applicationContext) { status ->
            val engine = tts
            if (status != TextToSpeech.SUCCESS || engine == null) {
                ttsReady = false
                updateOverlay("YO! • синтез речи недоступен")
                return@TextToSpeech
            }
            val russianResult = runCatching { engine.setLanguage(Locale("ru", "RU")) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (russianResult == TextToSpeech.LANG_MISSING_DATA ||
                russianResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                val russianVoice = runCatching {
                    engine.voices?.firstOrNull { it.locale.language.equals("ru", ignoreCase = true) }
                }.getOrNull()
                if (russianVoice != null) {
                    engine.voice = russianVoice
                } else {
                    ttsReady = false
                    updateOverlay("YO! • установи русский голос в настройках Android")
                    return@TextToSpeech
                }
            }
            engine.setSpeechRate(1.0f)
            ttsReady = true
            updateOverlay("YO! • голос готов, слушаю")
            pendingSpeech?.also {
                pendingSpeech = null
                speak(it)
            }
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
            stopSelf()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateOverlay("YO! • распознавание речи недоступно")
            updateNotification("Распознавание речи недоступно на этом устройстве")
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
            stopSelf()
            return
        }
        recognizer = if (Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        } else {
            SpeechRecognizer.createSpeechRecognizer(this)
        }
        recognizer?.setRecognitionListener(listener)
        listen()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: android.os.Bundle?) = updateOverlay(
            if (awaitingCommand) "YO! • жду команду" else "YO! • слушаю «Йоу»"
        )
        override fun onBeginningOfSpeech() = updateOverlay("YO! • распознаю")
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) {
            val message = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет разрешения на микрофон"
                SpeechRecognizer.ERROR_AUDIO -> "Ошибка аудиозаписи"
                SpeechRecognizer.ERROR_CLIENT -> "Ошибка службы распознавания"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Нет сети для распознавания"
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Не расслышал — слушаю снова"
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Распознавание занято"
                else -> "Ошибка распознавания: $error"
            }
            updateOverlay("YO! • $message")
            updateNotification(message)
            scheduleListen(when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 5000
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> 1800
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 3000
                else -> 900
            })
        }
        override fun onResults(results: android.os.Bundle?) {
            val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull().orEmpty().lowercase(Locale("ru", "RU")).trim()
            val normalized = phrase.replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
            val wake = normalized.startsWith("йоу") || normalized.startsWith("yo")
            if (awaitingCommand || wake) {
                val command = if (awaitingCommand && !wake) normalized else
                    normalized.replaceFirst(Regex("^(йоу|yo)[, ]*"), "").trim()
                if (command.isBlank()) {
                    awaitingCommand = true
                    speak("Слушаю")
                    updateOverlay("YO! • говори команду")
                    scheduleListen(350)
                } else {
                    awaitingCommand = false
                    handleCommand(command)
                }
            } else {
                scheduleListen(350)
            }
        }
        override fun onPartialResults(partialResults: android.os.Bundle?) {}
        override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
    }

    private fun listen() {
        if (recognizer == null || restarting) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching { recognizer?.startListening(intent) }
            .onFailure { scheduleListen(1200) }
    }

    private fun scheduleListen(delay: Long) {
        if (restarting) return
        restarting = true
        handler.postDelayed({
            restarting = false
            listen()
        }, delay)
    }

    private fun handleCommand(command: String) {
        if (awaitingTimer) {
            awaitingTimer = false
            setTimer(command)
            return
        }
        updateOverlay("YO! • $command")
        val appQuery = command.replaceFirst(Regex("^(открой|открыть|запусти|запустить|включи|включить)\\s+"), "").trim()
        when {
            command.contains("фонарик") || command.contains("вспышк") -> {
                toggleTorch(
                    command.contains("выключ") || command.contains("отключ") || command.contains("погаси")
                )
            }
            command.contains("вайфай") || command.contains("wi-fi") || command.contains("wi fi") ->
                openSystemAction(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS), "Открываю настройки Wi-Fi")
            command.contains("bluetooth") || command.contains("блютуз") ->
                openSystemAction(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS), "Открываю Bluetooth")
            command.contains("таймер") -> setTimer(command)
            command.startsWith("открой") || command.startsWith("открыть") ||
                command.startsWith("запусти") || command.startsWith("запустить") ||
                command.startsWith("включи") || command.startsWith("включить") -> {
                if (launchInstalledApp(appQuery)) {
                    speak("Открываю")
                    scheduleListen(1200)
                } else askAi(command)
            }
            else -> askAi(command)
        }
    }

    private fun openSystemAction(intent: Intent, response: String) {
        runCatching {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onSuccess { speak(response) }
            .onFailure { speak("Не удалось открыть этот раздел") }
        scheduleListen(1200)
    }

    private fun setTimer(command: String) {
        val normalized = command.lowercase(Locale("ru", "RU"))
        val durationMatches = Regex("(\\d+)\\s*(час(?:а|ов)?|ч\\.?|минут(?:у|ы)?|мин\\.?|секунд(?:у|ы)?|сек\\.?)")
            .findAll(normalized)
            .toList()
        var seconds = durationMatches.sumOf { match ->
            val value = match.groupValues[1].toIntOrNull() ?: 0
            val unit = match.groupValues[2]
            value * when {
                unit.startsWith("час") || unit.startsWith("ч") -> 3600
                unit.startsWith("сек") -> 1
                else -> 60
            }
        }
        if (seconds == 0) {
            seconds = when {
                normalized.contains("полчаса") -> 1800
                Regex("\\bчас\\b").containsMatchIn(normalized) -> 3600
                else -> Regex("\\d+").find(normalized)?.value?.toIntOrNull()?.times(60) ?: 0
            }
        }
        if (seconds <= 0) {
            speak("На сколько поставить таймер?")
            awaitingTimer = true
            awaitingCommand = true
            scheduleListen(900)
            return
        }
        openSystemAction(
            Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, seconds.coerceAtMost(86400))
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false),
            "Ставлю таймер"
        )
    }

    private fun launchInstalledApp(query: String): Boolean {
        if (query.isBlank()) return false
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = packageManager.queryIntentActivities(intent, 0).firstOrNull { item ->
            val label = runCatching { item.loadLabel(packageManager).toString() }.getOrDefault("")
            label.contains(query, ignoreCase = true) || query.contains(label, ignoreCase = true)
        } ?: return false
        val launch = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false
        return runCatching {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    private fun toggleTorch(forceOff: Boolean) {
        runCatching {
            val manager = getSystemService(android.hardware.camera2.CameraManager::class.java)
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val info = manager.getCameraCharacteristics(id)
                info.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    info.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) ==
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK
            } ?: error("Вспышка недоступна")
            torchEnabled = !forceOff
            manager.setTorchMode(cameraId, torchEnabled)
            speak(if (torchEnabled) "Фонарик включён" else "Фонарик выключен")
        }.onFailure { speak("Не удалось управлять фонариком") }
        scheduleListen(900)
    }

    private fun askAi(command: String) {
        val profile = YoAiProfileRepository.active(this)
        if (profile == null || profile.apiKey.isBlank()) {
            speak("Подключи модель в настройках YO! AI")
            updateOverlay("YO! • нужен профиль AI")
            scheduleListen(1200)
            return
        }
        scope.launch {
            val answer = runCatching {
                YoAiRepository.sendAgentMessage(
                            endpoint = profile.endpoint,
                            model = profile.model,
                            apiKey = profile.apiKey,
                            history = listOf(YoAiMessage("user", command)),
                            customSystemPrompt = YoAiRepository.getSystemPrompt(this@YoVoiceWakeService),
                            memory = YoAiRepository.getMemory(this@YoVoiceWakeService)
                        ) { name, args ->
                            when (name) {
                                "open_app" -> if (launchInstalledApp(args.optString("query"))) "Приложение открыто" else "Приложение не найдено"
                                "open_settings", "open_app_library" -> {
                                    startActivity(Intent(this@YoVoiceWakeService, LauncherActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                                    "YO! OS открыт"
                                }
                                "get_date_time" -> SimpleDateFormat("d MMMM, HH:mm", Locale("ru", "RU")).format(Date())
                                "list_apps" -> packageManager.queryIntentActivities(
                                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
                                ).take(60).joinToString { it.loadLabel(packageManager).toString() }
                                else -> "Неизвестная команда"
                            }
                        }
            }.getOrElse { "Не удалось выполнить запрос: ${it.message ?: "ошибка"}" }
            speak(answer)
            updateOverlay("YO! • готов")
            scheduleListen(1400)
        }
    }

    private fun speak(text: String) {
        val message = text.trim().take(500)
        if (message.isBlank()) return
        val engine = tts
        if (!ttsReady || engine == null) {
            pendingSpeech = message
            return
        }
        val result = runCatching {
            engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "yo-voice-${System.currentTimeMillis()}")
        }.getOrDefault(TextToSpeech.ERROR)
        if (result == TextToSpeech.ERROR) {
            pendingSpeech = message
            updateOverlay("YO! • не удалось запустить голосовой ответ")
        }
    }

    private fun showOverlay(text: String) {
        if (!android.provider.Settings.canDrawOverlays(this)) return
        runCatching {
            val manager = getSystemService(WINDOW_SERVICE) as WindowManager
            val view = TextView(this).apply {
                setTextColor(android.graphics.Color.WHITE)
                textSize = 12f
                setPadding(22, 12, 22, 12)
                this.text = text
                setBackgroundColor(android.graphics.Color.argb(225, 28, 24, 35))
                elevation = 12f
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = 48
            }
            manager.addView(view, params)
            overlay = view
        }
    }

    private fun updateOverlay(text: String) {
        handler.post { overlay?.text = text }
    }

    private fun updateNotification(status: String) {
        handler.post {
            runCatching {
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(status))
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "YO! VOICE", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String = "Скажи «Йоу», чтобы вызвать помощника"): Notification {
        val stopIntent = Intent(this, YoVoiceWakeService::class.java).setAction(ACTION_STOP)
        val stop = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        return (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("YO! VOICE активен")
            .setContentText(status)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                "Выключить", stop
            ).build())
            .build()
    }

    override fun onDestroy() {
        restarting = true
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        tts?.shutdown()
        tts = null
        runCatching {
            overlay?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        }
        overlay = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val PREFS = "yo_voice"
        private const val CHANNEL_ID = "yo_voice_wake"
        private const val NOTIFICATION_ID = 3801
        private const val ACTION_STOP = "com.yo.os.action.STOP_VOICE"
    }
}
