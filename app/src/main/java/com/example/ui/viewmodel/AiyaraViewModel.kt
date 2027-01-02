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
import com.example.data.ai.FirebaseGeminiAiRepository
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
import com.example.data.model.CitationCodec
import com.example.data.model.InstalledAppInfo
import com.example.data.model.PendingSensitiveAction
import com.example.data.model.ReminderEntity
import com.example.data.model.VoiceOption
import com.example.data.model.WeatherInfo
import com.example.data.remote.FirestoreSyncRepository
import com.example.data.remote.WeatherRepository
import com.example.service.AiyaraAccessibilityService
import com.example.service.FloatingAssistantService
import com.example.service.ReminderReceiver
import com.example.service.WakeWordService
import com.example.ui.theme.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
    private val aiRepo: AiRepository = FirebaseGeminiAiRepository()
    private val cloudSync = FirestoreSyncRepository(context)
    val deviceControl = DeviceControlManager(context)
    private var cloudSyncJobs: List<Job> = emptyList()
    private val cloudDocIdByLocalKey = mutableMapOf<String, String>()
    private val _cloudSyncStatus = MutableStateFlow("Cloud Sync Ready")
    val cloudSyncStatus: StateFlow<String> = _cloudSyncStatus.asStateFlow()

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
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = conversationRepo.reminders
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val availableVoices: StateFlow<List<VoiceOption>> = speechManager.availableVoices
    val audioLevel: StateFlow<Float> = speechManager.audioLevel
    val partialText: StateFlow<String> = speechManager.partialText
    val isTorchOn: StateFlow<Boolean> = deviceControl.isTorchOn
    val isLiveAiConnected: Boolean = aiRepo.isLiveAiConnected

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _searchStatus = MutableStateFlow<String?>(null)
    val searchStatus: StateFlow<String?> = _searchStatus.asStateFlow()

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
        startCloudSyncIfAuthenticated()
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
                if (WakeWordService.isMuted.value != s.isMicMuted) {
                    WakeWordService.setMuted(context, s.isMicMuted)
                }
            }
        }
        viewModelScope.launch {
            WakeWordService.isMuted.collect { serviceMuted ->
                if (settings.value.isMicMuted != serviceMuted) {
                    settingsRepo.setMicMuted(serviceMuted)
                    if (serviceMuted) {
                        speechManager.stopListening()
                    }
                }
            }
        }
    }

    private fun startCloudSyncIfAuthenticated() {
        val user = Firebase.auth.currentUser
        val uid = user?.uid
        if (uid.isNullOrBlank()) {
            _cloudSyncStatus.value = "Sign in required for cloud sync"
            return
        }
        stopCloudSyncBeforeSignOut()
        _cloudSyncStatus.value = "Syncing with Cloud Firestore..."

        val profileBootstrapJob = viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            cloudSync.upsertUserProfile(
                displayName = user.displayName.orEmpty(),
                languageCode = s.selectedLanguage.code,
                weatherCity = s.weatherCity
            ).onFailure { e ->
                _cloudSyncStatus.value = "Sync warning: ${e.localizedMessage ?: "profile unavailable"}"
            }
        }

        val profileJob = viewModelScope.launch {
            cloudSync.observeProfile()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    _cloudSyncStatus.value = "Profile sync error: ${(fsError ?: error).message ?: "unavailable"}"
                }
                .collect { profile ->
                    if (profile != null) {
                        val cloudLang = AssistantLanguage.fromCode(profile.languageCode)
                        val current = settings.value
                        if (profile.weatherCity.isNotBlank() && profile.weatherCity != current.weatherCity) {
                            settingsRepo.setWeatherCity(profile.weatherCity)
                        }
                        if (cloudLang != current.selectedLanguage) {
                            settingsRepo.setLanguage(cloudLang)
                        }
                        _cloudSyncStatus.value = "Synced to Cloud Firestore"
                    }
                }
        }

        val messagesJob = viewModelScope.launch {
            cloudSync.observeMessages()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    _cloudSyncStatus.value = "Message sync error: ${(fsError ?: error).message ?: "unavailable"}"
                }
                .collect { remoteMessages ->
                    val existing = conversationRepo.messages.first()
                    val existingKeys = existing.map { "${it.timestamp}|${it.isFromUser}|${it.text}" }.toMutableSet()
                    remoteMessages.forEach { remote ->
                        val key = "${remote.timestampMillis}|${remote.fromUser}|${remote.text}"
                        if (remote.id.isNotBlank()) {
                            cloudDocIdByLocalKey[key] = remote.id
                        }
                        if (key !in existingKeys) {
                            existingKeys.add(key)
                            conversationRepo.addMessage(
                                ChatMessageEntity(
                                    text = remote.text,
                                    isFromUser = remote.fromUser,
                                    languageCode = remote.languageCode,
                                    actionTag = remote.actionTag,
                                    actionSucceeded = remote.actionSucceeded,
                                    isAiPlaceholder = remote.aiPlaceholder,
                                    timestamp = remote.timestampMillis
                                )
                            )
                        }
                    }
                    _cloudSyncStatus.value = "Synced to Cloud Firestore"
                }
        }

        val remindersJob = viewModelScope.launch {
            cloudSync.observeReminders()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    _cloudSyncStatus.value = "Reminder sync error: ${(fsError ?: error).message ?: "unavailable"}"
                }
                .collect { remoteReminders ->
                    val existingKeys = conversationRepo.reminders.first()
                        .map { "${it.title}|${it.triggerAtMillis}" }
                        .toMutableSet()
                    remoteReminders.forEach { remote ->
                        val key = "${remote.title}|${remote.triggerAtMillis}"
                        if (key !in existingKeys) {
                            existingKeys.add(key)
                            conversationRepo.addReminder(
                                ReminderEntity(
                                    title = remote.title,
                                    triggerAtMillis = remote.triggerAtMillis,
                                    isCompleted = remote.completed
                                )
                            )
                        }
                    }
                }
        }

        cloudSyncJobs = listOf(profileBootstrapJob, profileJob, messagesJob, remindersJob)
    }

    fun stopCloudSyncBeforeSignOut() {
        cloudSyncJobs.forEach { it.cancel() }
        cloudSyncJobs = emptyList()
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
                if (settings.value.isMicMuted) {
                    _statusBanner.value = "Microphone is muted for privacy. Tap Unmute to speak."
                    return
                }
                _statusBanner.value = null
                speechManager.startListening(settings.value.selectedLanguage)
            }
        }
    }

    fun startListeningFromWakeWord() {
        if (settings.value.isMicMuted) {
            _statusBanner.value = "Microphone is muted for privacy. Unmute to talk with AIYARA."
            return
        }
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
            val userMsg = ChatMessageEntity(
                text = text,
                isFromUser = true,
                languageCode = detected.code
            )
            val userLocalId = conversationRepo.addMessage(userMsg)
            cloudDocIdByLocalKey["${userMsg.timestamp}|${userMsg.isFromUser}|${userMsg.text}"] = "msg_${userMsg.timestamp}_${userLocalId}"
            viewModelScope.launch {
                cloudSync.saveMessage(userLocalId, userMsg).onFailure {
                    _cloudSyncStatus.value = "Sync pending (will retry online)"
                }
            }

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
                    var streamedFirstChunk = false
                    if (s.memoryEnabled) {
                        aiRepo.seedHistory(messages.value)
                    }
                    when (
                        val aiResult = aiRepo.ask(
                            prompt = text,
                            detectedLanguage = detected,
                            useMemory = s.memoryEnabled,
                            onStatus = { stage ->
                                _searchStatus.value = stage.ifBlank { null }
                            },
                            onPartial = { partial ->
                                if (!streamedFirstChunk) {
                                    streamedFirstChunk = true
                                    _isThinking.value = false
                                }
                                _latestReply.value = ChatMessageEntity(
                                    text = partial,
                                    isFromUser = false,
                                    languageCode = detected.code,
                                    actionTag = if (_searchStatus.value?.contains("internet", ignoreCase = true) == true ||
                                        _searchStatus.value?.contains("Analyzing", ignoreCase = true) == true
                                    ) "Live Search" else "Gemini AI",
                                    actionSucceeded = true,
                                    isAiPlaceholder = false
                                )
                            }
                        )
                    ) {
                        is AiResult.LiveReply -> ChatMessageEntity(
                            text = aiResult.text,
                            isFromUser = false,
                            languageCode = aiResult.language.code,
                            actionTag = if (aiResult.usedWebSearch) "Live Search" else "Gemini AI",
                            actionSucceeded = true,
                            isAiPlaceholder = false,
                            citationsJson = CitationCodec.encode(aiResult.citations),
                            searchQueries = CitationCodec.encodeQueries(aiResult.searchQueries),
                            usedWebSearch = aiResult.usedWebSearch,
                            searchEntryPointHtml = aiResult.searchEntryPointHtml,
                            supportedClaimsCount = aiResult.supportedClaimsCount
                        )
                        is AiResult.Error -> {
                            _statusBanner.value = aiResult.message
                            ChatMessageEntity(
                                text = aiResult.message,
                                isFromUser = false,
                                languageCode = detected.code,
                                actionTag = "AI Error",
                                actionSucceeded = false,
                                isAiPlaceholder = false
                            )
                        }
                    }
                }

                val replyLocalId = conversationRepo.addMessage(replyEntity)
                cloudDocIdByLocalKey["${replyEntity.timestamp}|${replyEntity.isFromUser}|${replyEntity.text}"] = "msg_${replyEntity.timestamp}_${replyLocalId}"
                viewModelScope.launch {
                    cloudSync.saveMessage(replyLocalId, replyEntity).onFailure {
                        _cloudSyncStatus.value = "Sync pending (will retry online)"
                    }
                }
                _latestReply.value = replyEntity
                refreshDeviceTelemetryOnly()

                if (s.autoSpeakReplies && replyEntity.actionSucceeded != false) {
                    speechManager.speak(
                        text = replyEntity.text,
                        language = detected,
                        selectedVoiceName = s.selectedVoiceName,
                        speechRate = s.speechRate,
                        speechPitch = s.speechPitch
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = "Action failed: ${e.localizedMessage ?: "unexpected error"}"
            } finally {
                _isThinking.value = false
                _searchStatus.value = null
            }
        }
    }

    fun confirmPendingAction() {
        val action = _pendingAction.value ?: return
        _pendingAction.value = null
        val result = when (action) {
            is PendingSensitiveAction.PhoneCall -> deviceControl.placePhoneCall(action.phoneNumber)
            is PendingSensitiveAction.SendSms -> deviceControl.sendSms(action.phoneNumber, action.message)
            is PendingSensitiveAction.WhatsAppMessage -> deviceControl.openWhatsAppChat(action.phoneNumber, action.message)
            is PendingSensitiveAction.AccessibilitySend -> {
                val acc = AiyaraAccessibilityService.instance
                if (acc == null) {
                    false to "Accessibility Automation is disabled. Enable it in Controls or Settings."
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
            val entity = ReminderEntity(title = title.trim().ifBlank { "Reminder" }, triggerAtMillis = triggerAtMillis)
            val id = conversationRepo.addReminder(entity)
            ReminderReceiver.schedule(context, id, title, triggerAtMillis)
            viewModelScope.launch {
                cloudSync.saveReminder(id, entity)
            }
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
            val next = !reminder.isCompleted
            conversationRepo.setReminderCompleted(reminder.id, next)
            cloudSync.updateReminderCompleted(reminder.id, next)
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            ReminderReceiver.cancel(context, reminder.id)
            conversationRepo.deleteReminder(reminder.id)
            cloudSync.deleteReminder(reminder.id)
        }
    }

    fun deleteMessage(id: Long) {
        viewModelScope.launch {
            val target = messages.value.firstOrNull { it.id == id }
            conversationRepo.deleteMessage(id)
            if (target != null) {
                val key = "${target.timestamp}|${target.isFromUser}|${target.text}"
                val docId = cloudDocIdByLocalKey[key] ?: "msg_${target.timestamp}_$id"
                cloudSync.deleteMessageByDocId(docId)
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            aiRepo.clearHistory()
            conversationRepo.clearMessages()
            cloudDocIdByLocalKey.clear()
            cloudSync.clearAllMessages()
            _latestReply.value = null
            _statusBanner.value = "Chat history cleared."
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    fun setLanguage(language: AssistantLanguage) {
        viewModelScope.launch {
            settingsRepo.setLanguage(language)
            val user = Firebase.auth.currentUser
            if (user != null) {
                cloudSync.upsertUserProfile(
                    displayName = user.displayName.orEmpty(),
                    languageCode = language.code,
                    weatherCity = settings.value.weatherCity
                )
            }
        }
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

    fun setContinuousConversation(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setContinuousConversation(enabled) }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setMemoryEnabled(enabled)
            if (!enabled) {
                aiRepo.clearHistory()
                _statusBanner.value = "Conversation memory paused. Follow-up context cleared."
            } else {
                aiRepo.seedHistory(messages.value)
                _statusBanner.value = "Conversation memory enabled for follow-up questions."
            }
        }
    }

    fun setWeatherCity(city: String) {
        viewModelScope.launch {
            settingsRepo.setWeatherCity(city)
            refreshWeather(city)
            val user = Firebase.auth.currentUser
            if (user != null) {
                cloudSync.upsertUserProfile(
                    displayName = user.displayName.orEmpty(),
                    languageCode = settings.value.selectedLanguage.code,
                    weatherCity = city
                )
            }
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
                    settingsRepo.setWallpaperDim(0f)
                    settingsRepo.setWallpaperBlurDp(0f)
                    _statusBanner.value = "Gallery wallpaper set behind liquid glass!"
                },
                onFailure = { e ->
                    _statusBanner.value = "Could not load wallpaper: ${e.localizedMessage ?: "unsupported image"}."
                }
            )
        }
    }

    fun applyWallpaperToDevice() {
        val bmp = _wallpaperBitmap.value
        if (bmp == null) {
            _statusBanner.value = "Choose a gallery photo first."
            return
        }
        viewModelScope.launch {
            val res = WallpaperStorage.applyToDeviceWallpaper(context, bmp)
            res.fold(
                onSuccess = {
                    _statusBanner.value = "Set as your Android phone wallpaper!"
                },
                onFailure = { e ->
                    _statusBanner.value = "Couldn't set phone wallpaper: ${e.localizedMessage ?: "system restriction"}."
                }
            )
        }
    }

    fun setWallpaperFromPreset(preset: com.example.core.WallpaperPreset) {
        viewModelScope.launch {
            val saved = WallpaperStorage.saveFromPreset(context, preset)
            saved.fold(
                onSuccess = { path ->
                    val bmp = WallpaperStorage.loadBitmap(path)
                    _wallpaperBitmap.value = bmp
                    settingsRepo.setWallpaperPath(path)
                    settingsRepo.setWallpaperDim(0f)
                    settingsRepo.setWallpaperBlurDp(0f)
                    settingsRepo.setWallpaperFitCrop(true)
                    _statusBanner.value = "Applied ${preset.label} wallpaper behind liquid glass."
                },
                onFailure = { e ->
                    _statusBanner.value = "Could not apply preset: ${e.localizedMessage ?: "error"}."
                }
            )
        }
    }

    fun setWallpaperFitCrop(fitCrop: Boolean) {
        viewModelScope.launch { settingsRepo.setWallpaperFitCrop(fitCrop) }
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

    fun toggleFloatingBubble(enabled: Boolean) {
        if (enabled) {
            if (!deviceControl.canDrawOverlays()) {
                _statusBanner.value = "Allow \"Display over other apps\" to show the floating AIYARA bubble."
                deviceControl.openSettingsScreen("overlay")
                return
            }
            val started = FloatingAssistantService.start(context)
            _statusBanner.value = if (started) {
                "Floating AIYARA bubble is now active over other apps."
            } else {
                "Could not start floating bubble on this device."
            }
        } else {
            FloatingAssistantService.stop(context)
            _statusBanner.value = "Floating AIYARA bubble turned off."
        }
    }

    fun performQuickAccessibilityAction(action: String) {
        if (action == "end_call") {
            val (_, msg) = deviceControl.endCurrentCall()
            _statusBanner.value = msg
            return
        }
        val acc = AiyaraAccessibilityService.instance
        if (acc == null) {
            _statusBanner.value = "Enable AIYARA Accessibility Automation in Android Settings first."
            deviceControl.openSettingsScreen("accessibility")
            return
        }
        val msg = when (action) {
            "scroll_down" -> if (acc.performScroll(true)) "Scrolled down." else "Nothing scrollable on screen."
            "scroll_up" -> if (acc.performScroll(false)) "Scrolled up." else "Nothing scrollable on screen."
            "back" -> if (acc.performBack()) "Went back." else "Back action failed."
            "home" -> if (acc.performHome()) "Returned to Home screen." else "Home action failed."
            "recents" -> if (acc.performRecents()) "Opened Recents." else "Recents action failed."
            "lock" -> acc.performLockScreen().second
            else -> "Unknown accessibility action."
        }
        _statusBanner.value = msg
    }

    fun setMicMuted(muted: Boolean) {
        viewModelScope.launch {
            settingsRepo.setMicMuted(muted)
            WakeWordService.setMuted(context, muted)
            if (muted) {
                speechManager.stopListening()
                _statusBanner.value = "Microphone muted. Wake word & voice listening paused."
            } else {
                _statusBanner.value = "Microphone unmuted. AIYARA is ready to listen."
            }
        }
    }

    fun openDefaultAssistantSettings() {
        val (ok, msg) = deviceControl.openSettingsScreen("assistant")
        if (!ok) _statusBanner.value = msg
    }

    fun summonSiriOverlay() {
        if (!deviceControl.canDrawOverlays()) {
            _statusBanner.value = "Allow \"Display over other apps\" to preview the Siri-style edge-glow overlay over any app."
            deviceControl.openSettingsScreen("overlay")
            return
        }
        val started = FloatingAssistantService.wakeAndListen(context)
        if (!started) {
            _statusBanner.value = "Couldn't open Siri-style overlay on this device."
        }
    }

    fun requestAddQuickSettingsTile() {
        com.example.core.SiriActivationHelper.requestAddQuickSettingsTile(context) { message ->
            _statusBanner.value = message
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                if (!deviceControl.hasMicPermission()) {
                    _statusBanner.value = "Grant microphone permission first to enable Hey AIYARA."
                    return@launch
                }
                if (settings.value.isMicMuted) {
                    settingsRepo.setMicMuted(false)
                    WakeWordService.setMuted(context, false)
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
        stopCloudSyncBeforeSignOut()
        super.onCleared()
        speechManager.release()
        deviceControl.release()
    }
}
