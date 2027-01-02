package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.example.core.SiriActivationHelper
import com.example.core.WallpaperStorage
import com.example.data.model.PendingSensitiveAction
import com.example.service.AiyaraAccessibilityService
import com.example.service.AiyaraNotificationListenerService
import com.example.service.FloatingAssistantService
import com.example.ui.components.AmbientAiyaraBackground
import com.example.ui.components.SensitiveActionConfirmDialog
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.ControlsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PermissionStatusSummary
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AiyaraTheme
import com.example.ui.viewmodel.AiyaraViewModel

enum class AiyaraTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    ASSISTANT("AIYARA", Icons.Rounded.Mic, Icons.Outlined.Mic),
    CONTROLS("Controls", Icons.Rounded.Tune, Icons.Outlined.Tune),
    HISTORY("History", Icons.Rounded.History, Icons.Outlined.History),
    SETTINGS("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun AiyaraApp(
    viewModel: AiyaraViewModel,
    userDisplayName: String = "",
    userEmail: String = "",
    onSignOut: () -> Unit = {}
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val orbState by viewModel.orbState.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val partialText by viewModel.partialText.collectAsStateWithLifecycle()
    val detectedLang by viewModel.activeDetectedLanguage.collectAsStateWithLifecycle()
    val latestReply by viewModel.latestReply.collectAsStateWithLifecycle()
    val searchStatus by viewModel.searchStatus.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val isTorchOn by viewModel.isTorchOn.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val pendingAction by viewModel.pendingAction.collectAsStateWithLifecycle()
    val wallpaperBitmap by viewModel.wallpaperBitmap.collectAsStateWithLifecycle()
    val cloudSyncStatus by viewModel.cloudSyncStatus.collectAsStateWithLifecycle()
    val isAccessibilityConnected by AiyaraAccessibilityService.isConnected.collectAsStateWithLifecycle()
    val isNotificationReaderConnected by AiyaraNotificationListenerService.isConnected.collectAsStateWithLifecycle()
    val isFloatingBubbleRunning by FloatingAssistantService.isRunning.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(AiyaraTab.ASSISTANT) }
    var pendingMicAction by rememberSaveable { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (currentTab != AiyaraTab.ASSISTANT) {
        BackHandler { currentTab = AiyaraTab.ASSISTANT }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingMicAction) {
                pendingMicAction = false
                viewModel.onMicClicked()
            }
        } else {
            pendingMicAction = false
            viewModel.reportStatus("Microphone permission denied. You can still type commands or allow Mic access in Settings.")
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.refreshWeatherByLocation()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.setWakeWordEnabled(true)
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        resumeTick++
        viewModel.reportStatus(
            if (granted) "Contacts access granted for calling by name."
            else "Contacts access denied. You can still call by phone number."
        )
    }

    val answerCallsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        resumeTick++
        viewModel.reportStatus(
            if (granted) "Call control permission granted. You can end calls by voice."
            else "Permission denied. Voice call ending requires Answer Phone Calls."
        )
    }

    val appContext = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.setWallpaperFromUri(it) }
    }

    val wallpaperGetContentFallback = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { viewModel.setWallpaperFromUri(it) }
    }

    val wallpaperCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { captured ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (captured && uri != null) {
            viewModel.setWallpaperFromUri(uri)
        }
    }

    val openWallpaperPicker: () -> Unit = {
        try {
            wallpaperPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: Exception) {
            try {
                wallpaperGetContentFallback.launch("image/*")
            } catch (_: Exception) {
                viewModel.reportStatus("No gallery or photo picker app found on this device.")
            }
        }
    }

    val openWallpaperCamera: () -> Unit = {
        try {
            val file = WallpaperStorage.createCameraCaptureFile(appContext)
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            pendingCameraUri = uri
            wallpaperCameraLauncher.launch(uri)
        } catch (_: Exception) {
            pendingCameraUri = null
            viewModel.reportStatus("Couldn't open camera on this device.")
        }
    }

    val handleMicClick: () -> Unit = {
        if (viewModel.deviceControl.hasMicPermission()) {
            viewModel.onMicClicked()
        } else {
            pendingMicAction = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val handleWakeWordToggle: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.setWakeWordEnabled(false)
        } else if (!viewModel.deviceControl.hasMicPermission()) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !viewModel.deviceControl.hasNotificationPermission()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setWakeWordEnabled(true)
        }
    }

    val sttAvailable by viewModel.speechManager.sttAvailable.collectAsStateWithLifecycle()
    val ttsAvailable by viewModel.speechManager.ttsAvailable.collectAsStateWithLifecycle()
    val permissionsSummary = remember(resumeTick, isAccessibilityConnected, isNotificationReaderConnected, sttAvailable, ttsAvailable) {
        PermissionStatusSummary(
            micGranted = viewModel.deviceControl.hasMicPermission(),
            notificationsGranted = viewModel.deviceControl.hasNotificationPermission(),
            callGranted = viewModel.deviceControl.hasCallPermission(),
            smsGranted = viewModel.deviceControl.hasSmsPermission(),
            locationGranted = viewModel.deviceControl.hasLocationPermission(),
            usageAccessGranted = viewModel.deviceControl.hasUsageStatsAccess(),
            contactsGranted = viewModel.deviceControl.hasContactsPermission(),
            answerCallsGranted = viewModel.deviceControl.hasAnswerCallsPermission(),
            overlayGranted = viewModel.deviceControl.canDrawOverlays(),
            accessibilityEnabled = isAccessibilityConnected,
            notificationReaderEnabled = isNotificationReaderConnected,
            batteryUnrestricted = viewModel.deviceControl.isIgnoringBatteryOptimizations(),
            speechRecognitionAvailable = sttAvailable,
            ttsAvailable = ttsAvailable,
            flashlightAvailable = viewModel.deviceControl.isFlashlightAvailable(),
            defaultAssistantActive = SiriActivationHelper.isDefaultDigitalAssistant(appContext)
        )
    }

    AmbientAiyaraBackground(
        wallpaperBitmap = wallpaperBitmap,
        wallpaperDim = settings.wallpaperDim,
        wallpaperBlurDp = settings.wallpaperBlurDp,
        wallpaperFitCrop = settings.wallpaperFitCrop
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            val contentSlot: @Composable (Modifier) -> Unit = { contentModifier ->
                Box(modifier = contentModifier) {
                    when (currentTab) {
                        AiyaraTab.ASSISTANT -> AssistantScreen(
                            orbState = orbState,
                            audioLevel = audioLevel,
                            partialText = partialText,
                            detectedLanguage = detectedLang,
                            selectedLanguage = settings.selectedLanguage,
                            latestReply = latestReply,
                            searchStatus = searchStatus,
                            statusBanner = statusBanner,
                            isLiveAiConnected = viewModel.isLiveAiConnected,
                            isMicMuted = settings.isMicMuted,
                            onMicClick = handleMicClick,
                            onToggleMicMute = { viewModel.setMicMuted(!settings.isMicMuted) },
                            onPickWallpaper = openWallpaperPicker,
                            onSubmitText = viewModel::submitUserInput,
                            onSpeakReply = { viewModel.speakMessage(it.text, it.languageCode) },
                            onStopSpeaking = viewModel::stopSpeaking,
                            onDismissBanner = viewModel::clearStatusBanner
                        )
                        AiyaraTab.CONTROLS -> ControlsScreen(
                            snapshot = snapshot,
                            isTorchOn = isTorchOn,
                            isFloatingBubbleRunning = isFloatingBubbleRunning,
                            overlayGranted = permissionsSummary.overlayGranted,
                            isAccessibilityConnected = isAccessibilityConnected,
                            reminders = reminders,
                            weatherCity = settings.weatherCity,
                            onToggleFlashlight = viewModel::toggleFlashlight,
                            onToggleFloatingBubble = viewModel::toggleFloatingBubble,
                            onSummonSiriOverlay = viewModel::summonSiriOverlay,
                            onOpenAccessibilitySettings = { viewModel.openSettingsScreen("accessibility") },
                            onPerformAccessibilityAction = viewModel::performQuickAccessibilityAction,
                            onSetVolume = viewModel::setMediaVolume,
                            onSetBrightness = viewModel::setBrightness,
                            onOpenWriteSettings = viewModel::openWriteSettings,
                            onOpenSettingsScreen = viewModel::openSettingsScreen,
                            onLaunchApp = viewModel::launchInstalledApp,
                            onRefreshWeather = { viewModel.refreshWeather() },
                            onRequestGpsWeather = {
                                if (viewModel.deviceControl.hasLocationPermission()) {
                                    viewModel.refreshWeatherByLocation()
                                } else {
                                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                }
                            },
                            onRefreshTelemetry = viewModel::refreshDeviceSnapshot,
                            onAddReminder = viewModel::addReminderFromUi,
                            onToggleReminder = viewModel::toggleReminder,
                            onDeleteReminder = viewModel::deleteReminder
                        )
                        AiyaraTab.HISTORY -> HistoryScreen(
                            messages = messages,
                            onSpeakMessage = { viewModel.speakMessage(it.text, it.languageCode) },
                            onDeleteMessage = viewModel::deleteMessage,
                            onClearAll = viewModel::clearHistory
                        )
                        AiyaraTab.SETTINGS -> SettingsScreen(
                            settings = settings,
                            wallpaperBitmap = wallpaperBitmap,
                            statusBanner = statusBanner,
                            onDismissStatus = viewModel::clearStatusBanner,
                            availableVoices = availableVoices,
                            permissions = permissionsSummary,
                            isLiveAiConnected = viewModel.isLiveAiConnected,
                            userDisplayName = userDisplayName,
                            userEmail = userEmail,
                            cloudSyncStatus = cloudSyncStatus,
                            onSignOut = onSignOut,
                            onSelectTheme = viewModel::setThemeMode,
                            onPickWallpaper = openWallpaperPicker,
                            onTakeWallpaperPhoto = openWallpaperCamera,
                            onSelectWallpaperPreset = viewModel::setWallpaperFromPreset,
                            onSetWallpaperFitCrop = viewModel::setWallpaperFitCrop,
                            onApplyAsPhoneWallpaper = viewModel::applyWallpaperToDevice,
                            onResetWallpaper = viewModel::clearWallpaper,
                            onSetWallpaperDim = viewModel::setWallpaperDim,
                            onSetWallpaperBlur = viewModel::setWallpaperBlurDp,
                            onSelectLanguage = viewModel::setLanguage,
                            onSelectVoice = viewModel::setVoiceName,
                            onPreviewVoice = viewModel::previewVoice,
                            onSetSpeechRate = viewModel::setSpeechRate,
                            onSetSpeechPitch = viewModel::setSpeechPitch,
                            onSetAutoSpeak = viewModel::setAutoSpeak,
                            onToggleWakeWord = handleWakeWordToggle,
                            onToggleContinuousConversation = viewModel::setContinuousConversation,
                            onToggleMemory = viewModel::setMemoryEnabled,
                            onToggleMicMute = viewModel::setMicMuted,
                            onOpenDefaultAssistantSettings = viewModel::openDefaultAssistantSettings,
                            onRequestAddQuickTile = viewModel::requestAddQuickSettingsTile,
                            onSummonSiriOverlay = viewModel::summonSiriOverlay,
                            onSaveWeatherCity = viewModel::setWeatherCity,
                            onRequestMicPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onRequestContactsPermission = {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            onRequestAnswerCallsPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    answerCallsPermissionLauncher.launch(Manifest.permission.ANSWER_PHONE_CALLS)
                                }
                            },
                            onOpenOverlaySettings = { viewModel.openSettingsScreen("overlay") },
                            onOpenAccessibilitySettings = { viewModel.openSettingsScreen("accessibility") },
                            onOpenNotificationReader = { viewModel.openSettingsScreen("notification_listener") },
                            onOpenBatteryOptimization = { viewModel.openSettingsScreen("battery_optimization") },
                            onOpenUsageAccess = { viewModel.openSettingsScreen("usage") }
                        )
                    }
                }
            }

            if (useRail) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                ) {
                    LiquidNavigationRail(
                        currentTab = currentTab,
                        onSelectTab = { currentTab = it }
                    )
                    contentSlot(Modifier.weight(1f))
                }
            } else {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        LiquidBottomNavBar(
                            currentTab = currentTab,
                            onSelectTab = { currentTab = it }
                        )
                    }
                ) { innerPadding ->
                    contentSlot(
                        Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }
    }

    pendingAction?.let { action ->
        val hasPerm = when (action) {
            is PendingSensitiveAction.PhoneCall -> viewModel.deviceControl.hasCallPermission()
            is PendingSensitiveAction.SendSms -> viewModel.deviceControl.hasSmsPermission()
            is PendingSensitiveAction.WhatsAppMessage -> true
            is PendingSensitiveAction.AccessibilitySend -> isAccessibilityConnected
        }
        SensitiveActionConfirmDialog(
            action = action,
            hasPermission = hasPerm,
            onConfirm = viewModel::confirmPendingAction,
            onDismiss = viewModel::dismissPendingAction
        )
    }
}

