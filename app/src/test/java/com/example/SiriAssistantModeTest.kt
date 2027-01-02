package com.example

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.quicksettings.TileService
import android.service.voice.VoiceInteractionService
import androidx.test.core.app.ApplicationProvider
import com.example.core.SiriActivationHelper
import com.example.service.AiyaraQuickTileService
import com.example.service.AiyaraVoiceInteractionService
import com.example.service.AiyaraVoiceInteractionSessionService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SiriAssistantModeTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun voiceInteractionServicesAreDeclaredWithSystemPermission() {
        val pm = context.packageManager
        val visInfo = pm.getServiceInfo(
            ComponentName(context, AiyaraVoiceInteractionService::class.java),
            PackageManager.GET_META_DATA
        )
        assertEquals("android.permission.BIND_VOICE_INTERACTION", visInfo.permission)
        assertTrue(visInfo.exported)
        assertNotNull(visInfo.metaData?.getInt("android.voice_interaction"))

        val sessionInfo = pm.getServiceInfo(
            ComponentName(context, AiyaraVoiceInteractionSessionService::class.java),
            0
        )
        assertEquals("android.permission.BIND_VOICE_INTERACTION", sessionInfo.permission)
        assertTrue(sessionInfo.exported)
    }

    @Test
    fun voiceInteractionIntentResolvesToAiyara() {
        val matches = context.packageManager.queryIntentServices(
            Intent(VoiceInteractionService.SERVICE_INTERFACE),
            PackageManager.GET_META_DATA
        )
        assertTrue(
            "Expected AiyaraVoiceInteractionService to handle VoiceInteractionService intent",
            matches.any { it.serviceInfo.name == AiyaraVoiceInteractionService::class.java.name }
        )
    }

    @Test
    fun quickSettingsTileIsDeclaredAndResolvable() {
        val pm = context.packageManager
        val tileInfo = pm.getServiceInfo(
            ComponentName(context, AiyaraQuickTileService::class.java),
            0
        )
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", tileInfo.permission)
        assertTrue(tileInfo.exported)

        val matches = pm.queryIntentServices(
            Intent(TileService.ACTION_QS_TILE),
            0
        )
        assertTrue(
            "Expected AiyaraQuickTileService to handle QS_TILE intent",
            matches.any { it.serviceInfo.name == AiyaraQuickTileService::class.java.name }
        )
    }

    @Test
    fun defaultAssistantHelperReturnsFalseWhenNotSetAndHandlesHapticSafely() {
        assertFalse(SiriActivationHelper.isDefaultDigitalAssistant(context))
        assertTrue(SiriActivationHelper.canRequestAddQuickTile())
        // Should never throw on devices without vibrator hardware
        SiriActivationHelper.triggerActivationHaptic(context)
    }
}
