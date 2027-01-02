package com.example.ui.screens

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Assistant
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.WallpaperPreset
import com.example.data.model.AppSettings
import com.example.data.model.AssistantLanguage
import com.example.data.model.VoiceOption
import com.example.ui.components.AiPlaceholderNoticeBanner
import com.example.ui.components.GlassCard
import com.example.ui.components.liquidGlassSurface
import com.example.ui.theme.AiyaraTheme
import com.example.ui.theme.ThemeMode

data class PermissionStatusSummary(
    val micGranted: Boolean,
    val notificationsGranted: Boolean,
    val callGranted: Boolean,
    val smsGranted: Boolean,
    val locationGranted: Boolean,
    val usageAccessGranted: Boolean,
    val contactsGranted: Boolean = false,
    val answerCallsGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationReaderEnabled: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val speechRecognitionAvailable: Boolean = true,
    val ttsAvailable: Boolean = true,
    val flashlightAvailable: Boolean = true,
    val defaultAssistantActive: Boolean = false
)

@Composable
fun SettingsScreen(
    settings: AppSettings,
    wallpaperBitmap: Bitmap?,
    statusBanner: String? = null,
    onDismissStatus: () -> Unit = {},
    availableVoices: List<VoiceOption>,
    permissions: PermissionStatusSummary,
    isLiveAiConnected: Boolean,
    userDisplayName: String,
    userEmail: String,
    cloudSyncStatus: String,
    onSignOut: () -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onPickWallpaper: () -> Unit,
    onTakeWallpaperPhoto: () -> Unit,
    onSelectWallpaperPreset: (WallpaperPreset) -> Unit,
    onSetWallpaperFitCrop: (Boolean) -> Unit,
    onApplyAsPhoneWallpaper: () -> Unit,
    onResetWallpaper: () -> Unit,
    onSetWallpaperDim: (Float) -> Unit,
    onSetWallpaperBlur: (Float) -> Unit,
    onSelectLanguage: (AssistantLanguage) -> Unit,
    onSelectVoice: (String) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onSetSpeechRate: (Float) -> Unit,
    onSetSpeechPitch: (Float) -> Unit,
    onSetAutoSpeak: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleContinuousConversation: (Boolean) -> Unit,
    onToggleMemory: (Boolean) -> Unit,
    onToggleMicMute: (Boolean) -> Unit,
    onOpenDefaultAssistantSettings: () -> Unit,
    onRequestAddQuickTile: () -> Unit,
    onSummonSiriOverlay: () -> Unit,
    onSaveWeatherCity: (String) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRequestAnswerCallsPermission: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationReader: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = AiyaraTheme.extended
    var cityInput by rememberSaveable(settings.weatherCity) { mutableStateOf(settings.weatherCity) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Voice, languages, theme & privacy",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!statusBanner.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .clickable { onDismissStatus() }
                        .testTag("settings_status_banner")
                ) {
                    Text(
                        text = statusBanner,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Account & Cloud Sync
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = "Google Account",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName.ifBlank { "Google Account" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (userEmail.isNotBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Logout,
                            contentDescription = "Sign out",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Sign out")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = ext.success,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = cloudSyncStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.success
                    )
                }
            }
        }

        // Theme Mode Selection
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = settings.themeMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .liquidGlassSurface(cornerRadius = 18.dp, isHighlighted = selected)
                                .testTag("theme_option_${mode.name.lowercase()}")
                                .clickable { onSelectTheme(mode) }
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Liquid Glass Wallpaper
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Wallpaper, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Liquid Glass Wallpaper", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Pick from Gallery, snap a fresh photo with Camera, or choose a built-in liquid theme behind the glass.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                // Live miniature preview showing a glass chip sitting directly over the selected wallpaper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val previewShape = RoundedCornerShape(18.dp)
                    Box(
                        modifier = Modifier
                            .size(width = 86.dp, height = 114.dp)
                            .clip(previewShape)
                            .then(
                                if (wallpaperBitmap != null) {
                                    Modifier.background(
                                        if (ext.isDark) androidx.compose.ui.graphics.Color.Black
                                        else androidx.compose.ui.graphics.Color.White
                                    )
                                } else {
                                    Modifier.background(
                                        Brush.linearGradient(
                                            colors = listOf(ext.orbCyan, ext.orbBlue, ext.orbViolet)
                                        )
                                    )
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (wallpaperBitmap != null) {
                            val previewBmp = remember(wallpaperBitmap) { wallpaperBitmap.asImageBitmap() }
                            Image(
                                bitmap = previewBmp,
                                contentDescription = "Selected wallpaper preview",
                                contentScale = if (settings.wallpaperFitCrop) ContentScale.Crop else ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        // Simulated liquid glass pill on top of the preview
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .fillMaxWidth()
                                .liquidGlassSurface(cornerRadius = 10.dp, isHighlighted = false)
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (wallpaperBitmap == null) "Aurora" else "Glass",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPickWallpaper,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("choose_wallpaper_button")
                        ) {
                            Icon(Icons.Rounded.Wallpaper, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("From Gallery")
                        }
                        OutlinedButton(
                            onClick = onTakeWallpaperPhoto,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("camera_wallpaper_button")
                        ) {
                            Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Take Photo")
                        }
                        if (wallpaperBitmap != null) {
                            OutlinedButton(
                                onClick = onApplyAsPhoneWallpaper,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("apply_device_wallpaper_button")
                            ) {
                                Icon(Icons.Rounded.Wallpaper, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Set Phone Wallpaper", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onResetWallpaper,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("reset_wallpaper_button")
                            ) {
                                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Reset Aurora")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Built-in Liquid Themes",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WallpaperPreset.entries.forEach { preset ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectWallpaperPreset(preset) }
                                .testTag("wallpaper_preset_${preset.id}")
                                .padding(vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                androidx.compose.ui.graphics.Color(preset.glowA),
                                                androidx.compose.ui.graphics.Color(preset.midColor),
                                                androidx.compose.ui.graphics.Color(preset.glowB)
                                            )
                                        )
                                    )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (wallpaperBitmap != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val fitOptions = listOf(true to "Fill (Crop)", false to "Fit (Full)")
                        fitOptions.forEach { (isCrop, label) ->
                            val selected = settings.wallpaperFitCrop == isCrop
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .liquidGlassSurface(cornerRadius = 14.dp, isHighlighted = selected)
                                    .testTag(if (isCrop) "wallpaper_fill_crop" else "wallpaper_fit_full")
                                    .clickable { onSetWallpaperFitCrop(isCrop) }
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Wallpaper Dim & Glass Frost (${(settings.wallpaperDim * 100).toInt()}%)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (settings.wallpaperDim > 0.01f || settings.wallpaperBlurDp > 0.5f) {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    onSetWallpaperDim(0f)
                                    onSetWallpaperBlur(0f)
                                },
                                modifier = Modifier.testTag("reset_wallpaper_sharp_button")
                            ) {
                                Text("Sharp (0%)")
                            }
                        }
                    }
                    Text(
                        text = "0% keeps your gallery photo crystal sharp with no blur.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = settings.wallpaperDim,
                        onValueChange = onSetWallpaperDim,
                        valueRange = 0f..0.78f,
                        modifier = Modifier.testTag("wallpaper_dim_slider")
                    )

                    val supportsGpuBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    Text(
                        text = if (supportsGpuBlur) {
                            "Wallpaper Blur (${settings.wallpaperBlurDp.toInt()} dp) · Live GPU blur"
                        } else {
                            "Sharp photo mode active (Android 7–11 compatible)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (supportsGpuBlur) {
                        Slider(
                            value = settings.wallpaperBlurDp,
                            onValueChange = onSetWallpaperBlur,
                            valueRange = 0f..28f,
                            modifier = Modifier.testTag("wallpaper_blur_slider")
                        )
                    }
                }
            }
        }

        // Language Selection
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Language", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(8.dp))
                AssistantLanguage.entries.forEach { lang ->
                    val selected = settings.selectedLanguage == lang
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectLanguage(lang) }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(lang.displayName, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                lang.nativeLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Female Voice & TTS Tuning
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Female Assistant Voice", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedButton(onClick = { onPreviewVoice(settings.selectedVoiceName) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Test")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-speak replies", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.autoSpeakReplies,
                        onCheckedChange = onSetAutoSpeak,
                        modifier = Modifier.testTag("auto_speak_switch")
                    )
                }

                Text(
                    text = "Speech Rate (${String.format("%.2f", settings.speechRate)}x)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = settings.speechRate,
                    onValueChange = onSetSpeechRate,
                    valueRange = 0.65f..1.45f
                )

                Text(
                    text = "Voice Pitch (${String.format("%.2f", settings.speechPitch)}) — higher sounds brighter",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = settings.speechPitch,
                    onValueChange = onSetSpeechPitch,
                    valueRange = 0.8f..1.35f
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Text(
                    text = "Installed Voices (${availableVoices.size})",
                    style = MaterialTheme.typography.titleSmall
                )
                if (availableVoices.isEmpty()) {
                    Text(
                        text = "Using system default TextToSpeech voice. Install Hindi/Marathi voice data in Android Speech Settings if needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                } else {
                    availableVoices.take(8).forEach { voice ->
                        val selected = settings.selectedVoiceName == voice.name
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectVoice(voice.name) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = voice.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${voice.localeTag} · ${if (voice.isOffline) "Offline" else "Online"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onPreviewVoice(voice.name) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview voice", modifier = Modifier.size(20.dp))
                            }
                            if (selected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected voice",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Privacy, Microphone Mute & Activation Controls
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Text("Privacy & Activation", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (settings.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = if (settings.isMicMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text("Microphone Mute", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (settings.isMicMuted) "Paused · Mic & wake word blocked" else "Active when you speak or enable wake word",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (settings.isMicMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = settings.isMicMuted,
                        onCheckedChange = onToggleMicMute,
                        modifier = Modifier.testTag("mic_mute_switch")
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("\"Hey AIYARA\" Wake Word", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Persistent foreground microphone service",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        modifier = Modifier.testTag("wake_word_switch")
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Continuous Conversation", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Keep listening for follow-ups after replying until you say \"Stop\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.continuousConversation,
                        onCheckedChange = onToggleContinuousConversation,
                        modifier = Modifier.testTag("continuous_conversation_switch")
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Conversation Memory", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Remember recent context so follow-up questions make sense",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.memoryEnabled,
                        onCheckedChange = onToggleMemory,
                        modifier = Modifier.testTag("memory_enabled_switch")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "For Android privacy, an ongoing notification with Mute & Stop actions stays visible while wake word is active. To work like Siri on iPhone: set AIYARA as your Default Digital Assistant, then hold the Power/Side button, Home button, or swipe from a bottom corner over any app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                PermissionRow(
                    label = "Default Digital Assistant (Side/Home/Corner)",
                    granted = permissions.defaultAssistantActive,
                    onGrant = onOpenDefaultAssistantSettings,
                    actionLabel = if (permissions.defaultAssistantActive) "Manage" else "Set Default"
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onSummonSiriOverlay,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("summon_siri_overlay_button")
                    ) {
                        Icon(Icons.Rounded.Assistant, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Try Siri Overlay", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onRequestAddQuickTile,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_quick_tile_button")
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Quick Tile", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenBatteryOptimization,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.BatterySaver, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Unrestricted Battery (Keep Active)")
                }
            }
        }

        // Weather City
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Text("Default Weather City", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = cityInput,
                        onValueChange = { cityInput = it },
                        placeholder = { Text("e.g., Pune, Mumbai, Delhi") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onSaveWeatherCity(cityInput) },
                        modifier = Modifier.testTag("save_weather_city_button")
                    ) {
                        Text("Save")
                    }
                }
            }
        }

        // Permissions Overview
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Permissions & Privacy", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(8.dp))
                PermissionRow("Microphone (Voice)", permissions.micGranted, onGrant = onRequestMicPermission)
                PermissionRow("Notifications", permissions.notificationsGranted)
                PermissionRow("Contacts (Call by Name)", permissions.contactsGranted, onGrant = onRequestContactsPermission)
                PermissionRow("End Phone Calls (API 28+)", permissions.answerCallsGranted, onGrant = onRequestAnswerCallsPermission)
                PermissionRow("Phone Calls (optional)", permissions.callGranted)
                PermissionRow("SMS (optional)", permissions.smsGranted)
                PermissionRow("Coarse Location (Weather)", permissions.locationGranted)
                PermissionRow("Floating Overlay Bubble", permissions.overlayGranted, onGrant = onOpenOverlaySettings, actionLabel = "Enable")
                PermissionRow("Accessibility Automation", permissions.accessibilityEnabled, onGrant = onOpenAccessibilitySettings, actionLabel = "Enable")
                PermissionRow("Notification Reader (optional)", permissions.notificationReaderEnabled, onGrant = onOpenNotificationReader, actionLabel = "Enable")
                PermissionRow("App Usage Access", permissions.usageAccessGranted, onGrant = onOpenUsageAccess)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Android Restrictions: Continuous microphone listening requires an ongoing notification and may be paused by battery saver or OEM killers. Screen-off wake-word detection and waking the display depend on Android version, device hardware (dedicated low-power hotword DSP is reserved for system assistants), and permissions. Full power-off/on is blocked, and lock-screen actions respect device security. Use the orb, floating bubble, or default assistant gesture anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Device Compatibility (Android 7.0 – 17+)
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Text("Device Compatibility", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Running on Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · Supports Android 7.0 (API 24) through upcoming releases.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                CompatRow("Speech Recognition", if (permissions.speechRecognitionAvailable) "Available" else "Text fallback", permissions.speechRecognitionAvailable)
                CompatRow("Voice Synthesis (TTS)", if (permissions.ttsAvailable) "Ready" else "Unavailable", permissions.ttsAvailable)
                CompatRow("Flashlight Hardware", if (permissions.flashlightAvailable) "Available" else "Not present", permissions.flashlightAvailable)
                CompatRow(
                    "Battery Mode",
                    if (permissions.batteryUnrestricted) "Unrestricted" else "Optimized (may pause wake)",
                    permissions.batteryUnrestricted
                )
                CompatRow(
                    "Screen-Off Wake Word",
                    "Best-effort · OS/HW limited",
                    false
                )
                CompatRow(
                    "Liquid Glass Mode",
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Live GPU Blur" else "Frost Veil Mode",
                    true
                )
            }
        }

        // About AIYARA AI
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.aiyara_user_icon),
                        contentDescription = "AIYARA AI emblem",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Column {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (isLiveAiConnected) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.success.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, ext.success.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_connected_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Gemini AI Connected",
                                tint = ext.success,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Gemini AI Connected",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Live Marathi, Hindi & English answers via Firebase AI Logic (no API key needed).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    AiPlaceholderNoticeBanner()
                }
            }
        }
    }
}

@Composable
private fun CompatRow(
    label: String,
    value: String,
    active: Boolean
) {
    val ext = AiyaraTheme.extended
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) ext.success else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onGrant: (() -> Unit)? = null,
    actionLabel: String = "Allow"
) {
    val ext = AiyaraTheme.extended
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (!granted && onGrant != null) {
            OutlinedButton(onClick = onGrant) {
                Text(actionLabel)
            }
        } else {
            Text(
                text = if (granted) "Granted" else "Ask when used",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) ext.success else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
