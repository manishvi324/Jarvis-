package com.jarvis.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class Voice(private val app: Context, private val speed: () -> Float) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null

    var onSpeakStart: () -> Unit = {}
    var onSpeakDone: () -> Unit = {}
    var onSpeakStopped: () -> Unit = {}

    init {
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                setupVoice()
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { main.post { onSpeakStart() } }
            override fun onDone(utteranceId: String?) { main.post { onSpeakDone() } }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { main.post { onSpeakDone() } }
            override fun onError(utteranceId: String?, errorCode: Int) { main.post { onSpeakDone() } }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { main.post { onSpeakStopped() } }
        })
    }

    private fun setupVoice() {
        val t = tts ?: return
        t.setPitch(1.12f)
        val r = t.setLanguage(Locale("hi", "IN"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            t.setLanguage(Locale("en", "IN"))
        }
        val lang = t.voice?.locale?.language
        val female = t.voices.orEmpty()
            .filter { it.locale.language == lang }
            .firstOrNull { it.name.contains("female", ignoreCase = true) }
        if (female != null) t.voice = female
    }

    fun speak(text: String) {
        val t = tts
        if (!ttsReady || t == null) { main.post { onSpeakDone() }; return }
        val clean = text.replace(Regex("[*_`#~>]"), "").replace(Regex("[\\p{So}\\p{Cs}]"), "").trim()
        if (clean.isEmpty()) { main.post { onSpeakDone() }; return }
        t.setSpeechRate(speed())
        t.speak(clean.take(3500), TextToSpeech.QUEUE_FLUSH, null, "j" + System.nanoTime())
    }

    fun stopSpeaking() { tts?.stop() }

    fun listen(onText: (String) -> Unit, onFail: (Int, String) -> Unit, onRms: (Float) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            onFail(-1, "Is phone mein speech recognition available nahi hai (Google app update karo).")
            return
        }
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(app)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { onRms(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { onFail(error, errorText(error)) }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull { it.isNotBlank() }
                if (text != null) onText(text) else onFail(SpeechRecognizer.ERROR_NO_MATCH, errorText(SpeechRecognizer.ERROR_NO_MATCH))
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        r.startListening(i)
    }

    fun stopListening() {
        recognizer?.cancel()
    }

    fun destroy() {
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
    }

    private fun errorText(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Mic / audio error aaya."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition ke liye internet chahiye."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mic permission nahi hai."
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Kuch sunai nahi diya. Mic dobara dabao."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy hai, thodi der baad try karo."
        else -> "Speech error ($code)."
    }
}
