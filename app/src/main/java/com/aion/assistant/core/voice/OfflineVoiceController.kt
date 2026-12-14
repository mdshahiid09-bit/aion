package com.aion.assistant.core.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class VoiceOption(
    val name: String,
    val label: String,
    val locale: String,
    val isOffline: Boolean
)

class OfflineVoiceController(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null

    private val _ttsReady = MutableStateFlow(false)
    val ttsReady: StateFlow<Boolean> = _ttsReady.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _voices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val voices: StateFlow<List<VoiceOption>> = _voices.asStateFlow()

    private var currentSpeed = 1.0f
    private var currentPitch = 1.0f

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("en", "IN")
                _ttsReady.value = true
                refreshVoices()
            }
        }
    }

    fun refreshVoices() {
        val list = tts?.voices
            ?.filter { !it.isNetworkConnectionRequired }
            ?.sortedBy { it.locale.toString() }
            ?.take(30)
            ?.map { v ->
                val genderHint = when {
                    v.name.contains("male", ignoreCase = true) && !v.name.contains("female", ignoreCase = true) -> "Male"
                    v.name.contains("female", ignoreCase = true) -> "Female"
                    v.name.contains("-m-") || v.name.endsWith("m") -> "Voice A"
                    else -> "Voice B"
                }
                VoiceOption(
                    name = v.name,
                    label = "${v.locale.displayLanguage} (${v.locale.country}) • $genderHint",
                    locale = v.locale.toLanguageTag(),
                    isOffline = !v.isNetworkConnectionRequired
                )
            } ?: emptyList()
        _voices.value = list
    }

    fun applyConfig(voiceName: String, speed: Float, pitch: Float) {
        currentSpeed = speed.coerceIn(0.5f, 2.0f)
        currentPitch = pitch.coerceIn(0.5f, 2.0f)
        tts?.setSpeechRate(currentSpeed)
        tts?.setPitch(currentPitch)
        if (voiceName.isNotBlank()) {
            val match: Voice? = tts?.voices?.firstOrNull { it.name == voiceName }
            if (match != null) tts?.voice = match
        }
    }

    fun speak(text: String) {
        if (!_ttsReady.value || text.isBlank()) return
        tts?.setSpeechRate(currentSpeed)
        tts?.setPitch(currentPitch)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "aion_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        tts?.stop()
    }

    fun startListening(onResult: (String) -> Unit, onError: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Offline speech recognition service not available on this device.")
            return
        }
        stopSpeaking()
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { _isListening.value = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { _isListening.value = false }
                override fun onError(error: Int) {
                    _isListening.value = false
                    onError("Mic error code: $error (Check microphone permission or offline speech pack)")
                }
                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) onResult(text)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speechRecognizer?.startListening(intent)
    }

    fun stopListening() {
        _isListening.value = false
        speechRecognizer?.stopListening()
    }

    fun shutdown() {
        speechRecognizer?.destroy()
        tts?.shutdown()
    }
}
