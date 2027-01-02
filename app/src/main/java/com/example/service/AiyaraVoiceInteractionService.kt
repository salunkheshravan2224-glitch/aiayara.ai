package com.example.service

import android.service.voice.VoiceInteractionService

/**
 * Registers AIYARA as a real Android Default Digital Assistant.
 * When selected in Settings → Default apps → Digital assistant app,
 * long-pressing Power/Side, Home, or swiping from the bottom corner
 * launches AIYARA's Siri-style glowing overlay directly over any app.
 */
class AiyaraVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}
