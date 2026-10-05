package com.oncab.driver

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.*

class TTSManager(private val context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var locale: Locale = Locale.getDefault()

    init {
        tts = TextToSpeech(context, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            try { tts?.language = locale } catch (_: Exception) {}
            tts?.setSpeechRate(1.0f)
        } else {
            Log.w("TTSManager", "TTS init failed: $status")
            ready = false
        }
    }

    fun setLanguage(langCode: String) {
        locale = when (langCode.lowercase()) {
            "hi", "hi-in" -> Locale("hi", "IN")
            "bn", "bn-in", "bn-bd" -> Locale("bn", "IN")
            else -> Locale.getDefault()
        }
        if (ready) {
            try { tts?.language = locale } catch (_: Exception) {}
        }
    }

    fun speak(text: String) {
        if (!ready) return
        try {
            tts?.speak(text, TextToSpeech.QUEUE_ADD, null, System.currentTimeMillis().toString())
        } catch (e: Exception) {
            Log.w("TTSManager", "speak error", e)
        }
    }

    fun stop() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w("TTSManager", "stop error", e)
        }
    }
}