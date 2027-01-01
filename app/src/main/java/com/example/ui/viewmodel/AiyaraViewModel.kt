package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.location.LocationManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.DeviceControlManager
import com.example.core.IntentParser
import com.example.core.LanguageDetector
import com.example.core.SpeechManager
import com.example.core.WallpaperStorage
import com.example.data.ai.AiRepository
import com.example.data.ai.LocalPlaceholderAiRepository
import com.example.data.local.AiyaraDatabase
import com.example.data.local.ConversationRepository
import com.example.data.local.SettingsRepository
import com.example.data.model.AiResult
import com.example.data.model.AppSettings
import com.example.data.model.AppUsageItem
import com.example.data.model.AssistantLanguage
import com.example.data.model.AssistantOrbState
import com.example.data.model.BatteryInfo
import com.example.data.model.ChatMessageEntity
import com.example.data.model.InstalledAppInfo
import com.example.data.model.PendingSensitiveAction
import com.example.data.model.ReminderEntity
import com.example.data.model.VoiceOption
import com.example.data.model.WeatherInfo
import com.example.data.remote.WeatherRepository
import com.example.service.ReminderReceiver
import com.example.service.WakeWordService
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AssistantCardSnapshot(
    val latestWeather: WeatherInfo? = null,
    val weatherLoading: Boolean = false,
    val weatherError: String? = null,
    val batteryInfo: BatteryInfo? = null,
    val lastCalcExpression: String? = null,
    val lastCalcResult: String? = null,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val appUsage: List<AppUsageItem> = emptyList(),
    val hasUsageAccess: Boolean = false,
    val mediaVolume: Float = 0.5f,
    val windowBrightness: Float = -1f,
    val canWriteSystemSettings: Boolean = false
)

class AiyaraViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val db = AiyaraDatabase.getInstance(context)
    private val conversationRepo = ConversationRepository(db.chatMessageDao(), db.reminderDao())
    private val settingsRepo = SettingsRepository(context)
    private val weatherRepo = WeatherRepository()
    private val aiRepo: AiRepository = LocalPlaceholderAiRepository()
    val deviceControl = DeviceControlManager(context)

    val speechManager = SpeechManager(
        context = context,
        onFinalTranscript = { transcript -> submitUserInput(transcript) },
        onSpeechError = { err ->
            _statusBanner.value = err
            _isThinking.value = false
        }
    )

    private val intentParser = IntentParser(
        deviceControl = deviceControl,
        weatherRepository = weatherRepo,
        onAddReminder = { title, triggerAt ->
            createReminder(title, triggerAt)
        }
    )

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val messages: StateFlow<List<ChatMessageEntity>> = conversationRepo.messages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = conversationRepo.reminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableVoices: StateFlow<List<VoiceOption>> = speechManager.availableVoices
    val audioLevel: StateFlow<Float> = speechManager.audioLevel
    val partialText: StateFlow<String> = speechManager.partialText
    val isTorchOn: StateFlow<Boolean> = deviceControl.isTorchOn
    val isLiveAiConnected: Boolean = aiRepo.isLiveAiConnected

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    val orbState: StateFlow<AssistantOrbState> = combine(
        speechManager.isListening,
        _isThinking,
        speechManager.isSpeaking
    ) { listening, thinking, speaking ->
        when {
            listening -> AssistantOrbState.LISTENING
            thinking -> AssistantOrbState.THINKING
            speaking -> AssistantOrbState.SPEAKING
            else -> AssistantOrbState.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AssistantOrbState.IDLE)

    private val _activeDetectedLanguage = MutableStateFlow(AssistantLanguage.ENGLISH)
    val activeDetectedLanguage: StateFlow<AssistantLanguage> = _activeDetectedLanguage.asStateFlow()

    private val _latestReply = MutableStateFlow<ChatMessageEntity?>(null)
    val latestReply: StateFlow<ChatMessageEntity?> = _latestReply.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _pendingAction = MutableStateFlow<PendingSensitiveAction?>(null)
    val pendingAction: StateFlow<PendingSensitiveAction?> = _pendingAction.asStateFlow()

    private val _snapshot = MutableStateFlow(AssistantCardSnapshot())
    val snapshot: StateFlow<AssistantCardSnapshot> = _snapshot.asStateFlow()

    private val _wallpaperBitmap = MutableStateFlow<Bitmap?>(null)
    val wallpaperBitmap: StateFlow<Bitmap?> = _wallpaperBitmap.asStateFlow()

    init {
        refreshDeviceSnapshot()
        viewModelScope.launch {
            var loadedPath = ""
            settingsRepo.settingsFlow.collect { s ->
                if (_snapshot.value.latestWeather == null && !_snapshot.value.weatherLoading) {
                    refreshWeather(s.weatherCity)
                }
                if (s.wallpaperPath != loadedPath) {
                    loadedPath = s.wallpaperPath
                    _wallpaperBitmap.value = if (loadedPath.isNotBlank()) {
                        WallpaperStorage.loadBitmap(loadedPath)
                    } else {
                        null
                    }
                }
            }
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun reportStatus(message: String) {
        _statusBanner.value = message
    }

    fun onMicClicked() {
        val current = orbState.value
        when (current) {
            AssistantOrbState.LISTENING -> speechManager.stopListening()
            AssistantOrbState.SPEAKING -> speechManager.stopSpeaking()
            else -> {
                _statusBanner.value = null
                speechManager.startListening(settings.value.selectedLanguage)
            }
        }
    }

    fun startListeningFromWakeWord() {
        _statusBanner.value = "Hey AIYARA detected — listening..."
        speechManager.startListening(settings.value.selectedLanguage)
    }

    fun stopSpeaking() {
        speechManager.stopSpeaking()
    }

    fun speakMessage(text: String, languageCode: String) {
        val lang = AssistantLanguage.fromCode(languageCode)
        val s = settings.value
        speechManager.speak(text, lang, s.selectedVoiceName, s.speechRate, s.speechPitch)
    }

    fun previewVoice(voiceName: String) {
        val s = settings.value
        val sample = when (s.selectedLanguage) {
            AssistantLanguage.MARATHI -> "नमस्कार! मी अयारा एआय आहे. तुमचा आवाज, तुमचे जग."
            AssistantLanguage.HINDI -> "नमस्ते! मैं अयारा एआई हूँ। आपकी आवाज़, आपकी दुनिया।"
            else -> "Hello, I am AIYARA AI. Your voice, your world, your AI."
        }
        speechManager.speak(sample, s.selectedLanguage, voiceName, s.speechRate, s.speechPitch)
    }

    fun submitUserInput(rawInput: String) {
        val text = rawInput.trim()
        if (text.isEmpty()) return

        _statusBanner.value = null
        val s = settings.value
        val detected = LanguageDetector.detect(text, s.selectedLanguage)
        _activeDetectedLanguage.value = detected

        viewModelScope.launch {
            _isThinking.value = true
            conversationRepo.addMessage(
                ChatMessageEntity(
                    text = text,
                    isFromUser = true,
                    languageCode = detected.code
                )
            )

            try {
                val handled = intentParser.tryHandleCommand(
                    rawText = text,
                    language = detected,
                    defaultWeatherCity = s.weatherCity
                )

                val replyEntity = if (handled != null) {
                    handled.weatherInfo?.let { w ->
                        _snapshot.value = _snapshot.value.copy(latestWeather = w, weatherError = null)
                    }
                    handled.batteryInfo?.let { b ->
                        _snapshot.value = _snapshot.value.copy(batteryInfo = b)
                    }
                    if (handled.calculatorExpression != null && handled.calculatorValue != null) {
                        _snapshot.value = _snapshot.value.copy(
                            lastCalcExpression = handled.calculatorExpression,
                            lastCalcResult = handled.calculatorValue
                        )
                    }
                    handled.pendingConfirmation?.let { pending ->
                        _pendingAction.value = pending
                    }
                    ChatMessageEntity(
                        text = handled.spokenReply,
                        isFromUser = false,
                        languageCode = detected.code,
                        actionTag = handled.actionTag,
                        actionSucceeded = handled.succeeded,
                        isAiPlaceholder = false
                    )
                } else {
                    when (val aiResult = aiRepo.ask(text, detected)) {
                        is AiResult.PlaceholderReply -> ChatMessageEntity(
                            text = aiResult.text,
                            isFromUser = false,
                            languageCode = aiResult.language.code,
                            actionTag = "Sample AI",
                            actionSucceeded = true,
                            isAiPlaceholder = true
                        )
                        is AiResult.Error -> ChatMessageEntity(
                            text = aiResult.message,
                            isFromUser = false,
                            languageCode = detected.code,
                            actionTag = "AI Error",
                            actionSucceeded = false
                        )
                    }
                }

                conversationRepo.addMessage(replyEntity)
                _latestReply.value = replyEntity
                refreshDeviceTelemetryOnly()

                if (s.autoSpeakReplies) {
                    speechManager.speak(
                        text = replyEntity.text,
                        language = detected,
                        selectedVoiceName = s.selectedVoiceName,
                        speechRate = s.speechRate,
                        speechPitch = s.speechPitch
                    )
                }
            } catch (e: Exception) {
                _statusBanner.value = "Action failed: ${e.localizedMessage ?: "unexpected error"}"
            } finally {
                _isThinking.value = false
            }
        }
    }

    fun confirmPendingAction() {
        val action = _pendingAction.value ?: return
        _pendingAction.value = null
        val result = when (action) {
            is PendingSensitiveAction.PhoneCall -> deviceControl.placePhoneCall(action.phoneNumber)
            is PendingSensitiveAction.SendSms -> deviceControl.sendSms(action.phoneNumber, action.message)
        }
        val tag = if (action is PendingSensitiveAction.PhoneCall) "Phone Call" else "SMS"
        viewModelScope.launch {
            val entity = ChatMessageEntity(
                text = result.second,
                isFromUser = false,
                languageCode = _activeDetectedLanguage.value.code,
                actionTag = tag,
                actionSucceeded = result.first
            )
            conversationRepo.addMessage(entity)
            _latestReply.value = entity
            _statusBanner.value = result.second
        }
    }

    fun dismissPendingAction() {
        _pendingAction.value = null
        _statusBanner.value = "Action cancelled."
    }

    fun toggleFlashlight(enabled: Boolean) {
        val (ok, msg) = deviceControl.setFlashlight(enabled)
        if (!ok) _statusBanner.value = msg
    }

    fun setMediaVolume(fraction: Float) {
        val (ok, msg) = deviceControl.setMediaVolumeFraction(fraction)
        _snapshot.value = _snapshot.value.copy(mediaVolume = deviceControl.getMediaVolumeFraction())
        if (!ok) _statusBanner.value = msg
    }

    fun setBrightness(fraction: Float) {
        val clamped = fraction.coerceIn(0.05f, 1f)
        _snapshot.value = _snapshot.value.copy(windowBrightness = clamped)
        val wroteSystem = deviceControl.setSystemBrightnessIfPermitted(clamped)
        _snapshot.value = _snapshot.value.copy(canWriteSystemSettings = deviceControl.canWriteSystemSettings())
        if (!wroteSystem) {
            // Window brightness updates immediately inside MainActivity via LaunchedEffect
        }
    }

    fun openWriteSettings() {
        val (ok, msg) = deviceControl.openWriteSettingsPermission()
        if (!ok) _statusBanner.value = msg
    }

    fun openSettingsScreen(type: String) {
        val (ok, msg) = deviceControl.openSettingsScreen(type)
        if (!ok) _statusBanner.value = msg
    }

    fun launchInstalledApp(packageName: String) {
        val (ok, msg) = deviceControl.openAppByNameOrPackage(packageName)
        if (!ok) _statusBanner.value = msg
    }

    fun refreshDeviceSnapshot() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { deviceControl.getInstalledApps() }
            val hasUsage = deviceControl.hasUsageStatsAccess()
            val usage = if (hasUsage) withContext(Dispatchers.IO) { deviceControl.getTodayAppUsage(6) } else emptyList()
            _snapshot.value = _snapshot.value.copy(
                batteryInfo = deviceControl.getBatteryInfo(),
                installedApps = apps,
                hasUsageAccess = hasUsage,
                appUsage = usage,
                mediaVolume = deviceControl.getMediaVolumeFraction(),
                canWriteSystemSettings = deviceControl.canWriteSystemSettings()
            )
        }
    }

    private fun refreshDeviceTelemetryOnly() {
        _snapshot.value = _snapshot.value.copy(
            batteryInfo = deviceControl.getBatteryInfo(),
            mediaVolume = deviceControl.getMediaVolumeFraction(),
            canWriteSystemSettings = deviceControl.canWriteSystemSettings()
        )
    }

    fun refreshWeather(city: String = settings.value.weatherCity) {
        viewModelScope.launch {
            _snapshot.value = _snapshot.value.copy(weatherLoading = true, weatherError = null)
            val result = weatherRepo.fetchWeatherByCity(city)
            result.fold(
                onSuccess = { w ->
                    _snapshot.value = _snapshot.value.copy(
                        latestWeather = w,
                        weatherLoading = false,
                        weatherError = null
                    )
                },
                onFailure = { e ->
                    _snapshot.value = _snapshot.value.copy(
                        weatherLoading = false,
                        weatherError = e.localizedMessage ?: "Couldn't load weather."
                    )
                }
            )
        }
    }

    @Suppress("MissingPermission")
    fun refreshWeatherByLocation() {
        if (!deviceControl.hasLocationPermission()) {
            _statusBanner.value = "Location permission is required for GPS weather."
            return
        }
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val loc = try {
            lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        } catch (_: SecurityException) {
            null
        }
        if (loc == null) {
            _statusBanner.value = "No recent GPS location available. Using ${settings.value.weatherCity}."
            refreshWeather(settings.value.weatherCity)
            return
        }
        viewModelScope.launch {
            _snapshot.value = _snapshot.value.copy(weatherLoading = true, weatherError = null)
            val res = weatherRepo.fetchWeatherByCoordinates(loc.latitude, loc.longitude)
            res.fold(
                onSuccess = { w ->
                    _snapshot.value = _snapshot.value.copy(latestWeather = w, weatherLoading = false)
                },
                onFailure = { e ->
                    _snapshot.value = _snapshot.value.copy(
                        weatherLoading = false,
                        weatherError = e.localizedMessage ?: "Weather lookup failed."
                    )
                }
            )
        }
    }

    suspend fun createReminder(title: String, triggerAtMillis: Long): Boolean {
        return try {
            val id = conversationRepo.addReminder(
                ReminderEntity(title = title.trim().ifBlank { "Reminder" }, triggerAtMillis = triggerAtMillis)
            )
            ReminderReceiver.schedule(context, id, title, triggerAtMillis)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun addReminderFromUi(title: String, delayMinutes: Int) {
        viewModelScope.launch {
            val ok = createReminder(title, System.currentTimeMillis() + delayMinutes * 60_000L)
            _statusBanner.value = if (ok) "Reminder set for $delayMinutes min from now." else "Couldn't set reminder."
        }
    }

    fun toggleReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            conversationRepo.setReminderCompleted(reminder.id, !reminder.isCompleted)
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            ReminderReceiver.cancel(context, reminder.id)
            conversationRepo.deleteReminder(reminder.id)
        }
    }

    fun deleteMessage(id: Long) {
        viewModelScope.launch { conversationRepo.deleteMessage(id) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            conversationRepo.clearMessages()
            _latestReply.value = null
            _statusBanner.value = "Chat history cleared."
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    fun setLanguage(language: AssistantLanguage) {
        viewModelScope.launch { settingsRepo.setLanguage(language) }
    }

    fun setVoiceName(name: String) {
        viewModelScope.launch { settingsRepo.setVoiceName(name) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { settingsRepo.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { settingsRepo.setSpeechPitch(pitch) }
    }

    fun setAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoSpeak(enabled) }
    }

    fun setWeatherCity(city: String) {
        viewModelScope.launch {
            settingsRepo.setWeatherCity(city)
            refreshWeather(city)
        }
    }

    fun setWallpaperFromUri(uri: Uri) {
        viewModelScope.launch {
            val saved = WallpaperStorage.saveFromUri(context, uri)
            saved.fold(
                onSuccess = { path ->
                    val bmp = WallpaperStorage.loadBitmap(path)
                    _wallpaperBitmap.value = bmp
                    settingsRepo.setWallpaperPath(path)
                    _statusBanner.value = "Liquid glass wallpaper updated."
                },
                onFailure = { e ->
                    _statusBanner.value = "Could not load wallpaper: ${e.localizedMessage ?: "unsupported image"}."
                }
            )
        }
    }

    fun clearWallpaper() {
        viewModelScope.launch {
            WallpaperStorage.clear(context)
            _wallpaperBitmap.value = null
            settingsRepo.setWallpaperPath("")
            _statusBanner.value = "Reset to default liquid aurora background."
        }
    }

    fun setWallpaperDim(dim: Float) {
        viewModelScope.launch { settingsRepo.setWallpaperDim(dim) }
    }

    fun setWallpaperBlurDp(blurDp: Float) {
        viewModelScope.launch { settingsRepo.setWallpaperBlurDp(blurDp) }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                if (!deviceControl.hasMicPermission()) {
                    _statusBanner.value = "Grant microphone permission first to enable Hey AIYARA."
                    return@launch
                }
                val started = WakeWordService.start(context)
                settingsRepo.setWakeWordEnabled(started)
                _statusBanner.value = if (started) {
                    "Wake word foreground service started. Notification stays visible for privacy."
                } else {
                    "Couldn't start wake word service on this device."
                }
            } else {
                WakeWordService.stop(context)
                settingsRepo.setWakeWordEnabled(false)
                _statusBanner.value = "Hey AIYARA wake word stopped."
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        speechManager.release()
        deviceControl.release()
    }
}
