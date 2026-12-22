package ru.jarvis.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.Locale

class JarvisService : Service(), TextToSpeech.OnInitListener {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var listening = false
    private var active = false
    private var waitingForCommand = false
    private var wakeLock: PowerManager.WakeLock? = null
    private val router by lazy { CommandRouter(this) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification("Запускаюсь. Скажи «Джарвис» после начала прослушивания."),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        )
        active = true
        tts = TextToSpeech(this, this)
        // Keeps the recognition loop alive with the display off. This increases battery use.
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JARVIS:VoiceLoop")
            wakeLock?.setReferenceCounted(false)
            wakeLock?.acquire(6 * 60 * 60 * 1000L)
        } catch (_: Exception) { }
        handler.post { listen() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    private fun listen() {
        if (!active || listening) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateNotification("Служба распознавания речи недоступна на устройстве")
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    listening = true
                    updateNotification(if (waitingForCommand) "Слушаю команду…" else "Ожидаю слово «Джарвис»…")
                }
                override fun onBeginningOfSpeech() { }
                override fun onRmsChanged(rmsdB: Float) { }
                override fun onBufferReceived(buffer: ByteArray?) { }
                override fun onEndOfSpeech() { listening = false }
                override fun onError(error: Int) {
                    listening = false
                    if (active) handler.postDelayed({ listen() }, 1100L)
                }
                override fun onResults(results: Bundle?) {
                    listening = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    processRecognized(text)
                }
                override fun onPartialResults(partialResults: Bundle?) { }
                override fun onEvent(eventType: Int, params: Bundle?) { }
            })
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }
            recognizer?.startListening(request)
        } catch (_: Exception) {
            listening = false
            handler.postDelayed({ listen() }, 1800L)
        }
    }

    private fun processRecognized(raw: String) {
        if (!active) return
        val text = raw.trim()
        if (text.isBlank()) { handler.postDelayed({ listen() }, 500L); return }
        val normalized = text.lowercase(Locale("ru", "RU"))
        val wakeVariants = listOf("джарвис", "джарвес", "джарвис.", "jarvis", "джар виз")
        val wakeIndex = wakeVariants.map { normalized.indexOf(it) }.filter { it >= 0 }.minOrNull()

        if (!waitingForCommand && wakeIndex == null) {
            handler.postDelayed({ listen() }, 300L)
            return
        }

        val command = if (waitingForCommand) text else {
            val marker = wakeVariants.firstOrNull { normalized.contains(it) }
            if (marker == null) "" else text.substringAfter(marker, "").trim(' ', ',', '.', '!', '?', '-')
        }
        waitingForCommand = false
        if (command.isBlank()) {
            waitingForCommand = true
            speak("Слушаю.")
            return
        }

        updateNotification("Команда: ${command.take(60)}")
        val result = router.handle(command)
        if (result.openChatGPTText == "__STOP__") {
            speak(result.reply) { stopSelf() }
            return
        }
        if (result.openChatGPTText != null) showChatGPTNotification(result.openChatGPTText)
        if (result.actionIntent != null) showActionNotification(result.reply, result.actionIntent)
        speak(result.reply)
    }

    private fun showChatGPTNotification(prompt: String) {
        val openIntent = Intent(this, ChatGPTBridgeActivity::class.java).apply {
            putExtra(ChatGPTBridgeActivity.EXTRA_PROMPT, prompt)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pending = PendingIntent.getActivity(
            this, 202, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS: вопрос готов")
            .setContentText(prompt.take(100))
            .setStyle(NotificationCompat.BigTextStyle().bigText(prompt))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_menu_view, "Передать в ChatGPT", pending)
            .build()
        getSystemService(NotificationManager::class.java).notify(CHATGPT_NOTIFICATION_ID, n)
    }


    private fun showActionNotification(message: String, action: Intent) {
        action.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            this, 303, action,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle("JARVIS: действие готово")
            .setContentText(message)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_menu_view, "Открыть", pending)
            .build()
        getSystemService(NotificationManager::class.java).notify(ACTION_NOTIFICATION_ID, n)
    }

    private fun speak(message: String, after: (() -> Unit)? = null) {
        updateNotification(message.take(90))
        if (ttsReady && tts != null) {
            val id = "jarvis_${System.currentTimeMillis()}"
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { }
                override fun onDone(utteranceId: String?) { handler.post { (after ?: { listen() }).invoke() } }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { handler.post { (after ?: { listen() }).invoke() } }
            })
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, id)
        } else {
            handler.postDelayed({ (after ?: { listen() }).invoke() }, 1000L)
        }
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            val result = tts?.setLanguage(Locale("ru", "RU"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                updateNotification("Установи русский голосовой пакет в настройках синтеза речи")
            }
        }
        handler.postDelayed({ listen() }, 700L)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "JARVIS — голосовой режим", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Показывает, когда JARVIS использует микрофон"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val stop = Intent(this, JarvisService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, 101, stop, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS активен")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Остановить", stopPending)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    override fun onDestroy() {
        active = false
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) { }
        recognizer = null
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) { }
        wakeLock = null
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "ru.jarvis.assistant.STOP"
        const val NOTIFICATION_ID = 41
        const val CHATGPT_NOTIFICATION_ID = 42
        const val ACTION_NOTIFICATION_ID = 43
        const val CHANNEL_ID = "jarvis_voice"
    }
}
