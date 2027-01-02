package com.example.service

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.SettingsRepository
import com.example.data.model.AssistantLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class WakeWordService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recognizer: SpeechRecognizer? = null
    private var preferredLanguage: AssistantLanguage = AssistantLanguage.AUTO
    private var isRunning = false
    private var isRestartScheduled = false
    private var isTemporarilyPaused = false
    private var partialWakePending = false

    override fun onCreate() {
        super.onCreate()
        val settingsRepo = SettingsRepository(applicationContext)
        serviceScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                preferredLanguage = s.selectedLanguage
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                _isMuted.value = !_isMuted.value
                if (_isMuted.value) {
                    pauseRecognition()
                } else if (isRunning) {
                    startWakeListeningLoop()
                }
                startForegroundNotification()
                return START_STICKY
            }
            ACTION_SET_MUTE -> {
                val muted = intent.getBooleanExtra(EXTRA_MUTED, false)
                _isMuted.value = muted
                if (muted) {
                    pauseRecognition()
                } else if (isRunning && !isTemporarilyPaused) {
                    startWakeListeningLoop()
                }
                startForegroundNotification()
                return START_STICKY
            }
            ACTION_PAUSE_TEMP -> {
                isTemporarilyPaused = true
                pauseRecognition()
                return START_STICKY
            }
            ACTION_RESUME_TEMP -> {
                isTemporarilyPaused = false
                if (isRunning && !_isMuted.value) {
                    scheduleRestart(900L)
                }
                return START_STICKY
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundNotification()
        if (!isRunning) {
            isRunning = true
            _isActive.value = true
            if (!_isMuted.value) {
                startWakeListeningLoop()
            }
        }
        return START_STICKY
    }

    private fun pauseRecognition() {
        handler.removeCallbacksAndMessages(null)
        isRestartScheduled = false
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wake_service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.wake_service_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, WakeWordService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = Intent(this, WakeWordService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val mutePending = PendingIntent.getService(
            this,
            102,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muted = _isMuted.value
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aiyara)
            .setContentTitle(
                getString(if (muted) R.string.wake_service_muted_title else R.string.wake_service_title)
            )
            .setContentText(
                getString(if (muted) R.string.wake_service_muted_text else R.string.wake_service_text)
            )
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, getString(if (muted) R.string.wake_service_unmute else R.string.wake_service_mute), mutePending)
            .addAction(0, getString(R.string.wake_service_stop), stopPending)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (_: Exception) {
            // Gracefully stop if Android 14+ blocks background microphone FGS start
            stopSelf()
        }
    }

    private fun startWakeListeningLoop() {
        handler.post {
            if (!isRunning || _isMuted.value || isTemporarilyPaused) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                stopSelf()
                return@post
            }
            try {
                if (recognizer == null) {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(this)
                    recognizer?.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) = Unit
                        override fun onBeginningOfSpeech() = Unit
                        override fun onRmsChanged(rmsdB: Float) = Unit
                        override fun onBufferReceived(buffer: ByteArray?) = Unit
                        override fun onEndOfSpeech() = Unit
                        override fun onEvent(eventType: Int, params: Bundle?) = Unit

                        override fun onError(error: Int) {
                            partialWakePending = false
                            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                            val screenOn = pm?.isInteractive != false
                            val delayMs = when (error) {
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> if (screenOn) 2500L else 8000L
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                                    stopSelf()
                                    return
                                }
                                else -> if (screenOn) 1400L else 5000L
                            }
                            scheduleRestart(delayMs)
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            if (partialWakePending) return
                            val hit = extractWakeMatch(partialResults) ?: return
                            if (hit.second.length >= 3) {
                                // Already captured a trailing command — trigger immediately
                                partialWakePending = true
                                triggerWake(hit.second)
                            } else {
                                // Wait briefly for onResults so "Hey AIYARA open YouTube" isn't split
                                partialWakePending = true
                                handler.postDelayed({
                                    if (partialWakePending) {
                                        partialWakePending = false
                                        triggerWake(null)
                                    }
                                }, 950L)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            val wasPartialPending = partialWakePending
                            partialWakePending = false
                            val hit = extractWakeMatch(results)
                            if (hit != null) {
                                triggerWake(hit.second.takeIf { it.length >= 3 })
                            } else if (wasPartialPending) {
                                triggerWake(null)
                            } else {
                                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                                val screenOn = pm?.isInteractive != false
                                scheduleRestart(if (screenOn) 750L else 4500L)
                            }
                        }
                    })
                }
                val localeTag = when (preferredLanguage) {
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
                recognizer?.startListening(intent)
            } catch (_: Exception) {
                scheduleRestart(3000L)
            }
        }
    }

    private fun extractWakeMatch(bundle: Bundle?): Pair<String, String>? {
        val matches = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        for (phrase in matches) {
            val match = WAKE_PHRASE_REGEX.find(phrase)
            if (match != null) {
                val trailing = phrase.substring(match.range.last + 1)
                    .trim(' ', ',', '.', '!', '?', ':', '-')
                return phrase to trailing
            }
        }
        return null
    }

    private fun triggerWake(initialCommand: String?) {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isLocked = km?.isKeyguardLocked == true
        val isScreenOn = pm?.isInteractive != false
        val triggeredOverlay = isScreenOn &&
            !isLocked &&
            Settings.canDrawOverlays(this) &&
            FloatingAssistantService.wakeAndListen(this, initialCommand)
        if (triggeredOverlay) {
            // Pause immediately so FloatingAssistantService gets clean mic access
            isTemporarilyPaused = true
            pauseRecognition()
            return
        }
        val wakeIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WAKE_TRIGGERED, true)
            if (!initialCommand.isNullOrBlank()) {
                putExtra(FloatingAssistantService.EXTRA_VOICE_COMMAND, initialCommand)
            }
        }
        val launched = try {
            startActivity(wakeIntent)
            true
        } catch (_: Exception) {
            false
        }
        if (!launched || !isScreenOn || isLocked) {
            postWakeFallbackNotification(wakeIntent)
        }
        scheduleRestart(if (isScreenOn) 3500L else 6000L)
    }

    private fun postWakeFallbackNotification(wakeIntent: Intent) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                WAKE_ALERT_CHANNEL_ID,
                getString(R.string.wake_alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.wake_alert_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }
        val pending = PendingIntent.getActivity(
            this,
            103,
            wakeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alert = NotificationCompat.Builder(this, WAKE_ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aiyara)
            .setContentTitle(getString(R.string.wake_alert_title))
            .setContentText(getString(R.string.wake_alert_text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        try {
            manager.notify(WAKE_ALERT_NOTIFICATION_ID, alert)
        } catch (_: SecurityException) {
            // Ignore if POST_NOTIFICATIONS is not granted
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!isRunning || isRestartScheduled) return
        isRestartScheduled = true
        handler.postDelayed({
            isRestartScheduled = false
            startWakeListeningLoop()
        }, delayMs)
    }

    override fun onDestroy() {
        isRunning = false
        partialWakePending = false
        _isActive.value = false
        serviceScope.cancel()
        handler.removeCallbacksAndMessages(null)
        try {
            recognizer?.destroy()
            recognizer = null
        } catch (_: Exception) {
            // Ignore
        }
        super.onDestroy()
    }

    companion object {
        private val WAKE_PHRASE_REGEX = Regex(
            "(?i)(?:hey|hi|hello|ok|okay)?\\s*(?:aiyara|ayara|aiara|eyara|अयारा|ऐयारा|आयारा|एयारा)"
        )
        const val CHANNEL_ID = "aiyara_wake_word"
        const val NOTIFICATION_ID = 4201
        const val WAKE_ALERT_CHANNEL_ID = "aiyara_wake_alert"
        const val WAKE_ALERT_NOTIFICATION_ID = 4202
        const val ACTION_STOP = "com.example.action.STOP_WAKE_WORD"
        const val ACTION_TOGGLE_MUTE = "com.example.action.TOGGLE_MUTE_WAKE_WORD"
        const val ACTION_SET_MUTE = "com.example.action.SET_MUTE_WAKE_WORD"
        const val ACTION_PAUSE_TEMP = "com.example.action.PAUSE_TEMP_WAKE_WORD"
        const val ACTION_RESUME_TEMP = "com.example.action.RESUME_TEMP_WAKE_WORD"
        const val EXTRA_MUTED = "extra_muted"
        const val EXTRA_WAKE_TRIGGERED = "extra_wake_triggered"

        private val _isMuted = MutableStateFlow(false)
        val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

        private val _isActive = MutableStateFlow(false)
        val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

        fun start(context: Context): Boolean {
            return try {
                val intent = Intent(context, WakeWordService::class.java)
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalStateException) {
                // Covers ForegroundServiceStartNotAllowedException on API 31+
                false
            } catch (_: Exception) {
                false
            }
        }

        fun setMuted(context: Context, muted: Boolean) {
            _isMuted.value = muted
            if (_isActive.value) {
                try {
                    val intent = Intent(context, WakeWordService::class.java).apply {
                        action = ACTION_SET_MUTE
                        putExtra(EXTRA_MUTED, muted)
                    }
                    context.startService(intent)
                } catch (_: Exception) {
                    // Ignore
                }
            }
        }

        fun pauseForOverlay(context: Context) {
            if (_isActive.value) {
                try {
                    context.startService(Intent(context, WakeWordService::class.java).apply {
                        action = ACTION_PAUSE_TEMP
                    })
                } catch (_: Exception) {
                    // Ignore
                }
            }
        }

        fun resumeAfterOverlay(context: Context) {
            if (_isActive.value) {
                try {
                    context.startService(Intent(context, WakeWordService::class.java).apply {
                        action = ACTION_RESUME_TEMP
                    })
                } catch (_: Exception) {
                    // Ignore
                }
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, WakeWordService::class.java))
            } catch (_: Exception) {
                // Ignore
            }
            _isActive.value = false
        }
    }
}
