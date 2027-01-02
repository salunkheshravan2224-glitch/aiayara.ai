package com.example.service

import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

/**
 * Spawns [AiyaraVoiceInteractionSession] whenever the user invokes AIYARA
 * via Power/Side button hold, Home button hold, or bottom-corner swipe.
 */
class AiyaraVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return AiyaraVoiceInteractionSession(this)
    }
}
