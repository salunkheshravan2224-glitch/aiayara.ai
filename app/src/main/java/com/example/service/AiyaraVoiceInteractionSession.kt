package com.example.service

import android.Manifest
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionSession
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.core.DeviceControlManager
import com.example.core.IntentParser
import com.example.core.LanguageDetector
import com.example.core.SiriActivationHelper
import com.example.core.configureAppCheck
import com.example.data.ai.FirebaseGeminiAiRepository
import com.example.data.local.AiyaraDatabase
import com.example.data.local.ConversationRepository
import com.example.data.local.SettingsRepository
import com.example.data.model.AiResult
import com.example.data.model.AppSettings
import com.example.data.model.AssistantLanguage
import com.example.data.model.ChatMessageEntity
import com.example.data.model.CitationCodec
import com.example.data.model.PendingSensitiveAction
import com.example.data.model.ReminderEntity
import com.example.data.model.SourceCitation
import com.example.data.remote.WeatherRepository
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Siri-style system overlay session launched when AIYARA is invoked as Android's
 * Default Digital Assistant (long-press Power/Side button, Home hold, or corner swipe).
 * Renders an animated iridescent screen-edge glow + compact glass voice sheet directly
 * over the user's current app without requiring SYSTEM_ALERT_WINDOW.
 */
class AiyaraVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val deviceControl by lazy { DeviceControlManager(context.applicationContext) }
    private val weatherRepo by lazy { WeatherRepository() }
    private val settingsRepo by lazy { SettingsRepository(context.applicationContext) }
    private val conversationRepo by lazy {
        val db = AiyaraDatabase.getInstance(context.applicationContext)
        ConversationRepository(db.chatMessageDao(), db.reminderDao())
    }
    private val aiRepo by lazy { FirebaseGeminiAiRepository() }
    private val intentParser by lazy {
        IntentParser(
            deviceControl = deviceControl,
            weatherRepository = weatherRepo,
            onAddReminder = { title, triggerAtMillis -> createLocalReminder(title, triggerAtMillis) }
        )
    }

    private var edgeGlowView: SiriEdgeGlowView? = null
    private var statusText: TextView? = null
    private var replyScroll: ScrollView? = null
    private var stateChip: TextView? = null
    private var sourcesView: TextView? = null
    private var speakChip: TextView? = null
    private var confirmRow: LinearLayout? = null
    private var waveBars: List<View> = emptyList()
    private var waveAnimator: ValueAnimator? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var activeCommandJob: Job? = null
    private var pendingAction: PendingSensitiveAction? = null
    private var currentSettings: AppSettings = AppSettings()
    private var lastDetectedLanguage: AssistantLanguage = AssistantLanguage.ENGLISH
    private var isListening = false
    private var currentState: String = FloatingAssistantService.STATE_IDLE
    private var autoFollowUpTurns = 0

    override fun onCreate() {
        super.onCreate()
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                configureAppCheck(context.applicationContext, null)
            }
        } catch (_: Exception) {
            // Will retry safely on AI query
        }
        sessionScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                currentSettings = s
            }
        }
        initTts()
    }

    private fun initTts() {
        try {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post { applyState(FloatingAssistantService.STATE_SPEAKING) }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post { handleTtsFinished(utteranceId, failed = false) }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post { handleTtsFinished(utteranceId, failed = true) }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post { handleTtsFinished(utteranceId, failed = true) }
                        }
                    })
                }
            }
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics
    ).toInt()

    override fun onCreateContentView(): View {
        val root = FrameLayout(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { hide() }
        }

        val glow = SiriEdgeGlowView(context).apply {
            isClickable = false
            isFocusable = false
        }
        edgeGlowView = glow
        root.addView(
            glow,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(18), dp(14), dp(18), dp(16))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#EB0F1A36"),
                    Color.parseColor("#F2060B1C")
                )
            ).apply {
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#8800D4FF"))
            }
            elevation = dp(18).toFloat()
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(context).apply {
            text = "AIYARA"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val badge = TextView(context).apply {
            text = "● Listening"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(8), 0, dp(8), 0)
        }
        stateChip = badge
        val closeBtn = makeChip("✕") { hide() }
        headerRow.addView(title)
        headerRow.addView(badge)
        headerRow.addView(closeBtn)
        card.addView(headerRow)

        val waveRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(6))
        }
        val bars = mutableListOf<View>()
        repeat(7) {
            val bar = View(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(4).toFloat()
                    setColor(Color.parseColor("#38BDF8"))
                }
                scaleY = 0.25f
            }
            val lp = LinearLayout.LayoutParams(dp(5), dp(24)).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            waveRow.addView(bar, lp)
            bars.add(bar)
        }
        waveBars = bars
        card.addView(waveRow)

        val status = TextView(context).apply {
            text = "Listening… ask anything or say a command."
            setTextColor(Color.parseColor("#E6EEFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(2), 0, dp(4))
        }
        statusText = status
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(10)
            }
            addView(status)
        }
        replyScroll = scroll
        card.addView(scroll)

        val sources = TextView(context).apply {
            visibility = View.GONE
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(2), dp(2), dp(2), dp(8))
            maxLines = 2
        }
        sourcesView = sources
        card.addView(sources)

        val confirmContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(2), 0, dp(10))
        }
        confirmContainer.addView(
            makeChip("Confirm", accent = true) { confirmPendingAction() },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) }
        )
        confirmContainer.addView(
            makeChip("Cancel") { cancelPendingAction() },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(6) }
        )
        confirmRow = confirmContainer
        card.addView(confirmContainer)

        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val speakBtn = makeChip("Speak", accent = true) {
            when (currentState) {
                FloatingAssistantService.STATE_SPEAKING -> {
                    stopSpeaking()
                    applyState(FloatingAssistantService.STATE_IDLE)
                }
                else -> startSpeech()
            }
        }
        speakChip = speakBtn
        actionsRow.addView(
            speakBtn,
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) }
        )
        actionsRow.addView(
            makeChip("Open App") {
                hide()
                val intent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                try {
                    context.startActivity(intent)
                } catch (_: Exception) {
                    // Ignore
                }
            },
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(6) }
        )
        card.addView(actionsRow)

        val maxCardWidth = (context.resources.displayMetrics.widthPixels * 0.92f).toInt()
            .coerceAtMost(dp(420))
        val cardLp = FrameLayout.LayoutParams(
            maxCardWidth,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(32)
        }
        root.addView(card, cardLp)

        return root
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        autoFollowUpTurns = 0
        pendingAction = null
        confirmRow?.visibility = View.GONE
        sourcesView?.visibility = View.GONE
        SiriActivationHelper.triggerActivationHaptic(context)
        edgeGlowView?.startGlow()
        applyState(FloatingAssistantService.STATE_LISTENING)
        updateText("Listening… ask anything in Marathi, Hindi, or English.")
        WakeWordService.pauseForOverlay(context)
        mainHandler.postDelayed({ startSpeech() }, 180L)
    }

    override fun onHide() {
        cleanupActiveInteraction()
        super.onHide()
    }

    override fun onDestroy() {
        cleanupActiveInteraction()
        sessionScope.cancel()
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
        try {
            deviceControl.release()
        } catch (_: Exception) {
            // Ignore
        }
        super.onDestroy()
    }

    private fun cleanupActiveInteraction() {
        isListening = false
        pendingAction = null
        activeCommandJob?.cancel()
        stopSpeaking()
        waveAnimator?.cancel()
        waveAnimator = null
        edgeGlowView?.stopGlow()
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
            // Ignore
        }
        WakeWordService.resumeAfterOverlay(context)
    }

    private fun applyState(state: String) {
        currentState = state
        edgeGlowView?.setAssistantState(state)
        stateChip?.text = when (state) {
            FloatingAssistantService.STATE_LISTENING -> "● Listening"
            FloatingAssistantService.STATE_PROCESSING -> "● Thinking"
            FloatingAssistantService.STATE_SPEAKING -> "● Speaking"
            else -> "● Ready"
        }
        speakChip?.text = when (state) {
            FloatingAssistantService.STATE_LISTENING -> "■ Stop"
            FloatingAssistantService.STATE_SPEAKING -> "■ Stop Voice"
            else -> "Speak"
        }
        updateWaveform(state)
    }

    private fun updateWaveform(state: String) {
        waveAnimator?.cancel()
        val bars = waveBars
        if (bars.isEmpty()) return
        val active = state == FloatingAssistantService.STATE_LISTENING ||
            state == FloatingAssistantService.STATE_PROCESSING ||
            state == FloatingAssistantService.STATE_SPEAKING
        if (!active) {
            bars.forEach { it.scaleY = 0.25f }
            return
        }
        val color = when (state) {
            FloatingAssistantService.STATE_LISTENING -> Color.parseColor("#38BDF8")
            FloatingAssistantService.STATE_PROCESSING -> Color.parseColor("#A78BFA")
            else -> Color.parseColor("#2DD4BF")
        }
        bars.forEach { (it.background as? GradientDrawable)?.setColor(color) }
        waveAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = if (state == FloatingAssistantService.STATE_PROCESSING) 980L else 640L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                val phase = anim.animatedValue as Float
                bars.forEachIndexed { idx, bar ->
                    val wave = kotlin.math.sin((phase + idx * 0.72f).toDouble()).toFloat()
                    bar.scaleY = 0.28f + ((wave + 1f) * 0.5f) * 0.72f
                }
            }
            start()
        }
    }

    private fun updateText(text: String) {
        val tv = statusText ?: return
        tv.text = text
        replyScroll?.post {
            val maxHeight = dp(164)
            val measured = tv.lineCount * tv.lineHeight + dp(10)
            val lp = replyScroll?.layoutParams
            if (lp != null) {
                val targetHeight = if (measured > maxHeight) maxHeight else LinearLayout.LayoutParams.WRAP_CONTENT
                if (lp.height != targetHeight) {
                    lp.height = targetHeight
                    replyScroll?.layoutParams = lp
                }
            }
            replyScroll?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun makeChip(label: String, accent: Boolean = false, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                if (accent) {
                    setColor(Color.parseColor("#CC0EA5E9"))
                    setStroke(dp(1), Color.parseColor("#AAFFFFFF"))
                } else {
                    setColor(Color.parseColor("#33FFFFFF"))
                    setStroke(dp(1), Color.parseColor("#44FFFFFF"))
                }
            }
            setOnClickListener { onClick() }
        }
    }

    private fun startSpeech(fromAutoContinue: Boolean = false) {
        stopSpeaking()
        pendingAction = null
        confirmRow?.visibility = View.GONE
        sourcesView?.visibility = View.GONE
        if (!fromAutoContinue) autoFollowUpTurns = 0

        if (WakeWordService.isMuted.value || currentSettings.isMicMuted) {
            applyState(FloatingAssistantService.STATE_IDLE)
            updateText("Microphone is muted. Unmute in AIYARA Privacy settings.")
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            applyState(FloatingAssistantService.STATE_IDLE)
            updateText("Open AIYARA once and grant Microphone permission to talk.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            applyState(FloatingAssistantService.STATE_IDLE)
            updateText("Speech recognition is unavailable on this device.")
            return
        }
        if (isListening) {
            speechRecognizer?.stopListening()
            isListening = false
            applyState(FloatingAssistantService.STATE_PROCESSING)
            return
        }

        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
                speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        applyState(FloatingAssistantService.STATE_LISTENING)
                        updateText(
                            if (fromAutoContinue) "Listening for follow-up… say \"Stop\" when done."
                            else "Listening… speak in Marathi, Hindi, or English."
                        )
                    }

                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        isListening = false
                        applyState(FloatingAssistantService.STATE_PROCESSING)
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onError(error: Int) {
                        isListening = false
                        applyState(FloatingAssistantService.STATE_IDLE)
                        updateText(
                            when (error) {
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Mic was busy. Tap Speak to retry."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH ->
                                    if (fromAutoContinue) "All done! Hold the button anytime to ask again."
                                    else "Didn't catch that. Tap Speak to try again."
                                else -> "Didn't catch that. Tap Speak to try again."
                            }
                        )
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            updateText("\"$partial\"")
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        isListening = false
                        applyState(FloatingAssistantService.STATE_PROCESSING)
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                        if (!spoken.isNullOrBlank()) {
                            handleCommand(spoken)
                        } else {
                            applyState(FloatingAssistantService.STATE_IDLE)
                            updateText("No speech detected.")
                        }
                    }
                })
            }

            val localeTag = when (currentSettings.selectedLanguage) {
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
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            applyState(FloatingAssistantService.STATE_IDLE)
            updateText("Could not start voice listener.")
        }
    }

    private fun handleCommand(spoken: String) {
        activeCommandJob?.cancel()
        activeCommandJob = sessionScope.launch {
            try {
                val settings = try {
                    settingsRepo.settingsFlow.first()
                } catch (_: Exception) {
                    currentSettings
                }
                currentSettings = settings

                val replyLang = LanguageDetector.detect(spoken, settings.selectedLanguage)
                lastDetectedLanguage = replyLang

                val lowerSpoken = spoken.lowercase().trim().trimEnd('.', '!', '?')
                val hasDeviceNoun = listOf("flashlight", "torch", "light", "flash", "alarm", "timer", "volume", "call", "फ्लॅशलाइट", "फ्लैशलाइट", "टॉर्च", "अलार्म", "टायमर", "कॉल").any {
                    lowerSpoken.contains(it)
                }
                if (!hasDeviceNoun && STOP_PHRASES.any { lowerSpoken == it || lowerSpoken == "hey aiyara $it" || lowerSpoken == "aiyara $it" }) {
                    val bye = when (replyLang) {
                        AssistantLanguage.MARATHI -> "ठीक आहे, मी थांबतेय."
                        AssistantLanguage.HINDI -> "ठीक है, मैं रुक रही हूँ।"
                        else -> "Okay, call me anytime."
                    }
                    updateText("AIYARA: $bye")
                    speakReplyOrFinish(bye, replyLang, settings, UTTERANCE_CLOSE)
                    return@launch
                }

                updateText("You: $spoken\nWorking on it…")
                try {
                    conversationRepo.addMessage(
                        ChatMessageEntity(text = spoken, isFromUser = true, languageCode = replyLang.code)
                    )
                } catch (_: Exception) {
                    // Non-fatal
                }

                val nativeResult = intentParser.tryHandleCommand(
                    rawText = spoken,
                    language = replyLang,
                    defaultWeatherCity = settings.weatherCity
                )
                if (nativeResult != null) {
                    pendingAction = nativeResult.pendingConfirmation
                    confirmRow?.visibility = if (pendingAction != null) View.VISIBLE else View.GONE
                    val replyText = nativeResult.spokenReply
                    updateText("You: $spoken\n\nAIYARA: $replyText")
                    try {
                        conversationRepo.addMessage(
                            ChatMessageEntity(
                                text = replyText,
                                isFromUser = false,
                                languageCode = replyLang.code,
                                actionTag = nativeResult.actionTag,
                                actionSucceeded = nativeResult.succeeded
                            )
                        )
                    } catch (_: Exception) {
                        // Non-fatal
                    }
                    speakReplyOrFinish(replyText, replyLang, settings)
                    return@launch
                }

                mainHandler.post {
                    sourcesView?.visibility = View.GONE
                    updateText("You: $spoken\n\nAIYARA is thinking…")
                }
                if (settings.memoryEnabled) {
                    try {
                        aiRepo.seedHistory(conversationRepo.messages.first())
                    } catch (_: Exception) {
                        // Non-fatal
                    }
                }
                val aiResult = aiRepo.ask(
                    prompt = spoken,
                    detectedLanguage = replyLang,
                    useMemory = settings.memoryEnabled,
                    onStatus = { stage ->
                        if (stage.isNotBlank()) {
                            mainHandler.post { updateText("You: $spoken\n\n$stage") }
                        }
                    },
                    onPartial = { partial ->
                        mainHandler.post { updateText("You: $spoken\n\nAIYARA: $partial") }
                    }
                )

                val replyText: String
                val succeeded: Boolean
                val tag: String
                val citations: List<SourceCitation>
                val queries: List<String>
                val usedSearch: Boolean
                val entryPointHtml: String
                val supportedClaims: Int

                when (aiResult) {
                    is AiResult.LiveReply -> {
                        replyText = aiResult.text
                        succeeded = true
                        tag = if (aiResult.usedWebSearch) "Live Search" else "Gemini AI"
                        citations = aiResult.citations
                        queries = aiResult.searchQueries
                        usedSearch = aiResult.usedWebSearch
                        entryPointHtml = aiResult.searchEntryPointHtml
                        supportedClaims = aiResult.supportedClaimsCount
                    }
                    is AiResult.Error -> {
                        replyText = aiResult.message
                        succeeded = false
                        tag = "AI Error"
                        citations = emptyList()
                        queries = emptyList()
                        usedSearch = false
                        entryPointHtml = ""
                        supportedClaims = 0
                    }
                }

                updateText("You: $spoken\n\nAIYARA: $replyText")
                updateSources(citations, usedSearch)
                try {
                    conversationRepo.addMessage(
                        ChatMessageEntity(
                            text = replyText,
                            isFromUser = false,
                            languageCode = replyLang.code,
                            actionTag = tag,
                            actionSucceeded = succeeded,
                            citationsJson = CitationCodec.encode(citations),
                            searchQueries = CitationCodec.encodeQueries(queries),
                            usedWebSearch = usedSearch,
                            searchEntryPointHtml = entryPointHtml,
                            supportedClaimsCount = supportedClaims
                        )
                    )
                } catch (_: Exception) {
                    // Non-fatal
                }
                speakReplyOrFinish(replyText, replyLang, settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                applyState(FloatingAssistantService.STATE_IDLE)
                updateText("Couldn't complete that: ${e.localizedMessage ?: "unexpected error"}")
            }
        }
    }

    private fun confirmPendingAction() {
        val action = pendingAction ?: return
        pendingAction = null
        confirmRow?.visibility = View.GONE
        val result = when (action) {
            is PendingSensitiveAction.PhoneCall -> deviceControl.placePhoneCall(action.phoneNumber)
            is PendingSensitiveAction.SendSms -> deviceControl.sendSms(action.phoneNumber, action.message)
            is PendingSensitiveAction.WhatsAppMessage -> deviceControl.openWhatsAppChat(action.phoneNumber, action.message)
            is PendingSensitiveAction.AccessibilitySend -> {
                val acc = AiyaraAccessibilityService.instance
                if (acc == null) {
                    false to "Accessibility Automation is disabled. Enable it in AIYARA Controls."
                } else if (acc.pressSendButton()) {
                    true to "Send button tapped."
                } else {
                    false to "Could not find a Send button on screen."
                }
            }
        }
        updateText("AIYARA: ${result.second}")
        speakReplyOrFinish(result.second, lastDetectedLanguage, currentSettings)
    }

    private fun cancelPendingAction() {
        pendingAction = null
        confirmRow?.visibility = View.GONE
        applyState(FloatingAssistantService.STATE_IDLE)
        updateText("Action cancelled.")
    }

    private fun updateSources(citations: List<SourceCitation>, usedSearch: Boolean) {
        val sv = sourcesView ?: return
        if (citations.isEmpty()) {
            sv.visibility = if (usedSearch) View.VISIBLE else View.GONE
            if (usedSearch) {
                sv.text = "Grounded with Google Search"
                sv.setOnClickListener(null)
            }
            return
        }
        sv.text = "Sources: ${citations.take(3).joinToString(" • ") { it.domain }}  ↗"
        sv.visibility = View.VISIBLE
        val primaryUrl = citations.first().url
        sv.setOnClickListener {
            if (CitationCodec.isSafeWebUrl(primaryUrl)) {
                try {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(primaryUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                    hide()
                } catch (_: Exception) {
                    // Ignore
                }
            }
        }
    }

    private suspend fun createLocalReminder(title: String, triggerAtMillis: Long): Boolean {
        return try {
            val clean = title.trim().ifBlank { "Reminder" }
            val entity = ReminderEntity(title = clean, triggerAtMillis = triggerAtMillis)
            val id = conversationRepo.addReminder(entity)
            ReminderReceiver.schedule(context.applicationContext, id, clean, triggerAtMillis)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun handleTtsFinished(utteranceId: String?, failed: Boolean) {
        when (utteranceId) {
            UTTERANCE_CLOSE -> hide()
            UTTERANCE_CONTINUE -> {
                if (!failed && currentSettings.continuousConversation &&
                    pendingAction == null && autoFollowUpTurns < MAX_AUTO_FOLLOWUPS
                ) {
                    autoFollowUpTurns++
                    mainHandler.postDelayed({
                        if (pendingAction == null && !isListening) {
                            startSpeech(fromAutoContinue = true)
                        }
                    }, 300L)
                } else {
                    applyState(FloatingAssistantService.STATE_IDLE)
                }
            }
            else -> {
                if (currentState == FloatingAssistantService.STATE_SPEAKING) {
                    applyState(FloatingAssistantService.STATE_IDLE)
                }
            }
        }
    }

    private fun speakReplyOrFinish(
        text: String,
        language: AssistantLanguage,
        settings: AppSettings,
        utteranceId: String? = null
    ) {
        val target = utteranceId ?: when {
            pendingAction != null -> UTTERANCE_FINAL
            settings.continuousConversation && autoFollowUpTurns < MAX_AUTO_FOLLOWUPS -> UTTERANCE_CONTINUE
            else -> UTTERANCE_FINAL
        }
        if (!settings.autoSpeakReplies || !ttsReady || text.isBlank() || textToSpeech == null) {
            handleTtsFinished(target, failed = true)
            return
        }
        val queued = speakInternal(text, language, settings, target)
        if (!queued) handleTtsFinished(target, failed = true)
    }

    private fun speakInternal(
        text: String,
        language: AssistantLanguage,
        settings: AppSettings,
        utteranceId: String
    ): Boolean {
        val tts = textToSpeech ?: return false
        return try {
            val targetLocale = when (language) {
                AssistantLanguage.MARATHI -> Locale("mr", "IN")
                AssistantLanguage.HINDI -> Locale("hi", "IN")
                else -> Locale("en", "IN")
            }
            val chosen = tts.voices.orEmpty().firstOrNull {
                settings.selectedVoiceName.isNotBlank() && it.name == settings.selectedVoiceName &&
                    (language == AssistantLanguage.AUTO || it.locale?.language == targetLocale.language)
            } ?: tts.voices.orEmpty().firstOrNull {
                it.locale?.language == targetLocale.language
            }
            if (chosen != null) tts.voice = chosen else tts.language = targetLocale
            tts.setSpeechRate(settings.speechRate.coerceIn(0.6f, 1.5f))
            tts.setPitch(settings.speechPitch.coerceIn(0.75f, 1.4f))
            val clean = text.replace(Regex("\\*\\*|__|`|#"), "").trim()
            applyState(FloatingAssistantService.STATE_SPEAKING)
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    private fun stopSpeaking() {
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
            // Ignore
        }
    }

    companion object {
        private const val UTTERANCE_CLOSE = "siri_session_close"
        private const val UTTERANCE_CONTINUE = "siri_session_continue"
        private const val UTTERANCE_FINAL = "siri_session_final"
        private const val MAX_AUTO_FOLLOWUPS = 6
        private val STOP_PHRASES = listOf(
            "stop listening", "goodbye", "bye aiyara", "bye", "that's all",
            "never mind", "cancel", "close assistant", "बंद कर", "थांब",
            "बाय", "बस इतना ही", "धन्यवाद बंद कर", "रुक जाओ"
        )
    }
}
