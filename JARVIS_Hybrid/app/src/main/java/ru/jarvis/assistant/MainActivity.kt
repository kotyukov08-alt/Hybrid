package ru.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "J.A.R.V.I.S"
            textSize = 32f
            setTextColor(0xFF1677FF.toInt())
        })
        root.addView(TextView(this).apply {
            text = "Локальный голосовой помощник для Redmi Note 13\nБез API-ключа ИИ. Сложные вопросы передаются в приложение ChatGPT через системное меню отправки текста."
            textSize = 15f
            setPadding(0, pad / 2, 0, pad)
        })
        val start = Button(this).apply {
            text = "Запустить голосовое ожидание"
            setOnClickListener { requestAndStart() }
        }
        root.addView(start)
        root.addView(Button(this).apply {
            text = "Остановить JARVIS"
            setOnClickListener {
                stopService(Intent(this@MainActivity, JarvisService::class.java))
                status.text = "JARVIS остановлен."
            }
        })
        root.addView(Button(this).apply {
            text = "Проверить ChatGPT"
            setOnClickListener { openChatGPT() }
        })
        status = TextView(this).apply {
            text = "Нажми «Запустить». После запуска скажи: «Джарвис» и затем команду."
            textSize = 14f
            setPadding(0, pad, 0, 0)
        }
        root.addView(status)
        setContentView(root)
    }

    private fun requestAndStart() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 77)
            return
        }
        startJarvis()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 77) {
            val audioGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (audioGranted) startJarvis() else status.text = "Без разрешения микрофона голосовой режим не запустится."
        }
    }

    private fun startJarvis() {
        val intent = Intent(this, JarvisService::class.java)
        ContextCompat.startForegroundService(this, intent)
        status.text = "JARVIS запущен. Скажи «Джарвис», затем команду. Оставь постоянное уведомление включённым."
    }

    private fun openChatGPT() {
        val launch = packageManager.getLaunchIntentForPackage("com.openai.chatgpt")
        if (launch != null) startActivity(launch)
        else startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://chatgpt.com")))
    }
}
