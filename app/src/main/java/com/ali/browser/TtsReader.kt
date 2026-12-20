package com.ali.browser

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.mutableStateOf
import java.util.Locale

class TtsReader(context: Context) {
    private var tts: TextToSpeech? = null
    private var isReady = false

    val isSpeaking = mutableStateOf(false)
    val speechRate = mutableStateOf(1.0f)

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            isReady = status == TextToSpeech.SUCCESS
            if (isReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        isSpeaking.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        isSpeaking.value = false
                    }
                })
            }
        }
    }

    private fun detectLocale(text: String): Locale {
        val persianChars = text.count { it in '\u0600'..'\u06FF' }
        return if (persianChars > text.length / 8) Locale("fa", "IR") else Locale.US
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (!isReady || clean.isEmpty()) return
        val engine = tts ?: return
        engine.stop()

        val targetLocale = detectLocale(clean)
        val avail = engine.isLanguageAvailable(targetLocale)
        if (avail >= TextToSpeech.LANG_AVAILABLE) {
            engine.language = targetLocale
        } else {
            engine.language = Locale.getDefault()
        }
        engine.setSpeechRate(speechRate.value.coerceIn(0.6f, 2.0f))

        val maxChunk = 3000
        val chunks = clean.chunked(maxChunk)
        chunks.forEachIndexed { idx, part ->
            val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(part, queueMode, null, "ali_tts_$idx")
        }
        isSpeaking.value = true
    }

    fun setRate(rate: Float) {
        speechRate.value = rate.coerceIn(0.6f, 2.0f)
        tts?.setSpeechRate(speechRate.value)
    }

    fun stop() {
        tts?.stop()
        isSpeaking.value = false
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
