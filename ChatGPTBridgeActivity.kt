package ru.jarvis.assistant

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Opened only after the user taps the JARVIS notification. */
class ChatGPTBridgeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prompt = intent.getStringExtra(EXTRA_PROMPT).orEmpty()
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage("com.openai.chatgpt")
            putExtra(Intent.EXTRA_TEXT, prompt)
        }
        try {
            if (packageManager.resolveActivity(share, 0) != null) {
                startActivity(share)
            } else {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Вопрос для ChatGPT", prompt))
                val launch = packageManager.getLaunchIntentForPackage("com.openai.chatgpt")
                if (launch != null) startActivity(launch)
                else startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://chatgpt.com")))
                Toast.makeText(this, "Вопрос скопирован. Вставь его в ChatGPT.", Toast.LENGTH_LONG).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось открыть ChatGPT. Вопрос скопирован в буфер обмена.", Toast.LENGTH_LONG).show()
            try {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Вопрос", prompt))
            } catch (_: Exception) { }
        }
        finish()
    }

    companion object { const val EXTRA_PROMPT = "prompt" }
}
