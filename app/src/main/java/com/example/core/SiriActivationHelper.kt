package com.example.core

import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.R
import com.example.service.AiyaraQuickTileService

/**
 * Helpers for Siri-style system integration on Android:
 * - Default Digital Assistant status check (Power/Side button, Home hold, corner swipe)
 * - Quick Settings Tile one-tap add prompt (Android 13+)
 * - Crisp haptic pulse on assistant summon
 */
object SiriActivationHelper {

    fun isDefaultDigitalAssistant(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                    if (roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) return true
                }
            }
            val voiceService = Settings.Secure.getString(
                context.contentResolver,
                "voice_interaction_service"
            ).orEmpty()
            val assistComponent = Settings.Secure.getString(
                context.contentResolver,
                "assistant"
            ).orEmpty()
            val pkg = context.packageName
            voiceService.startsWith("$pkg/") || assistComponent.startsWith("$pkg/")
        } catch (_: Exception) {
            false
        }
    }

    fun canRequestAddQuickTile(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun requestAddQuickSettingsTile(context: Context, onResult: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onResult("Pull down Quick Settings, tap Edit (pencil), and drag \"Ask AIYARA\" into your tiles.")
            return
        }
        try {
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm == null) {
                onResult("Could not access Quick Settings. Pull down the shade, tap Edit, and add \"Ask AIYARA\".")
                return
            }
            val component = ComponentName(context, AiyaraQuickTileService::class.java)
            val icon = Icon.createWithResource(context, R.drawable.ic_stat_aiyara)
            val label = context.getString(R.string.quick_tile_label)
            sbm.requestAddTileService(
                component,
                label,
                icon,
                ContextCompat.getMainExecutor(context)
            ) { resultCode ->
                val msg = when (resultCode) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        "\"Ask AIYARA\" tile added to your Quick Settings!"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        "\"Ask AIYARA\" is already in your Quick Settings!"
                    else ->
                        "You can add \"Ask AIYARA\" anytime from Quick Settings → Edit."
                }
                onResult(msg)
            }
        } catch (_: Exception) {
            onResult("Pull down Quick Settings, tap Edit, and drag \"Ask AIYARA\" into your tiles.")
        }
    }

    fun triggerActivationHaptic(context: Context) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(28L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(28L)
            }
        } catch (_: Exception) {
            // Non-fatal on devices without vibrator permission/hardware
        }
    }
}
