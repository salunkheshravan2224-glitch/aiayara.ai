package com.example.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.R

/**
 * Quick Settings Tile ("Ask AIYARA") so users can summon AIYARA in one swipe + tap
 * from anywhere on their Android phone, even if they keep another default assistant.
 */
class AiyaraQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = getString(R.string.quick_tile_label)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = getString(R.string.quick_tile_subtitle)
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        // If overlay permission is granted, summon the Siri-style edge-glow overlay right over the current app
        if (Settings.canDrawOverlays(this)) {
            if (FloatingAssistantService.wakeAndListen(this)) {
                return
            }
        }

        // Otherwise open AIYARA directly in listening mode
        val assistIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    301,
                    assistIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(assistIntent)
            }
        } catch (_: Exception) {
            try {
                startActivity(assistIntent)
            } catch (_: Exception) {
                // Safe ignore
            }
        }
    }
}
