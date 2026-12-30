package com.example.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * On-device Android TextToSpeech fallback configured for hi-IN.
 * Activated automatically whenever Azure Speech key/region is missing or Azure fails.
 */
class AndroidTtsFallback(context: Context) {

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var ready: Boolean = false

    private val initListeners = mutableListOf<(Boolean) -> Unit>()

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                val ok = status == TextToSpeech.SUCCESS
                if (ok) {
                    val hindi = Locale("hi", "IN")
                    val langResult = tts?.setLanguage(hindi)
                    if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.language = Locale.getDefault()
                    }
                    tts?.setSpeechRate(1.0f)
                }
                ready = ok
                val pending = synchronized(initListeners) {
                    val copy = initListeners.toList()
                    initListeners.clear()
                    copy
                }
                pending.forEach { it(ok) }
            }
        } catch (_: Throwable) {
            tts = null
            ready = false
        }
    }

    private suspend fun awaitReady(): Boolean {
        if (ready) return true
        if (tts == null) return false
        return suspendCancellableCoroutine { cont ->
            val listener: (Boolean) -> Unit = { ok ->
                if (cont.isActive) cont.resume(ok)
            }
            synchronized(initListeners) {
                if (ready) {
                    cont.resume(true)
                    return@suspendCancellableCoroutine
                }
                initListeners.add(listener)
            }
            cont.invokeOnCancellation {
                synchronized(initListeners) {
                    initListeners.remove(listener)
                }
            }
        }
    }

    suspend fun speak(
        text: String,
        speechRate: Float = 1.0f,
        pitch: Float = 1.0f
    ): Boolean {
        if (!awaitReady()) return false
        val engine = tts ?: return false
        try {
            engine.setSpeechRate(speechRate.coerceIn(0.75f, 1.35f))
            engine.setPitch(pitch.coerceIn(0.75f, 1.35f))
        } catch (_: Exception) {
        }
        val utteranceId = UUID.randomUUID().toString()
        return suspendCancellableCoroutine { cont ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) cont.resume(true)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) cont.resume(false)
                }
                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) cont.resume(false)
                }
            })
            cont.invokeOnCancellation {
                try {
                    engine.stop()
                } catch (_: Exception) {
                }
            }
            val params = Bundle()
            val queued = engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            if (queued != TextToSpeech.SUCCESS && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ready = false
    }
}
