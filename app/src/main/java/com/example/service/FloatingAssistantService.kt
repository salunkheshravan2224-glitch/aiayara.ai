package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.animation.AccelerateDecelerateInterpolator
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Draggable Siri-inspired floating AIYARA bubble and quick voice-command overlay
 * that runs over other apps when SYSTEM_ALERT_WINDOW is explicitly granted.
 */
class FloatingAssistantService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var panelView: View? = null
    private var panelStatusText: TextView? = null
    private var panelStateChip: TextView? = null
    private var waveBars: List<View> = emptyList()
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var bubblePulseAnimator: ValueAnimator? = null
    private var waveAnimator: ValueAnimator? = null
    private var isListening = false
    private var overlayState: String = STATE_IDLE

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
            if (panelView == null) {
                showCommandPanel()
            }
            startOverlaySpeech()
        }
        return START_STICKY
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
            text = "Hello! I'm AIYARA. Tap Speak or use hands-free controls."
            setTextColor(Color.parseColor("#B8C7E8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(4), 0, dp(10))
        }
        panelStatusText = status
        card.addView(status)

        // Primary action row
        val primaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        primaryRow.addView(
            makeChip("🎙 Speak", accent = true) { startOverlaySpeech() },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) }
        )
        primaryRow.addView(
            makeChip("Open App") {
                dismissPanel()
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(WakeWordService.EXTRA_WAKE_TRIGGERED, true)
                }
                startActivity(intent)
            },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(6) }
        )
        card.addView(primaryRow)

        // Quick accessibility automation row
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val acc = AiyaraAccessibilityService.instance
        navRow.addView(
            makeChip("Back") {
                val ok = acc?.performBack() == true
                panelStatusText?.text = if (ok) "Went back." else "Enable Accessibility in AIYARA Controls."
            },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
        )
        navRow.addView(
            makeChip("Home") {
                val ok = acc?.performHome() == true
                panelStatusText?.text = if (ok) "Returned home." else "Enable Accessibility in AIYARA Controls."
            },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4); marginStart = dp(4) }
        )
        navRow.addView(
            makeChip("Scroll ↓") {
                val ok = acc?.performScroll(true) == true
                panelStatusText?.text = if (ok) "Scrolled down." else "Enable Accessibility in AIYARA Controls."
            },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4); marginStart = dp(4) }
        )
        navRow.addView(
            makeChip("Scroll ↑") {
                val ok = acc?.performScroll(false) == true
                panelStatusText?.text = if (ok) "Scrolled up." else "Enable Accessibility in AIYARA Controls."
            },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(4) }
        )
        card.addView(navRow)

        val panelWidth = (resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(360))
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
        } catch (_: Exception) {
            panelView = null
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

    private fun startOverlaySpeech() {
        if (WakeWordService.isMuted.value) {
            panelStatusText?.text = "Microphone is muted. Unmute in AIYARA Privacy settings."
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            panelStatusText?.text = "Grant Microphone permission in AIYARA first."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            panelStatusText?.text = "Speech recognition unavailable on this device."
            return
        }
        if (isListening) {
            speechRecognizer?.stopListening()
            isListening = false
            applyBubbleStateAnimation(STATE_PROCESSING)
            return
        }
        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
                speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        applyBubbleStateAnimation(STATE_LISTENING)
                        panelStatusText?.text = "Listening... speak in MR, HI, or EN."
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
                        panelStatusText?.text = "Didn't catch that. Tap Speak to try again."
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            panelStatusText?.text = "\"$partial\""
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
                            panelStatusText?.text = "No speech detected."
                        }
                    }
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            panelStatusText?.text = "Could not start voice listener."
        }
    }

    private fun handleOverlayCommand(spoken: String) {
        val lower = spoken.lowercase()
        val acc = AiyaraAccessibilityService.instance
        val handledRightHere: String? = when {
            lower.contains("scroll down") || lower.contains("खाली स्क्रोल") || lower.contains("नीचे स्क्रोल") -> {
                if (acc?.performScroll(true) == true) "Scrolled down." else "Enable Accessibility first."
            }
            lower.contains("scroll up") || lower.contains("वर स्क्रोल") || lower.contains("ऊपर स्क्रोल") -> {
                if (acc?.performScroll(false) == true) "Scrolled up." else "Enable Accessibility first."
            }
            lower.contains("go back") || lower == "back" || lower.contains("मागे जा") || lower.contains("पीछे जाओ") -> {
                if (acc?.performBack() == true) "Went back." else "Enable Accessibility first."
            }
            lower.contains("go home") || lower.contains("home screen") || lower.contains("होम स्क्रीन") -> {
                if (acc?.performHome() == true) "Returned home." else "Enable Accessibility first."
            }
            lower.contains("lock phone") || lower.contains("lock screen") || lower.contains("लॉक कर") || lower.contains("लॉक करो") -> {
                acc?.performLockScreen()?.second ?: "Enable Accessibility first."
            }
            lower.contains("take a picture") || lower.contains("take photo") || lower.contains("click photo") || lower.contains("फोटो काढा") || lower.contains("फोटो लो") -> {
                if (acc?.triggerCameraShutter() == true) "Shutter tapped!" else null
            }
            lower.contains("switch camera") || lower.contains("flip camera") -> {
                if (acc?.switchCameraLens() == true) "Switched camera." else null
            }
            else -> null
        }

        if (handledRightHere != null) {
            applyBubbleStateAnimation(STATE_SPEAKING)
            panelStatusText?.text = "$spoken\n→ $handledRightHere"
            panelView?.postDelayed({
                if (overlayState == STATE_SPEAKING) applyBubbleStateAnimation(STATE_IDLE)
            }, 1800L)
            return
        }

        // Route full AI / WhatsApp / Call / App Launch commands into AIYARA MainActivity
        applyBubbleStateAnimation(STATE_IDLE)
        dismissPanel()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_VOICE_COMMAND, spoken)
        }
        startActivity(launchIntent)
    }

    private fun dismissPanel() {
        isListening = false
        waveAnimator?.cancel()
        waveAnimator = null
        waveBars = emptyList()
        panelStateChip = null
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
    }

    override fun onDestroy() {
        bubblePulseAnimator?.cancel()
        bubblePulseAnimator = null
        dismissPanel()
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {
            // Ignore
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
        const val STATE_IDLE = "idle"
        const val STATE_LISTENING = "listening"
        const val STATE_PROCESSING = "processing"
        const val STATE_SPEAKING = "speaking"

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

        fun wakeAndListen(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            return try {
                val intent = Intent(context, FloatingAssistantService::class.java).apply {
                    action = ACTION_WAKE_LISTEN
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