@Composable
private fun LiquidBottomNavBar(
    currentTab: AiyaraTab,
    onSelectTab: (AiyaraTab) -> Unit
) {
    val ext = AiyaraTheme.extended
    val pillShape = RoundedCornerShape(34.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .then(
                    if (ext.isCustomWallpaper) {
                        Modifier
                    } else {
                        Modifier.shadow(
                            elevation = 18.dp,
                            shape = pillShape,
                            ambientColor = ext.orbCyan.copy(alpha = 0.25f),
                            spotColor = ext.orbViolet.copy(alpha = 0.28f)
                        )
                    }
                )
                .clip(pillShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            if (ext.isCustomWallpaper) {
                                ext.glassSurfaceHighlight
                            } else {
                                ext.glassSurfaceHighlight.copy(alpha = if (ext.isDark) 0.55f else 0.92f)
                            },
                            ext.glassNavFill
                        )
                    )
                )
                .border(
                    width = 1.2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(ext.glassRimTop, ext.glassBorder, ext.glassRimBottom)
                    ),
                    shape = pillShape
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AiyaraTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val bgColor by animateColorAsState(
                    targetValue = if (selected) ext.glassActivePill else Color.Transparent,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
                    label = "liquid_nav_bg"
                )
                val tintColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 360f),
                    label = "liquid_nav_tint"
                )
                val itemShape = RoundedCornerShape(26.dp)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(itemShape)
                        .background(bgColor)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = 0.8.dp,
                                    color = ext.glassRimTop.copy(alpha = 0.6f),
                                    shape = itemShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .testTag("nav_tab_${tab.name.lowercase()}")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        )
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = tintColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = tintColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun LiquidNavigationRail(
    currentTab: AiyaraTab,
    onSelectTab: (AiyaraTab) -> Unit
) {
    val ext = AiyaraTheme.extended
    val railShape = RoundedCornerShape(30.dp)
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(84.dp)
            .then(
                if (ext.isCustomWallpaper) {
                    Modifier
                } else {
                    Modifier.shadow(16.dp, railShape, ambientColor = ext.orbCyan.copy(alpha = 0.22f))
                }
            )
            .clip(railShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(ext.glassSurfaceHighlight, ext.glassNavFill)
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(ext.glassRimTop, ext.glassBorder, ext.glassRimBottom)
                ),
                shape = railShape
            )
            .padding(vertical = 18.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        AiyaraTab.entries.forEach { tab ->
            val selected = currentTab == tab
            val itemShape = RoundedCornerShape(22.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(itemShape)
                    .background(if (selected) ext.glassActivePill else Color.Transparent)
                    .then(
                        if (selected) {
                            Modifier.border(0.8.dp, ext.glassRimTop.copy(alpha = 0.6f), itemShape)
                        } else {
                            Modifier
                        }
                    )
                    .testTag("nav_tab_${tab.name.lowercase()}")
                    .clickable { onSelectTab(tab) }
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
