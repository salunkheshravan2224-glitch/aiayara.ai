package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.WakeWordService
import com.example.ui.AiyaraApp
import com.example.ui.theme.AiyaraAiTheme
import com.example.ui.viewmodel.AiyaraViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: AiyaraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (intent?.getBooleanExtra(WakeWordService.EXTRA_WAKE_TRIGGERED, false) == true) {
            viewModel.startListeningFromWakeWord()
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()

            LaunchedEffect(snapshot.windowBrightness) {
                val b = snapshot.windowBrightness
                if (b >= 0.05f) {
                    val attrs = window.attributes
                    attrs.screenBrightness = b
                    window.attributes = attrs
                }
            }

            AiyaraAiTheme(themeMode = settings.themeMode) {
                AiyaraApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE_TRIGGERED, false)) {
            viewModel.startListeningFromWakeWord()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDeviceSnapshot()
    }
}
