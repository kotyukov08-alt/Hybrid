package ru.jarvis.assistant

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CommandRouter(private val context: Context) {
    data class Result(
        val handled: Boolean,
        val reply: String,
        val openChatGPTText: String? = null,
        val actionIntent: Intent? = null
    )

    fun handle(raw: String): Result {
        val c = raw.lowercase(Locale("ru", "RU")).trim().replace(Regex("\\s+"), " ")
        if (c.isBlank()) return Result(true, "Я слушаю.")

        if (c in listOf("стоп", "остановись", "выключись", "останови джарвис")) {
            return Result(true, "Останавливаю голосовое ожидание.", "__STOP__")
        }
        if (c.contains("фонарик") || c.contains("вспышк")) {
            val on = !(c.contains("выключ") || c.contains("отключ") || c.contains("погаси"))
            return try {
                val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = manager.cameraIdList.firstOrNull {
                    manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                } ?: return Result(true, "На этом телефоне не нашёл фонарик.")
                manager.setTorchMode(id, on)
                Result(true, if (on) "Фонарик включён." else "Фонарик выключен.")
            } catch (_: Exception) { Result(true, "Не получилось управлять фонариком. Проверь разрешение камеры.") }
        }
        if (c.contains("вай фай") || c.contains("wi-fi") || c.contains("wifi")) {
            return settingsAction(Settings.ACTION_WIFI_SETTINGS, "Открываю настройки Wi-Fi.")
        }
        if (c.contains("блютуз") || c.contains("bluetooth")) {
            return settingsAction(Settings.ACTION_BLUETOOTH_SETTINGS, "Открываю настройки Bluetooth.")
        }
        if (c.contains("настройк")) return settingsAction(Settings.ACTION_SETTINGS, "Открываю настройки телефона.")
        if (c.contains("громче") || c.contains("увеличь звук")) {
            adjustVolume(1); return Result(true, "Сделал громче.")
        }
        if (c.contains("тише") || c.contains("уменьши звук")) {
            adjustVolume(-1); return Result(true, "Сделал тише.")
        }
        if (c.contains("без звука") || c.contains("выключи звук")) {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            return Result(true, "Звук мультимедиа выключен.")
        }
        if (c.contains("включи звук") || c.contains("верни звук")) {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            return Result(true, "Звук включён.")
        }
        if (c.contains("который час") || c == "время") {
            val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            return Result(true, "Сейчас $time.")
        }
        if (c.startsWith("открой ") || c.startsWith("запусти ")) {
            val appName = if (c.startsWith("открой ")) c.removePrefix("открой ").trim() else c.removePrefix("запусти ").trim()
            val intent = findLaunchIntent(appName)
            return if (intent != null) Result(true, "Готово. Нажми уведомление, чтобы открыть $appName.", actionIntent = intent)
            else Result(true, "Не нашёл приложение «$appName». Попробуй назвать его точнее.")
        }
        if (c.startsWith("спроси chatgpt ") || c.startsWith("спроси чатгпт ") || c.startsWith("чатгпт ") || c.startsWith("chatgpt ")) {
            val prompt = c.substringAfter(' ').trim()
            return Result(true, "Подготовил вопрос для ChatGPT. Нажми уведомление, чтобы передать его в приложение.", prompt)
        }
        return Result(true, "Это вопрос для ChatGPT. Нажми уведомление, чтобы открыть его.", raw)
    }

    private fun settingsAction(action: String, reply: String): Result =
        Result(true, reply, actionIntent = Intent(action))

    private fun adjustVolume(direction: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            0
        )
    }

    private fun findLaunchIntent(query: String): Intent? {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(0)
        val match = apps.firstOrNull { app ->
            val label = pm.getApplicationLabel(app).toString().lowercase(Locale("ru", "RU"))
            label == query || label.contains(query)
        } ?: return null
        return pm.getLaunchIntentForPackage(match.packageName)
    }
}
