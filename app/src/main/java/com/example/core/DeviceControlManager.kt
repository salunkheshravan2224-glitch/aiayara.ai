package com.example.core

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.data.model.AppUsageItem
import com.example.data.model.BatteryInfo
import com.example.data.model.ContactMatch
import com.example.data.model.InstalledAppInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class DeviceControlManager(private val context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _isTorchOn = MutableStateFlow(false)
    val isTorchOn: StateFlow<Boolean> = _isTorchOn.asStateFlow()

    private var torchCameraId: String? = null
    private var hasFlashHardware: Boolean = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                _isTorchOn.value = enabled
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == torchCameraId) {
                _isTorchOn.value = false
            }
        }
    }

    init {
        findTorchCamera()
        try {
            cameraManager?.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {
            // Safe ignore on devices without camera service
        }
    }

    fun release() {
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun findTorchCamera() {
        val manager = cameraManager ?: return
        try {
            for (id in manager.cameraIdList) {
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (hasFlash && (facing == CameraCharacteristics.LENS_FACING_BACK || torchCameraId == null)) {
                    torchCameraId = id
                    hasFlashHardware = true
                    if (facing == CameraCharacteristics.LENS_FACING_BACK) break
                }
            }
        } catch (_: Exception) {
            hasFlashHardware = false
        }
    }

    fun isFlashlightAvailable(): Boolean = hasFlashHardware && torchCameraId != null

    fun setFlashlight(enabled: Boolean): Pair<Boolean, String> {
        val manager = cameraManager ?: return false to "Camera service is unavailable on this device."
        val camId = torchCameraId ?: return false to "No flashlight hardware detected on this device."
        return try {
            manager.setTorchMode(camId, enabled)
            _isTorchOn.value = enabled
            true to if (enabled) "Flashlight turned on." else "Flashlight turned off."
        } catch (e: Exception) {
            false to "Could not control flashlight: ${e.localizedMessage ?: "hardware busy"}."
        }
    }

    fun getMediaVolumeFraction(): Float {
        val am = audioManager ?: return 0.5f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return cur.toFloat() / max.toFloat()
    }

    fun setMediaVolumeFraction(fraction: Float): Pair<Boolean, String> {
        val am = audioManager ?: return false to "Audio service unavailable."
        return try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (fraction.coerceIn(0f, 1f) * max).toInt()
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            val pct = ((target.toFloat() / max) * 100).toInt()
            true to "Media volume set to $pct%."
        } catch (e: SecurityException) {
            false to "Volume adjustment blocked by Do Not Disturb policy."
        } catch (e: Exception) {
            false to "Could not adjust volume: ${e.localizedMessage ?: "unknown error"}."
        }
    }

    fun adjustVolumeStep(increase: Boolean): Pair<Boolean, String> {
        val am = audioManager ?: return false to "Audio service unavailable."
        return try {
            val direction = if (increase) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            val pct = (getMediaVolumeFraction() * 100).toInt()
            true to "Media volume is now $pct%."
        } catch (_: SecurityException) {
            false to "Volume change blocked by Do Not Disturb."
        } catch (e: Exception) {
            false to "Could not change volume: ${e.localizedMessage ?: "error"}."
        }
    }

    fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(context)

    fun openWriteSettingsPermission(): Pair<Boolean, String> {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        return launchIntent(intent, "system brightness settings")
    }

    fun setSystemBrightnessIfPermitted(fraction: Float): Boolean {
        if (!canWriteSystemSettings()) return false
        return try {
            val value = (fraction.coerceIn(0.05f, 1f) * 255).toInt()
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getBatteryInfo(): BatteryInfo? {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val status = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(null, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(null, filter)
            }
        } catch (_: Exception) {
            try {
                context.registerReceiver(null, filter)
            } catch (_: Exception) {
                null
            }
        } ?: return null

        val level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) (level * 100) / scale else 0

        val chargeState = status.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = chargeState == BatteryManager.BATTERY_STATUS_CHARGING ||
            chargeState == BatteryManager.BATTERY_STATUS_FULL

        val plugged = status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (isCharging) "Charging" else "Battery"
        }

        val tempTenths = status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val voltageMv = status.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val tech = status.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion"
        val healthCode = status.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        val health = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Poor"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Normal"
        }

        return BatteryInfo(
            levelPercent = pct,
            isCharging = isCharging,
            chargingSource = source,
            temperatureC = tempTenths / 10f,
            voltageMv = voltageMv,
            health = health,
            technology = tech
        )
    }

    fun getInstalledApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return resolveInfos
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isEmpty()) return@mapNotNull null
                InstalledAppInfo(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun openAppByNameOrPackage(query: String): Pair<Boolean, String> {
        val apps = getInstalledApps()
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return false to "Please tell me which app to open."

        val exact = apps.firstOrNull {
            it.label.lowercase() == normalized || it.packageName.lowercase() == normalized
        }
        val partial = exact ?: apps.firstOrNull {
            it.label.lowercase().contains(normalized) || normalized.contains(it.label.lowercase())
        }

        if (partial == null) {
            return false to "I couldn't find an installed app matching \"$query\"."
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(partial.packageName)
            ?: return false to "Android couldn't launch ${partial.label}."
        return launchIntent(launchIntent, partial.label)
    }

    fun openSettingsScreen(type: String): Pair<Boolean, String> {
        val candidates: List<Pair<Intent, String>> = when (type) {
            "wifi" -> buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) to "Wi-Fi & Internet panel")
                }
                add(Intent(Settings.ACTION_WIFI_SETTINGS) to "Wi-Fi settings")
                add(Intent(Settings.ACTION_SETTINGS) to "Settings")
            }
            "bluetooth" -> listOf(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to "Bluetooth settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "display" -> listOf(
                Intent(Settings.ACTION_DISPLAY_SETTINGS) to "Display settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "sound" -> listOf(
                Intent(Settings.ACTION_SOUND_SETTINGS) to "Sound settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "battery" -> listOf(
                Intent(Intent.ACTION_POWER_USAGE_SUMMARY) to "Battery settings",
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS) to "Battery Saver settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "notifications" -> buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    add(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        } to "Notification settings"
                    )
                }
                add(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    } to "App notification details"
                )
                add(Intent(Settings.ACTION_SETTINGS) to "Settings")
            }
            "all_notifications" -> listOf(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) to "Notification policy settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "usage" -> listOf(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS) to "App Usage Access settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "battery_optimization" -> listOf(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) to "Battery optimization settings",
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                } to "App info settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "camera" -> listOf(
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) to "Camera",
                Intent(MediaStore.ACTION_IMAGE_CAPTURE) to "Camera"
            )
            "overlay" -> listOf(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ) to "Display over other apps settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "accessibility" -> listOf(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS) to "Accessibility settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "assistant" -> listOf(
                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS) to "Default digital assistant settings",
                Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS) to "Default apps settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            "notification_listener" -> listOf(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) to "Notification Access settings",
                Intent(Settings.ACTION_SETTINGS) to "Settings"
            )
            else -> listOf(Intent(Settings.ACTION_SETTINGS) to "Settings")
        }

        for ((intent, label) in candidates) {
            val result = launchIntent(intent, label)
            if (result.first) return result
        }
        return false to "Couldn't open that system screen on this device."
    }

    fun openNotificationsShade(): Pair<Boolean, String> {
        // Android prohibits third-party apps from forcibly pulling down the notification shade
        // on modern versions without privileged permissions; open the app's notification settings transparently.
        return openSettingsScreen("notifications")
    }

    fun performWebSearch(query: String): Pair<Boolean, String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return false to "Please provide a search term."
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
        return launchIntent(intent, "web search for \"$trimmed\"")
    }

    fun setSystemAlarm(hour: Int, minute: Int, message: String): Pair<Boolean, String> {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, message.ifBlank { "AIYARA Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(intent, String.format("alarm for %02d:%02d", hour, minute))
    }

    fun setSystemTimer(seconds: Int, message: String): Pair<Boolean, String> {
        val safeSeconds = seconds.coerceIn(1, 86400)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, message.ifBlank { "AIYARA Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(intent, "timer for $safeSeconds seconds")
    }

    fun hasCallPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    fun hasAnswerCallsPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            false
        }

    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun hasSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun findContactByName(queryName: String): ContactMatch? {
        if (!hasContactsPermission()) return null
        val target = queryName.trim()
        if (target.isEmpty()) return null
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$target%"),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)?.trim().orEmpty()
                    val number = cursor.getString(1)?.trim().orEmpty()
                    if (number.isNotBlank()) ContactMatch(name.ifBlank { target }, number) else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("MissingPermission")
    fun endCurrentCall(): Pair<Boolean, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false to "Ending calls programmatically requires Android 9 (API 28) or newer."
        }
        if (!hasAnswerCallsPermission()) {
            return false to "Grant Answer Phone Calls permission in Settings to end calls by voice."
        }
        val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            ?: return false to "Telecom service unavailable on this device."
        return try {
            @Suppress("DEPRECATION")
            val ended = tm.endCall()
            if (ended) true to "Call ended." else false to "No active call to end right now."
        } catch (e: Exception) {
            false to "Could not end call: ${e.localizedMessage ?: "restricted by Android"}."
        }
    }

    fun openWhatsAppChat(phoneNumber: String?, message: String): Pair<Boolean, String> {
        val pm = context.packageManager
        val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            try {
                pm.getLaunchIntentForPackage(pkg) != null
            } catch (_: Exception) {
                false
            }
        }
        val digitsOnly = phoneNumber.orEmpty().filter { it.isDigit() }
        val encodedText = URLEncoder.encode(message, "UTF-8")

        if (digitsOnly.isNotEmpty()) {
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$digitsOnly&text=$encodedText")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                if (waPkg != null) setPackage(waPkg)
            }
            val (ok, _) = launchIntent(intent, "WhatsApp chat")
            if (ok) {
                return true to "Opened WhatsApp with your message ready. Tap Send or confirm via voice."
            }
        }

        if (waPkg != null && message.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
                setPackage(waPkg)
            }
            val (ok, _) = launchIntent(sendIntent, "WhatsApp")
            if (ok) {
                return true to "Opened WhatsApp with \"$message\" ready to send."
            }
        }

        return openAppByNameOrPackage("WhatsApp")
    }

    fun openCameraWithLens(front: Boolean?): Pair<Boolean, String> {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            if (front != null) {
                putExtra("android.intent.extras.CAMERA_FACING", if (front) 1 else 0)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", front)
            }
        }
        val label = when (front) {
            true -> "front camera"
            false -> "rear camera"
            null -> "Camera"
        }
        val (ok, msg) = launchIntent(intent, label)
        return if (ok) true to msg else openSettingsScreen("camera")
    }

    fun placePhoneCall(phoneNumber: String): Pair<Boolean, String> {
        val cleaned = phoneNumber.filter { it.isDigit() || it == '+' }
        if (cleaned.isEmpty()) return false to "Invalid phone number."
        return if (hasCallPermission()) {
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$cleaned"))
            launchIntent(intent, "calling $cleaned")
        } else {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned"))
            val (ok, _) = launchIntent(dialIntent, "dialer for $cleaned")
            if (ok) {
                true to "Call permission not granted. Opened the dialer with $cleaned so you can tap Call."
            } else {
                false to "No phone dialer app is available on this device."
            }
        }
    }

    fun sendSms(phoneNumber: String, message: String): Pair<Boolean, String> {
        val cleaned = phoneNumber.filter { it.isDigit() || it == '+' }
        if (cleaned.isEmpty()) return false to "Invalid recipient phone number."
        if (message.isBlank()) return false to "Message text cannot be empty."

        if (hasSmsPermission()) {
            return try {
                val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                if (smsManager == null) {
                    openSmsComposer(cleaned, message)
                } else {
                    val parts = smsManager.divideMessage(message)
                    if (parts.size > 1) {
                        smsManager.sendMultipartTextMessage(cleaned, null, parts, null, null)
                    } else {
                        smsManager.sendTextMessage(cleaned, null, message, null, null)
                    }
                    true to "SMS sent to $cleaned."
                }
            } catch (e: Exception) {
                false to "Failed to send SMS: ${e.localizedMessage ?: "carrier/permission error"}."
            }
        }
        return openSmsComposer(cleaned, message)
    }

    private fun openSmsComposer(phoneNumber: String, message: String): Pair<Boolean, String> {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phoneNumber")).apply {
            putExtra("sms_body", message)
        }
        val (ok, _) = launchIntent(intent, "SMS app")
        return if (ok) {
            true to "SMS permission not granted. Opened your SMS app with the message ready to send."
        } else {
            false to "No SMS messaging app found on this device."
        }
    }

    fun hasUsageStatsAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun getTodayAppUsage(limit: Int = 6): List<AppUsageItem> {
        if (!hasUsageStatsAccess()) return emptyList()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
        val end = System.currentTimeMillis()
        val start = end - TimeUnit.HOURS.toMillis(24)
        val stats = try {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
        } catch (_: Exception) {
            null
        } ?: return emptyList()

        val pm = context.packageManager
        return stats
            .filter { it.totalTimeInForeground >= 60_000L }
            .groupBy { it.packageName }
            .map { (pkg, entries) ->
                val totalMs = entries.sumOf { it.totalTimeInForeground }
                val label = try {
                    val info = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    pkg.substringAfterLast('.')
                }
                AppUsageItem(
                    appName = label,
                    packageName = pkg,
                    totalMinutes = TimeUnit.MILLISECONDS.toMinutes(totalMs)
                )
            }
            .sortedByDescending { it.totalMinutes }
            .take(limit)
    }

    private fun launchIntent(intent: Intent, label: String): Pair<Boolean, String> {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true to "Opened $label."
        } catch (_: Exception) {
            false to "Couldn't open $label on this device."
        }
    }
}
