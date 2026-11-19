package com.oncab.driver

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.*

class TTSManager(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var locale: Locale = Locale.US
    private val pendingQueue = ArrayList<String>()

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            try { tts?.language = locale } catch (_: Exception) {}
            tts?.setSpeechRate(1.0f)
            
            try {
                val attrs = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                tts?.setAudioAttributes(attrs)
            } catch (_: Exception) {}

            synchronized(pendingQueue) {
                for (text in pendingQueue) {
                    try {
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, System.currentTimeMillis().toString())
                    } catch (_: Exception) {}
                }
                pendingQueue.clear()
            }
        } else {
            Log.w("TTSManager", "TTS init failed: $status")
            ready = false
        }
    }

    fun setLanguage(langCode: String) {
        locale = when (langCode.lowercase()) {
            "hi", "hi-in" -> Locale("hi", "IN")
            "bn", "bn-in", "bn-bd" -> Locale("bn", "IN")
            else -> Locale.US
        }
        if (ready) {
            try { tts?.language = locale } catch (_: Exception) {}
        }
    }

    fun speak(text: String, queueMode: Int = TextToSpeech.QUEUE_FLUSH) {
        if (text.isBlank()) return
        if (!ready) {
            synchronized(pendingQueue) {
                pendingQueue.add(text)
            }
            return
        }
        try {
            tts?.speak(text, queueMode, null, System.currentTimeMillis().toString())
        } catch (e: Exception) {
            Log.w("TTSManager", "speak error", e)
        }
    }

    fun stop() {
        synchronized(pendingQueue) {
            pendingQueue.clear()
        }
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w("TTSManager", "stop error", e)
        }
    }

    fun shutdown() {
        stop()
        try {
            tts?.shutdown()
            tts = null
            ready = false
        } catch (_: Exception) {}
    }

    fun isReady(): Boolean = ready
}
