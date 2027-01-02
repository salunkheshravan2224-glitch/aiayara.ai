package com.example.service

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.DeviceControlManager
import com.example.core.IntentParser
import com.example.core.LanguageDetector
import com.example.core.SiriActivationHelper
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * Draggable Siri-inspired floating AIYARA bubble and voice-command overlay
 * that runs over other apps when SYSTEM_ALERT_WINDOW is explicitly granted.
 * Executes native phone actions, accessibility controls, reminders, weather,
 * and Gemini AI replies directly on top of the current screen with female TTS.
 */
class FloatingAssistantService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var deviceControl: DeviceControlManager
    private lateinit var weatherRepo: WeatherRepository
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var conversationRepo: ConversationRepository
    private lateinit var aiRepo: FirebaseGeminiAiRepository
    private lateinit var intentParser: IntentParser

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var edgeGlowView: SiriEdgeGlowView? = null
    private var panelView: View? = null
    private var panelStatusText: TextView? = null
    private var panelReplyScroll: ScrollView? = null
    private var panelStateChip: TextView? = null
    private var panelSourcesView: TextView? = null
    private var speakChip: TextView? = null
    private var confirmRow: LinearLayout? = null
    private var waveBars: List<View> = emptyList()
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    private var bubblePulseAnimator: ValueAnimator? = null
    private var waveAnimator: ValueAnimator? = null
    private var activeCommandJob: Job? = null
    private var pendingAction: PendingSensitiveAction? = null
    private var lastDetectedLanguage: AssistantLanguage = AssistantLanguage.ENGLISH
    private var currentSettings: AppSettings = AppSettings()
    private var isListening = false
    private var overlayState: String = STATE_IDLE
    private var autoFollowUpTurns = 0

    override fun onCreate() {
        super.onCreate()
        deviceControl = DeviceControlManager(applicationContext)
        weatherRepo = WeatherRepository()
        settingsRepo = SettingsRepository(applicationContext)
        val db = AiyaraDatabase.getInstance(applicationContext)
        conversationRepo = ConversationRepository(db.chatMessageDao(), db.reminderDao())
        aiRepo = FirebaseGeminiAiRepository()
        intentParser = IntentParser(
            deviceControl = deviceControl,
            weatherRepository = weatherRepo,
            onAddReminder = { title, triggerAtMillis -> createLocalReminder(title, triggerAtMillis) }
        )

        serviceScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                currentSettings = s
            }
        }
        initTts()
    }

    private fun initTts() {
        try {
            textToSpeech = TextToSpeech(applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post { applyBubbleStateAnimation(STATE_SPEAKING) }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                handleTtsFinished(utteranceId, failed = false)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                handleTtsFinished(utteranceId, failed = true)
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post {
                                handleTtsFinished(utteranceId, failed = true)
                            }
                        }
                    })
                }
            }
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (windowManager == null) {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        }
        startOverlayNotification()
        if (bubbleView == null) {
            showFloatingBubble()
        }
        _isRunning.value = true
        if (intent?.action == ACTION_WAKE_LISTEN) {
            autoFollowUpTurns = 0
            if (panelView == null) {
                showCommandPanel()
            }
            val initialCmd = intent.getStringExtra(EXTRA_INITIAL_COMMAND)?.trim()
            if (!initialCmd.isNullOrBlank()) {
                handleOverlayCommand(initialCmd)
            } else {
                speakWakeGreetingThenListen()
            }
        }
        return START_STICKY
    }

    private fun handleTtsFinished(utteranceId: String?, failed: Boolean) {
        when (utteranceId) {
            UTTERANCE_WAKE_GREETING -> {
                if (panelView != null) {
                    startOverlaySpeech()
                } else {
                    applyBubbleStateAnimation(STATE_IDLE)
                    WakeWordService.resumeAfterOverlay(this)
                }
            }
            UTTERANCE_REPLY_CLOSE -> {
                dismissPanel()
            }
            UTTERANCE_REPLY_CONTINUE -> {
                if (!failed && panelView != null && currentSettings.continuousConversation &&
                    pendingAction == null && autoFollowUpTurns < MAX_AUTO_FOLLOWUP_TURNS
                ) {
                    autoFollowUpTurns++
                    mainHandler.postDelayed({
                        if (panelView != null && pendingAction == null && !isListening) {
                            startOverlaySpeech(fromAutoContinue = true)
                        }
                    }, 320L)
                } else {
                    applyBubbleStateAnimation(STATE_IDLE)
                    WakeWordService.resumeAfterOverlay(this)
                }
            }
            else -> {
                if (overlayState == STATE_SPEAKING) {
                    applyBubbleStateAnimation(STATE_IDLE)
                }
                WakeWordService.resumeAfterOverlay(this)
            }
        }
    }

    private fun speakWakeGreetingThenListen() {
        val lang = currentSettings.selectedLanguage
        val greeting = when (lang) {
            AssistantLanguage.MARATHI -> "हो, मी ऐकतेय."
            AssistantLanguage.HINDI -> "हाँ, मैं सुन रही हूँ।"
            else -> "Yes, I'm listening."
        }
        updatePanelText("AIYARA: $greeting")
        if (!currentSettings.autoSpeakReplies || !ttsReady || textToSpeech == null) {
            startOverlaySpeech()
            return
        }
        val queued = speakInternal(greeting, lang, currentSettings, UTTERANCE_WAKE_GREETING)
        if (!queued) {
            startOverlaySpeech()
        }
    }

    private fun startOverlayNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_service_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }

        val openPending = PendingIntent.getActivity(
            this,
            200,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPending = PendingIntent.getService(
            this,
            201,
            Intent(this, FloatingAssistantService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aiyara)
            .setContentTitle(getString(R.string.overlay_service_title))
            .setContentText(getString(R.string.overlay_service_text))
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.overlay_service_stop), stopPending)
            .build()

        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {
            // Safe ignore if notification permission is denied on API 33+.
        }
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingBubble() {
        val size = dp(58)
        val container = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#CC00D4FF"),
                    Color.parseColor("#CC3B82F6"),
                    Color.parseColor("#CC9333EA")
                )
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), Color.parseColor("#CCFFFFFF"))
            }
            elevation = dp(10).toFloat()
            contentDescription = "AIYARA floating assistant button"
        }

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.aiyara_user_icon)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setPadding(dp(4), dp(4), dp(4), dp(4))
            clipToOutline = true
        }
        container.addView(icon, LinearLayout.LayoutParams(size - dp(8), size - dp(8)))

        val params = WindowManager.LayoutParams(
            size,
            size,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size - dp(16)
            y = resources.displayMetrics.heightPixels / 3
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    try {
                        windowManager?.updateViewLayout(container, params)
                    } catch (_: Exception) {
                        // Ignore
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        togglePanel()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleParams = params
        bubbleView = container
        try {
            windowManager?.addView(container, params)
            applyBubbleStateAnimation(STATE_IDLE)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun applyBubbleStateAnimation(state: String) {
        overlayState = state
        edgeGlowView?.setAssistantState(state)
        val bubble = bubbleView ?: return
        bubblePulseAnimator?.cancel()
        val colors = when (state) {
            STATE_LISTENING -> intArrayOf(
                Color.parseColor("#E6EC4899"),
                Color.parseColor("#E69333EA"),
                Color.parseColor("#E63B82F6")
            )
            STATE_PROCESSING -> intArrayOf(
                Color.parseColor("#E68B5CF6"),
                Color.parseColor("#E66366F1"),
                Color.parseColor("#E606B6D4")
            )
            STATE_SPEAKING -> intArrayOf(
                Color.parseColor("#E610B981"),
                Color.parseColor("#E600D4FF"),
                Color.parseColor("#E66366F1")
            )
            else -> intArrayOf(
                Color.parseColor("#CC00D4FF"),
                Color.parseColor("#CC3B82F6"),
                Color.parseColor("#CC9333EA")
            )
        }
        bubble.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(2), Color.parseColor("#DDFFFFFF"))
        }

        val (targetScale, durationMs) = when (state) {
            STATE_LISTENING -> 1.14f to 520L
            STATE_PROCESSING -> 1.09f to 700L
            STATE_SPEAKING -> 1.12f to 420L
            else -> 1.05f to 1600L
        }
        bubblePulseAnimator = ValueAnimator.ofFloat(1.0f, targetScale).apply {
            duration = durationMs
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val s = anim.animatedValue as Float
                bubble.scaleX = s
                bubble.scaleY = s
            }
            start()
        }

        panelStateChip?.text = when (state) {
            STATE_LISTENING -> "● Listening"
            STATE_PROCESSING -> "● Thinking"
            STATE_SPEAKING -> "● Speaking"
            else -> "● Ready"
        }
        speakChip?.text = when (state) {
            STATE_LISTENING -> "■ Stop"
            STATE_SPEAKING -> "■ Stop Voice"
            else -> "Speak"
        }
        updateWaveformAnimation(state)
    }

    private fun updateWaveformAnimation(state: String) {
        waveAnimator?.cancel()
        val bars = waveBars
        if (bars.isEmpty()) return
        val active = state == STATE_LISTENING || state == STATE_PROCESSING || state == STATE_SPEAKING
        if (!active) {
            bars.forEach { it.scaleY = 0.25f }
            return
        }
        val color = when (state) {
            STATE_LISTENING -> Color.parseColor("#F472B6")
            STATE_PROCESSING -> Color.parseColor("#A78BFA")
            else -> Color.parseColor("#22D3EE")
        }
        bars.forEach { bar ->
            (bar.background as? GradientDrawable)?.setColor(color)
        }
        waveAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = if (state == STATE_PROCESSING) 1100L else 680L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                val phase = anim.animatedValue as Float
                bars.forEachIndexed { idx, bar ->
                    val wave = kotlin.math.sin((phase + idx * 0.85f).toDouble()).toFloat()
                    bar.scaleY = 0.30f + ((wave + 1f) * 0.5f) * 0.70f
                }
            }
            start()
        }
    }

    private fun togglePanel() {
        if (panelView != null) {
            dismissPanel()
        } else {
            showCommandPanel()
        }
    }

    private fun showCommandPanel() {
        SiriActivationHelper.triggerActivationHaptic(this)
        showEdgeGlowOverlay()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#E6101B38"),
                    Color.parseColor("#EC070E22")
                )
            ).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#6600D4FF"))
            }
            elevation = dp(16).toFloat()
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "AIYARA Voice"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val stateBadge = TextView(this).apply {
            text = "● Ready"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(8), 0, dp(8), 0)
        }
        panelStateChip = stateBadge
        val closeBtn = makeChip("✕") { dismissPanel() }
        headerRow.addView(title)
        headerRow.addView(stateBadge)
        headerRow.addView(closeBtn)
        card.addView(headerRow)

        val waveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
        }
        val bars = mutableListOf<View>()
        repeat(5) {
            val bar = View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(4).toFloat()
                    setColor(Color.parseColor("#38BDF8"))
                }
                scaleY = 0.25f
            }
            val lp = LinearLayout.LayoutParams(dp(6), dp(22)).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            waveRow.addView(bar, lp)
            bars.add(bar)
        }
        waveBars = bars
        card.addView(waveRow)

        val status = TextView(this).apply {
            text = "Hello! I'm AIYARA. Speak any command or question right here."
            setTextColor(Color.parseColor("#E2ECFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(2), 0, dp(4))
        }
        panelStatusText = status
        val replyScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(8)
            }
            addView(status)
        }
        panelReplyScroll = replyScroll
        card.addView(replyScroll)

        val sourcesText = TextView(this).apply {
            visibility = View.GONE
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(2), dp(2), dp(2), dp(6))
            maxLines = 2
        }
        panelSourcesView = sourcesText
        card.addView(sourcesText)

        // Inline confirmation row for sensitive actions (Call, WhatsApp, SMS, Tap Send)
        val confirmContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(2), 0, dp(8))
        }
        confirmContainer.addView(
            makeChip("Confirm", accent = true) { confirmPendingOverlayAction() },
            LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
        )
        confirmContainer.addView(
            makeChip("Cancel") { cancelPendingOverlayAction() },
            LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(6) }
        )
        confirmRow = confirmContainer
        card.addView(confirmContainer)

        // Primary action row
        val primaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val speakBtn = makeChip("Speak", accent = true) {
            when (overlayState) {
                STATE_SPEAKING -> {
                    stopSpeaking()
                    applyBubbleStateAnimation(STATE_IDLE)
                    WakeWordService.resumeAfterOverlay(this)
                }
                else -> startOverlaySpeech()
            }
        }
        speakChip = speakBtn
        primaryRow.addView(
            speakBtn,
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) }
        )
        primaryRow.addView(
            makeChip("Open App") {
                dismissPanel()
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    // Safe ignore
                }
            },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(6) }
        )
        card.addView(primaryRow)

        // Quick accessibility automation row
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        navRow.addView(
            makeChip("Back") { runQuickNavAction("back") },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
        )
        navRow.addView(
            makeChip("Home") { runQuickNavAction("home") },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4); marginStart = dp(4) }
        )
        navRow.addView(
            makeChip("Scroll ↓") { runQuickNavAction("scroll_down") },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4); marginStart = dp(4) }
        )
        navRow.addView(
            makeChip("Scroll ↑") { runQuickNavAction("scroll_up") },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(4) }
        )
        card.addView(navRow)

        val panelWidth = (resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(370))
        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(72)
        }

        panelView = card
        try {
            windowManager?.addView(card, params)
            applyBubbleStateAnimation(overlayState)
        } catch (_: Exception) {
            panelView = null
            removeEdgeGlowOverlay()
        }
    }

    private fun showEdgeGlowOverlay() {
        if (edgeGlowView != null) {
            edgeGlowView?.setAssistantState(overlayState)
            return
        }
        val glow = SiriEdgeGlowView(this).apply {
            isClickable = false
            isFocusable = false
        }
        val glowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        edgeGlowView = glow
        try {
            windowManager?.addView(glow, glowParams)
            glow.setAssistantState(overlayState)
            glow.startGlow()
        } catch (_: Exception) {
            edgeGlowView = null
        }
    }

    private fun removeEdgeGlowOverlay() {
        edgeGlowView?.stopGlow()
        edgeGlowView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
                // Ignore
            }
        }
        edgeGlowView = null
    }

    private fun runQuickNavAction(action: String) {
        val acc = AiyaraAccessibilityService.instance
        val reply = if (acc == null) {
            deviceControl.openSettingsScreen("accessibility")
            "Enable AIYARA Voice Automation in Accessibility Settings first."
        } else {
            when (action) {
                "back" -> if (acc.performBack()) "Went back." else "Couldn't go back."
                "home" -> if (acc.performHome()) "Returned home." else "Couldn't go home."
                "scroll_down" -> if (acc.performScroll(true)) "Scrolled down." else "Nothing scrollable."
                else -> if (acc.performScroll(false)) "Scrolled up." else "Nothing scrollable."
            }
        }
        updatePanelText(reply)
    }

    private fun updatePanelText(text: String) {
        val tv = panelStatusText ?: return
        tv.text = text
        panelReplyScroll?.post {
            val maxHeight = dp(148)
            val measured = tv.lineCount * tv.lineHeight + dp(10)
            val lp = panelReplyScroll?.layoutParams
            if (lp != null) {
                val targetHeight = if (measured > maxHeight) maxHeight else LinearLayout.LayoutParams.WRAP_CONTENT
                if (lp.height != targetHeight) {
                    lp.height = targetHeight
                    panelReplyScroll?.layoutParams = lp
                }
            }
            panelReplyScroll?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun makeChip(label: String, accent: Boolean = false, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                if (accent) {
                    setColor(Color.parseColor("#CC0EA5E9"))
                    setStroke(dp(1), Color.parseColor("#99FFFFFF"))
                } else {
                    setColor(Color.parseColor("#33FFFFFF"))
                    setStroke(dp(1), Color.parseColor("#44FFFFFF"))
                }
            }
            setOnClickListener { onClick() }
        }
    }

    private fun startOverlaySpeech(fromAutoContinue: Boolean = false) {
        stopSpeaking()
        pendingAction = null
        confirmRow?.visibility = View.GONE
        panelSourcesView?.visibility = View.GONE
        if (!fromAutoContinue) {
            autoFollowUpTurns = 0
        }

        if (WakeWordService.isMuted.value || currentSettings.isMicMuted) {
            updatePanelText("Microphone is muted. Unmute in AIYARA Privacy settings.")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            updatePanelText("Grant Microphone permission in AIYARA first.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updatePanelText("Speech recognition unavailable on this device.")
            return
        }
        if (isListening) {
            speechRecognizer?.stopListening()
            isListening = false
            applyBubbleStateAnimation(STATE_PROCESSING)
            return
        }

        // Pause background wake word temporarily so SpeechRecognizer doesn't collide
        WakeWordService.pauseForOverlay(this)

        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
                speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        applyBubbleStateAnimation(STATE_LISTENING)
                        updatePanelText(
                            if (fromAutoContinue) "Listening for follow-up... say \"Stop\" when done."
                            else "Listening... speak a command or question in MR, HI, or EN."
                        )
                    }

                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        isListening = false
                        applyBubbleStateAnimation(STATE_PROCESSING)
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onError(error: Int) {
                        isListening = false
                        applyBubbleStateAnimation(STATE_IDLE)
                        updatePanelText(
                            when (error) {
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Mic was busy. Please tap Speak again."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH ->
                                    if (fromAutoContinue) "Paused listening. Say \"Hey AIYARA\" anytime."
                                    else "Didn't catch that. Tap Speak to try again."
                                else -> "Didn't catch that. Tap Speak to try again."
                            }
                        )
                        WakeWordService.resumeAfterOverlay(this@FloatingAssistantService)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            updatePanelText("\"$partial\"")
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        isListening = false
                        applyBubbleStateAnimation(STATE_PROCESSING)
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                        if (!spoken.isNullOrBlank()) {
                            handleOverlayCommand(spoken)
                        } else {
                            applyBubbleStateAnimation(STATE_IDLE)
                            updatePanelText("No speech detected.")
                            WakeWordService.resumeAfterOverlay(this@FloatingAssistantService)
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
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            updatePanelText("Could not start voice listener.")
            WakeWordService.resumeAfterOverlay(this)
        }
    }

    private fun handleOverlayCommand(spoken: String) {
        activeCommandJob?.cancel()
        activeCommandJob = serviceScope.launch {
            try {
                val settings = try {
                    settingsRepo.settingsFlow.first()
                } catch (_: Exception) {
                    currentSettings
                }
                currentSettings = settings

                val replyLang = LanguageDetector.detect(spoken, settings.selectedLanguage)
                lastDetectedLanguage = replyLang

                // Voice dismissal for hands-free Continuous Conversation Mode (exact/short phrases only)
                val lowerSpoken = spoken.lowercase().trim().trimEnd('.', '!', '?')
                val hasDeviceNoun = listOf("flashlight", "torch", "light", "flash", "alarm", "timer", "volume", "call", "फ्लॅशलाइट", "फ्लैशलाइट", "टॉर्च", "अलार्म", "टायमर", "कॉल").any {
                    lowerSpoken.contains(it)
                }
                if (!hasDeviceNoun && STOP_CONVERSATION_PHRASES.any { lowerSpoken == it || lowerSpoken == "hey aiyara $it" || lowerSpoken == "aiyara $it" }) {
                    val bye = when (replyLang) {
                        AssistantLanguage.MARATHI -> "ठीक आहे, मी थांबतेय. गरज पडल्यास पुन्हा बोलवा."
                        AssistantLanguage.HINDI -> "ठीक है, मैं रुक रही हूँ। जरूरत हो तो फिर बुलाइए।"
                        else -> "Okay, call me anytime."
                    }
                    updatePanelText("AIYARA: $bye")
                    speakReplyOrFinish(bye, replyLang, settings, UTTERANCE_REPLY_CLOSE)
                    return@launch
                }

                updatePanelText("You: $spoken\nWorking on it...")

                // Save spoken request to local history
                try {
                    conversationRepo.addMessage(
                        ChatMessageEntity(
                            text = spoken,
                            isFromUser = true,
                            languageCode = replyLang.code
                        )
                    )
                } catch (_: Exception) {
                    // Non-fatal
                }

                // 1. Try executing native Android commands, app launches, accessibility actions,
                //    weather, alarms, reminders, volume, flashlight, calls, WhatsApp, notifications, etc.
                val nativeResult = intentParser.tryHandleCommand(
                    rawText = spoken,
                    language = replyLang,
                    defaultWeatherCity = settings.weatherCity
                )

                if (nativeResult != null) {
                    pendingAction = nativeResult.pendingConfirmation
                    confirmRow?.visibility = if (pendingAction != null) View.VISIBLE else View.GONE

                    val replyText = nativeResult.spokenReply
                    updatePanelText("You: $spoken\n\nAIYARA: $replyText")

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

                // 2. General conversational / live web search question -> answer right over the current app
                mainHandler.post {
                    panelSourcesView?.visibility = View.GONE
                    updatePanelText("You: $spoken\n\nAIYARA is thinking...")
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
                            mainHandler.post {
                                updatePanelText("You: $spoken\n\n$stage")
                            }
                        }
                    },
                    onPartial = { partial ->
                        mainHandler.post {
                            updatePanelText("You: $spoken\n\nAIYARA: $partial")
                        }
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

                updatePanelText("You: $spoken\n\nAIYARA: $replyText")
                updateOverlaySources(citations, usedSearch)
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
                applyBubbleStateAnimation(STATE_IDLE)
                updatePanelText("Couldn't complete that: ${e.localizedMessage ?: "unexpected error"}")
                WakeWordService.resumeAfterOverlay(this@FloatingAssistantService)
            }
        }
    }

    private fun confirmPendingOverlayAction() {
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
                    false to "Could not find a Send button on screen. Please tap Send manually."
                }
            }
        }

        val tag = when (action) {
            is PendingSensitiveAction.PhoneCall -> "Phone Call"
            is PendingSensitiveAction.SendSms -> "SMS"
            is PendingSensitiveAction.WhatsAppMessage -> "WhatsApp"
            is PendingSensitiveAction.AccessibilitySend -> "Accessibility Send"
        }

        updatePanelText("AIYARA: ${result.second}")
        serviceScope.launch {
            try {
                conversationRepo.addMessage(
                    ChatMessageEntity(
                        text = result.second,
                        isFromUser = false,
                        languageCode = lastDetectedLanguage.code,
                        actionTag = tag,
                        actionSucceeded = result.first
                    )
                )
            } catch (_: Exception) {
                // Non-fatal
            }
        }
        speakReplyOrFinish(result.second, lastDetectedLanguage, currentSettings)
    }

    private fun updateOverlaySources(citations: List<SourceCitation>, usedSearch: Boolean) {
        val sv = panelSourcesView ?: return
        if (citations.isEmpty()) {
            sv.visibility = if (usedSearch) View.VISIBLE else View.GONE
            if (usedSearch) {
                sv.text = "Grounded with Google Search"
                sv.setOnClickListener(null)
            }
            return
        }
        val names = citations.take(3).joinToString(" • ") { it.domain }
        sv.text = "Sources: $names  ↗"
        sv.visibility = View.VISIBLE
        val primaryUrl = citations.first().url
        sv.setOnClickListener {
            if (CitationCodec.isSafeWebUrl(primaryUrl)) {
                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(primaryUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                } catch (_: Exception) {
                    // Ignore if no browser available
                }
            }
        }
    }

    private fun cancelPendingOverlayAction() {
        pendingAction = null
        confirmRow?.visibility = View.GONE
        updatePanelText("Action cancelled.")
        applyBubbleStateAnimation(STATE_IDLE)
        WakeWordService.resumeAfterOverlay(this)
    }

    private suspend fun createLocalReminder(title: String, triggerAtMillis: Long): Boolean {
        return try {
            val clean = title.trim().ifBlank { "Reminder" }
            val entity = ReminderEntity(title = clean, triggerAtMillis = triggerAtMillis)
            val id = conversationRepo.addReminder(entity)
            ReminderReceiver.schedule(applicationContext, id, clean, triggerAtMillis)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun speakReplyOrFinish(
        text: String,
        language: AssistantLanguage,
        settings: AppSettings,
        utteranceId: String? = null
    ) {
        val targetUtterance = utteranceId ?: when {
            pendingAction != null -> UTTERANCE_REPLY_FINAL
            settings.continuousConversation && autoFollowUpTurns < MAX_AUTO_FOLLOWUP_TURNS -> UTTERANCE_REPLY_CONTINUE
            else -> UTTERANCE_REPLY_FINAL
        }
        if (!settings.autoSpeakReplies || !ttsReady || text.isBlank() || textToSpeech == null) {
            handleTtsFinished(targetUtterance, failed = true)
            return
        }
        val queued = speakInternal(text, language, settings, targetUtterance)
        if (!queued) {
            handleTtsFinished(targetUtterance, failed = true)
        }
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
            val allVoices = tts.voices.orEmpty()
            val chosenVoice = allVoices.firstOrNull {
                settings.selectedVoiceName.isNotBlank() &&
                    it.name == settings.selectedVoiceName &&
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

            tts.setSpeechRate(settings.speechRate.coerceIn(0.6f, 1.5f))
            tts.setPitch(settings.speechPitch.coerceIn(0.75f, 1.4f))

            val cleanText = text
                .replace(Regex("\\*\\*|__|`|#"), "")
                .trim()

            applyBubbleStateAnimation(STATE_SPEAKING)
            tts.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.SUCCESS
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

    private fun isLikelyFemaleVoice(name: String): Boolean {
        val lower = name.lowercase()
        val femaleHints = listOf("female", "woman", "sfg", "hia", "hic", "mra", "iob", "iod", "iom", "tpf", "tpc", "x-sfg", "-f-", "f0")
        val maleHints = listOf("male", "man", "hid", "hie", "iog", "iol", "tpd", "-m-", "m0")
        if (maleHints.any { lower.contains(it) }) return false
        return femaleHints.any { lower.contains(it) }
    }

    private fun dismissPanel() {
        isListening = false
        pendingAction = null
        activeCommandJob?.cancel()
        stopSpeaking()
        waveAnimator?.cancel()
        waveAnimator = null
        waveBars = emptyList()
        panelStateChip = null
        speakChip = null
        confirmRow = null
        panelReplyScroll = null
        applyBubbleStateAnimation(STATE_IDLE)
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
            // Ignore
        }
        panelView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
                // Ignore
            }
        }
        panelView = null
        panelStatusText = null
        removeEdgeGlowOverlay()
        WakeWordService.resumeAfterOverlay(this)
    }

    override fun onDestroy() {
        bubblePulseAnimator?.cancel()
        bubblePulseAnimator = null
        dismissPanel()
        serviceScope.cancel()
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
        if (::deviceControl.isInitialized) {
            deviceControl.release()
        }
        bubbleView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
                // Ignore
            }
        }
        bubbleView = null
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
            // Ignore
        }
        _isRunning.value = false
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "aiyara_floating_overlay"
        const val NOTIFICATION_ID = 4205
        const val ACTION_STOP = "com.example.action.STOP_FLOATING_OVERLAY"
        const val ACTION_WAKE_LISTEN = "com.example.action.WAKE_LISTEN_OVERLAY"
        const val EXTRA_VOICE_COMMAND = "extra_overlay_voice_command"
        const val EXTRA_INITIAL_COMMAND = "extra_initial_wake_command"
        const val STATE_IDLE = "idle"
        const val STATE_LISTENING = "listening"
        const val STATE_PROCESSING = "processing"
        const val STATE_SPEAKING = "speaking"

        private const val UTTERANCE_WAKE_GREETING = "aiyara_wake_greeting"
        private const val UTTERANCE_REPLY_CONTINUE = "aiyara_reply_continue"
        private const val UTTERANCE_REPLY_CLOSE = "aiyara_reply_close"
        private const val UTTERANCE_REPLY_FINAL = "aiyara_reply_final"
        private const val MAX_AUTO_FOLLOWUP_TURNS = 6

        private val STOP_CONVERSATION_PHRASES = listOf(
            "stop listening", "goodbye", "bye aiyara", "bye", "that's all",
            "never mind", "cancel", "close assistant", "बंद कर", "थांब",
            "बाय", "बस इतना ही", "धन्यवाद बंद कर", "रुक जाओ"
        )

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            return try {
                context.startService(Intent(context, FloatingAssistantService::class.java))
                true
            } catch (_: Exception) {
                false
            }
        }

        fun wakeAndListen(context: Context, initialCommand: String? = null): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            return try {
                val intent = Intent(context, FloatingAssistantService::class.java).apply {
                    action = ACTION_WAKE_LISTEN
                    if (!initialCommand.isNullOrBlank()) {
                        putExtra(EXTRA_INITIAL_COMMAND, initialCommand)
                    }
                }
                context.startService(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, FloatingAssistantService::class.java))
            } catch (_: Exception) {
                // Ignore
            }
            _isRunning.value = false
        }
    }
}
