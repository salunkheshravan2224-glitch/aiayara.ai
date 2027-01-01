package com.example.core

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
import android.speech.tts.Voice
import com.example.data.model.AssistantLanguage
import com.example.data.model.VoiceOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

class SpeechManager(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit,
    private val onSpeechError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private val _ttsAvailable = MutableStateFlow(false)
    val ttsAvailable: StateFlow<Boolean> = _ttsAvailable.asStateFlow()

    private val _sttAvailable = MutableStateFlow(false)
    val sttAvailable: StateFlow<Boolean> = _sttAvailable.asStateFlow()

    init {
        _sttAvailable.value = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Exception) {
            false
        }
        initTts()
    }

    private fun initTts() {
        try {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                _ttsAvailable.value = ttsReady
                if (ttsReady) {
                    setupTtsListener()
                    loadVoices()
                }
            }
        } catch (_: Exception) {
            ttsReady = false
            _ttsAvailable.value = false
        }
    }

    private fun setupTtsListener() {
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                _isSpeaking.value = false
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
            }
        })
    }

    private fun loadVoices() {
        val tts = textToSpeech ?: return
        val supportedLangs = setOf("en", "hi", "mr")
        val voices = try {
            tts.voices
                ?.filter { it.locale?.language?.lowercase() in supportedLangs }
                ?.sortedWith(
                    compareByDescending<Voice> { isLikelyFemaleVoice(it.name) }
                        .thenBy { it.locale?.language ?: "" }
                        .thenBy { it.name }
                )
                ?.map { voice ->
                    val tag = voice.locale?.toLanguageTag() ?: "en-IN"
                    val langDisplay = when (voice.locale?.language?.lowercase()) {
                        "mr" -> "Marathi"
                        "hi" -> "Hindi"
                        else -> "English"
                    }
                    val country = voice.locale?.displayCountry?.takeIf { it.isNotBlank() } ?: ""
                    val femaleTag = if (isLikelyFemaleVoice(voice.name)) "Female" else "Voice"
                    val offlineTag = if (!voice.isNetworkConnectionRequired) "Offline" else "Online"
                    val shortId = voice.name.substringAfterLast("-").take(6).uppercase()
                    VoiceOption(
                        name = voice.name,
                        displayName = "$langDisplay · $femaleTag ($shortId)${if (country.isNotEmpty()) " · $country" else ""}",
                        localeTag = tag,
                        isLikelyFemale = isLikelyFemaleVoice(voice.name),
                        isOffline = !voice.isNetworkConnectionRequired
                    )
                }
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        _availableVoices.value = voices.take(24)
    }

    private fun isLikelyFemaleVoice(name: String): Boolean {
        val lower = name.lowercase()
        val femaleHints = listOf("female", "woman", "sfg", "hia", "hic", "mra", "iob", "iod", "iom", "tpf", "tpc", "x-sfg", "-f-", "f0")
        val maleHints = listOf("male", "man", "hid", "hie", "iog", "iol", "tpd", "-m-", "m0")
        if (maleHints.any { lower.contains(it) }) return false
        return femaleHints.any { lower.contains(it) }
    }

    fun startListening(language: AssistantLanguage) {
        mainHandler.post {
            stopSpeaking()
            if (!_sttAvailable.value) {
                onSpeechError("Speech recognition service is unavailable on this device. You can type commands below.")
                return@post
            }
            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
                }
                speechRecognizer?.setRecognitionListener(createListener())

                val localeTag = when (language) {
                    AssistantLanguage.MARATHI -> "mr-IN"
                    AssistantLanguage.HINDI -> "hi-IN"
                    AssistantLanguage.ENGLISH -> "en-IN"
                    AssistantLanguage.AUTO -> Locale.getDefault().toLanguageTag().ifBlank { "en-IN" }
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                }
                _partialText.value = ""
                _audioLevel.value = 0.08f
                _isListening.value = true
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                _isListening.value = false
                _audioLevel.value = 0f
                onSpeechError("Could not start microphone: ${e.localizedMessage ?: "error"}.")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
                // Ignore
            }
            _isListening.value = false
            _audioLevel.value = 0f
        }
    }

    fun speak(
        text: String,
        language: AssistantLanguage,
        selectedVoiceName: String,
        speechRate: Float,
        speechPitch: Float
    ) {
        if (!ttsReady || text.isBlank()) return
        val tts = textToSpeech ?: return
        try {
            val targetLocale = when (language) {
                AssistantLanguage.MARATHI -> Locale("mr", "IN")
                AssistantLanguage.HINDI -> Locale("hi", "IN")
                else -> Locale("en", "IN")
            }

            // Pick user-selected voice if it matches or is explicitly chosen for same language
            val allVoices = tts.voices.orEmpty()
            val chosenVoice = allVoices.firstOrNull {
                selectedVoiceName.isNotBlank() &&
                    it.name == selectedVoiceName &&
                    (language == AssistantLanguage.AUTO || it.locale?.language == targetLocale.language)
            } ?: allVoices.firstOrNull {
                it.locale?.language == targetLocale.language && isLikelyFemaleVoice(it.name)
            } ?: allVoices.firstOrNull {
                it.locale?.language == targetLocale.language
            }

            if (chosenVoice != null) {
                tts.voice = chosenVoice
            } else {
                tts.language = targetLocale
            }

            tts.setSpeechRate(speechRate.coerceIn(0.6f, 1.5f))
            tts.setPitch(speechPitch.coerceIn(0.75f, 1.4f))

            val cleanText = text
                .replace(Regex("\\*\\*|__|`|#"), "")
                .replace("[Sample AI Reply]", "")
                .trim()

            tts.speak(
                cleanText,
                TextToSpeech.QUEUE_FLUSH,
                null,
                UUID.randomUUID().toString()
            )
        } catch (_: Exception) {
            _isSpeaking.value = false
        }
    }

    fun stopSpeaking() {
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
            // Ignore
        }
        _isSpeaking.value = false
    }

    fun release() {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (_: Exception) {
                // Ignore
            }
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
                textToSpeech = null
            } catch (_: Exception) {
                // Ignore
            }
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
        }

        override fun onBeginningOfSpeech() {
            _isListening.value = true
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Typical SpeechRecognizer RMS ranges roughly -2 dB to +10 dB
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _audioLevel.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _isListening.value = false
            _audioLevel.value = 0f
        }

        override fun onError(error: Int) {
            _isListening.value = false
            _audioLevel.value = 0f
            val msg = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_CLIENT -> "Speech client stopped."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "Network error during speech recognition. Check your connection or type instead."
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Please try speaking again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again in a moment."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic to try again."
                else -> "Voice recognition unavailable right now. You can type your command below."
            }
            if (error != SpeechRecognizer.ERROR_CLIENT) {
                onSpeechError(msg)
            }
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _audioLevel.value = 0f
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            _partialText.value = ""
            if (best.isNotEmpty()) {
                onFinalTranscript(best)
            } else {
                onSpeechError("Didn't catch that. Please try again.")
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                _partialText.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
