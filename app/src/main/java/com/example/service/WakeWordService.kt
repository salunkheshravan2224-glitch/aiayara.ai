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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class WakeWordService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isRunning = false
    private var isRestartScheduled = false
    private var isTemporarilyPaused = false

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
                            val delayMs = when (error) {
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 2500L
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                                    stopSelf()
                                    return
                                }
                                else -> 1600L
                            }
                            scheduleRestart(delayMs)
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            checkMatches(partialResults)
                        }

                        override fun onResults(results: Bundle?) {
                            if (!checkMatches(results)) {
                                scheduleRestart(900L)
                            }
                        }
                    })
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                }
                recognizer?.startListening(intent)
            } catch (_: Exception) {
                scheduleRestart(3000L)
            }
        }
    }

    private fun checkMatches(bundle: Bundle?): Boolean {
        val matches = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        val detected = matches.any { phrase ->
            val p = phrase.lowercase()
            p.contains("hey aiyara") ||
                p.contains("hi aiyara") ||
                p.contains("hello aiyara") ||
                p.contains("aiyara") ||
                p.contains("अयारा") ||
                p.contains("ऐयारा")
        }
        if (detected) {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            val isLocked = km?.isKeyguardLocked == true
            val isScreenOn = pm?.isInteractive != false
            val triggeredOverlay = isScreenOn &&
                !isLocked &&
                Settings.canDrawOverlays(this) &&
                FloatingAssistantService.wakeAndListen(this)
            if (!triggeredOverlay) {
                val wakeIntent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_WAKE_TRIGGERED, true)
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
            }
            scheduleRestart(3500L)
            return true
        }
        return false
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
        _isActive.value = false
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
