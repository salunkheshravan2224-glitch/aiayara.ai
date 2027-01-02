package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ReminderEntity
import com.example.ui.components.GlassCard
import com.example.ui.components.liquidGlassSurface
import com.example.ui.theme.AiyaraTheme
import com.example.ui.viewmodel.AssistantCardSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ControlsScreen(
    snapshot: AssistantCardSnapshot,
    isTorchOn: Boolean,
    isFloatingBubbleRunning: Boolean,
    overlayGranted: Boolean,
    isAccessibilityConnected: Boolean,
    reminders: List<ReminderEntity>,
    weatherCity: String,
    onToggleFlashlight: (Boolean) -> Unit,
    onToggleFloatingBubble: (Boolean) -> Unit,
    onSummonSiriOverlay: () -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit,
    onPerformAccessibilityAction: (String) -> Unit,
    onSetVolume: (Float) -> Unit,
    onSetBrightness: (Float) -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenSettingsScreen: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onRefreshWeather: () -> Unit,
    onRequestGpsWeather: () -> Unit,
    onRefreshTelemetry: () -> Unit,
    onAddReminder: (String, Int) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onDeleteReminder: (ReminderEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = AiyaraTheme.extended
    var appFilter by rememberSaveable { mutableStateOf("") }
    var showAddReminder by rememberSaveable { mutableStateOf(false) }
    val reminderTimeFmt = remember { SimpleDateFormat("hh:mm a, MMM d", Locale.getDefault()) }

    val filteredApps = remember(snapshot.installedApps, appFilter) {
        if (appFilter.isBlank()) snapshot.installedApps.take(18)
        else snapshot.installedApps.filter {
            it.label.contains(appFilter.trim(), ignoreCase = true)
        }.take(24)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 20.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Phone Controls",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Native Android tools, telemetry & apps",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefreshTelemetry,
                    modifier = Modifier.testTag("refresh_controls_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh device status",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Hands-Free Automation Card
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
                    Icon(
                        imageVector = Icons.Rounded.AccessibilityNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Hands-Free Automation", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BubbleChart,
                            contentDescription = null,
                            tint = if (isFloatingBubbleRunning) ext.success else MaterialTheme.colorScheme.secondary
                        )
                        Column {
                            Text("Floating AIYARA Bubble", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = when {
                                    isFloatingBubbleRunning -> "Active over other apps"
                                    overlayGranted -> "Tap switch to show floating icon"
                                    else -> "Requires \"Display over other apps\""
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = isFloatingBubbleRunning,
                        onCheckedChange = onToggleFloatingBubble,
                        modifier = Modifier.testTag("floating_bubble_switch")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onSummonSiriOverlay,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("controls_summon_siri_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BubbleChart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Summon Siri-Style Overlay")
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Accessibility Control", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (isAccessibilityConnected) {
                                "Connected · Scroll, tap, back, home & lock ready"
                            } else {
                                "Disabled · Enable in Android Settings for screen control"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isAccessibilityConnected) ext.success else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.testTag("open_accessibility_button")
                    ) {
                        Text(if (isAccessibilityConnected) "Manage" else "Enable")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ControlTile(
                        title = "Scroll ↓",
                        icon = Icons.Rounded.ArrowDownward,
                        active = false,
                        onClick = { onPerformAccessibilityAction("scroll_down") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_scroll_down")
                    )
                    ControlTile(
                        title = "Scroll ↑",
                        icon = Icons.Rounded.ArrowUpward,
                        active = false,
                        onClick = { onPerformAccessibilityAction("scroll_up") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_scroll_up")
                    )
                    ControlTile(
                        title = "Back",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        active = false,
                        onClick = { onPerformAccessibilityAction("back") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_back")
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ControlTile(
                        title = "Home",
                        icon = Icons.Rounded.Home,
                        active = false,
                        onClick = { onPerformAccessibilityAction("home") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_home")
                    )
                    ControlTile(
                        title = "Lock",
                        icon = Icons.Rounded.Lock,
                        active = false,
                        onClick = { onPerformAccessibilityAction("lock") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_lock")
                    )
                    ControlTile(
                        title = "End Call",
                        icon = Icons.Rounded.CallEnd,
                        active = false,
                        onClick = { onPerformAccessibilityAction("end_call") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_end_call")
                    )
                }
            }
        }

        // Quick Action Tiles
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ControlTile(
                        title = if (isTorchOn) "Torch ON" else "Flashlight",
                        icon = if (isTorchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                        active = isTorchOn,
                        onClick = { onToggleFlashlight(!isTorchOn) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_flashlight")
                    )
                    ControlTile(
                        title = "Wi-Fi",
                        icon = Icons.Rounded.Wifi,
                        active = false,
                        onClick = { onOpenSettingsScreen("wifi") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_wifi")
                    )
                    ControlTile(
                        title = "Bluetooth",
                        icon = Icons.Rounded.Bluetooth,
                        active = false,
                        onClick = { onOpenSettingsScreen("bluetooth") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_bluetooth")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ControlTile(
                        title = "Camera",
                        icon = Icons.Rounded.CameraAlt,
                        active = false,
                        onClick = { onOpenSettingsScreen("camera") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_camera")
                    )
                    ControlTile(
                        title = "Alerts",
                        icon = Icons.Rounded.Notifications,
                        active = false,
                        onClick = { onOpenSettingsScreen("notifications") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_notifications")
                    )
                    ControlTile(
                        title = "Settings",
                        icon = Icons.Rounded.Settings,
                        active = false,
                        onClick = { onOpenSettingsScreen("general") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tile_settings")
                    )
                }
            }
        }

        // Volume & Brightness Sliders
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Media Volume (${(snapshot.mediaVolume * 100).toInt()}%)",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Slider(
                    value = snapshot.mediaVolume,
                    onValueChange = onSetVolume,
                    valueRange = 0f..1f,
                    modifier = Modifier.testTag("volume_slider")
                )

                Spacer(modifier = Modifier.height(6.dp))

                val displayedBrightness = if (snapshot.windowBrightness < 0f) 0.7f else snapshot.windowBrightness
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrightnessMedium,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = "Brightness (${(displayedBrightness * 100).toInt()}%)",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    if (!snapshot.canWriteSystemSettings) {
                        TextButton(onClick = onOpenWriteSettings) {
                            Text("System Access")
                        }
                    }
                }
                Slider(
                    value = displayedBrightness,
                    onValueChange = onSetBrightness,
                    valueRange = 0.08f..1f,
                    modifier = Modifier.testTag("brightness_slider")
                )
            }
        }

        // Live Weather Card (Open-Meteo)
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
                        Icon(Icons.Rounded.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Live Weather", style = MaterialTheme.typography.titleMedium)
                    }
                    Row {
                        IconButton(onClick = onRequestGpsWeather) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = "Use GPS location", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onRefreshWeather) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh weather", modifier = Modifier.size(20.dp))
                        }
                    }
                }

                when {
                    snapshot.weatherLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Loading live weather for $weatherCity...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    snapshot.latestWeather != null -> {
                        val w = snapshot.latestWeather
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "${w.cityName}${if (w.country.isNotBlank()) ", ${w.country}" else ""}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${w.condition} · Feels like ${w.feelsLikeC.toInt()}°C",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Humidity ${w.humidityPercent}% · Wind ${w.windKmh.toInt()} km/h",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${w.temperatureC.toInt()}°C",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = snapshot.weatherError ?: "Tap refresh to load live weather for $weatherCity.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Live Battery Card
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                val b = snapshot.batteryInfo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (b?.isCharging == true) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            contentDescription = null,
                            tint = ext.success
                        )
                        Text("Battery Status", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = if (b != null) "${b.levelPercent}%" else "--",
                        style = MaterialTheme.typography.titleLarge,
                        color = ext.success
                    )
                }
                if (b != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (b.levelPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${b.chargingSource} · ${b.temperatureC}°C · ${b.health} · ${b.voltageMv} mV",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Reminders Card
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
                    Text("Reminders", style = MaterialTheme.typography.titleMedium)
                    TextButton(
                        onClick = { showAddReminder = true },
                        modifier = Modifier.testTag("add_reminder_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
                if (reminders.isEmpty()) {
                    Text(
                        text = "No reminders yet. Say \"Remind me to drink water in 15 minutes\" or tap Add.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    reminders.take(6).forEach { r ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = r.isCompleted,
                                onCheckedChange = { onToggleReminder(r) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = r.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = reminderTimeFmt.format(Date(r.triggerAtMillis)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteReminder(r) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete reminder", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // App Usage Stats Card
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
                    Text("App Usage (24h)", style = MaterialTheme.typography.titleMedium)
                    if (!snapshot.hasUsageAccess) {
                        OutlinedButton(onClick = { onOpenSettingsScreen("usage") }) {
                            Text("Grant Access")
                        }
                    }
                }
                if (!snapshot.hasUsageAccess) {
                    Text(
                        text = "Enable Usage Access in Android Settings to view real screen-time stats.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (snapshot.appUsage.isEmpty()) {
                    Text(
                        text = "No foreground app usage data recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                    snapshot.appUsage.forEach { usage ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(usage.appName, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${usage.totalMinutes} min",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Installed App Launcher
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
                    Icon(Icons.Rounded.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Launch Apps (${snapshot.installedApps.size})", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = appFilter,
                    onValueChange = { appFilter = it },
                    placeholder = { Text("Filter installed apps...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (filteredApps.isEmpty()) {
                    Text(
                        text = "No matching launchable apps found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, ext.glassBorder),
                                modifier = Modifier.clickable { onLaunchApp(app.packageName) }
                            ) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddReminder) {
        var title by remember { mutableStateOf("") }
        var delayMins by remember { mutableIntStateOf(15) }
        AlertDialog(
            onDismissRequest = { showAddReminder = false },
            title = { Text("New Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("What should I remind you?") },
                        singleLine = true
                    )
                    Text("Notify in $delayMins minutes", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 15, 30, 60).forEach { m ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (delayMins == m) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.clickable { delayMins = m }
                            ) {
                                Text(
                                    text = "${m}m",
                                    color = if (delayMins == m) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onAddReminder(title.trim(), delayMins)
                            showAddReminder = false
                        }
                    }
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddReminder = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ControlTile(
    title: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .liquidGlassSurface(cornerRadius = 22.dp, isHighlighted = active)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}
