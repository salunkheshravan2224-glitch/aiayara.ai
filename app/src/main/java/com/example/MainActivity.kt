package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.configureAppCheck
import com.example.core.signOutUser
import com.example.service.FloatingAssistantService
import com.example.service.WakeWordService
import com.example.ui.AiyaraApp
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.AiyaraAiTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.AiyaraViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {

    private var wakeTriggeredState = mutableStateOf(false)
    private var pendingOverlayCommandState = mutableStateOf<String?>(null)
    private var sharedWallpaperUriState = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must run before setContent, ViewModels, or any Firebase operation so debug App Check token is stored.
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        if (intent?.getBooleanExtra(WakeWordService.EXTRA_WAKE_TRIGGERED, false) == true ||
            intent?.action == Intent.ACTION_ASSIST
        ) {
            applyLockScreenWakeFlags()
            wakeTriggeredState.value = true
        }
        intent?.getStringExtra(FloatingAssistantService.EXTRA_VOICE_COMMAND)
            ?.takeIf { it.isNotBlank() }
            ?.let { pendingOverlayCommandState.value = it }
        extractSharedImageUri(intent)?.let { sharedWallpaperUriState.value = it }

        setContent {
            val wakeTriggered by wakeTriggeredState
            var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentUser = auth.currentUser
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose {
                    Firebase.auth.removeAuthStateListener(listener)
                }
            }

            if (currentUser == null) {
                AiyaraAiTheme(themeMode = ThemeMode.DARK) {
                    AuthScreen(
                        onAuthSuccess = {
                            currentUser = Firebase.auth.currentUser
                        }
                    )
                }
            } else {
                val user = currentUser!!
                val uid = user.uid
                key(uid) {
                    val context = LocalContext.current
                    val scope = rememberCoroutineScope()
                    val credentialManager = remember(context) { CredentialManager.create(context) }
                    val vm: AiyaraViewModel = viewModel(
                        key = uid,
                        factory = ViewModelProvider.AndroidViewModelFactory.getInstance(application)
                    )
                    val settings by vm.settings.collectAsStateWithLifecycle()
                    val snapshot by vm.snapshot.collectAsStateWithLifecycle()

                    val pendingOverlayCommand by pendingOverlayCommandState
                    val sharedWallpaperUri by sharedWallpaperUriState

                    LaunchedEffect(wakeTriggered) {
                        if (wakeTriggered) {
                            wakeTriggeredState.value = false
                            vm.startListeningFromWakeWord()
                        }
                    }

                    LaunchedEffect(pendingOverlayCommand) {
                        val cmd = pendingOverlayCommand
                        if (!cmd.isNullOrBlank()) {
                            pendingOverlayCommandState.value = null
                            vm.submitUserInput(cmd)
                        }
                    }

                    LaunchedEffect(sharedWallpaperUri) {
                        val uri = sharedWallpaperUri
                        if (uri != null) {
                            sharedWallpaperUriState.value = null
                            vm.setWallpaperFromUri(uri)
                        }
                    }

                    LaunchedEffect(snapshot.windowBrightness) {
                        val b = snapshot.windowBrightness
                        if (b >= 0.05f) {
                            val attrs = window.attributes
                            attrs.screenBrightness = b
                            window.attributes = attrs
                        }
                    }

                    AiyaraAiTheme(themeMode = settings.themeMode) {
                        AiyaraApp(
                            viewModel = vm,
                            userDisplayName = user.displayName.orEmpty().ifBlank { user.email.orEmpty().ifBlank { "Google User" } },
                            userEmail = user.email.orEmpty(),
                            onSignOut = {
                                vm.stopCloudSyncBeforeSignOut()
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = {
                                        currentUser = null
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE_TRIGGERED, false) ||
            intent.action == Intent.ACTION_ASSIST
        ) {
            applyLockScreenWakeFlags()
            wakeTriggeredState.value = true
        }
        intent.getStringExtra(FloatingAssistantService.EXTRA_VOICE_COMMAND)
            ?.takeIf { it.isNotBlank() }
            ?.let { pendingOverlayCommandState.value = it }
        extractSharedImageUri(intent)?.let { sharedWallpaperUriState.value = it }
    }

    private fun extractSharedImageUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val type = intent.type.orEmpty()
        if (!type.startsWith("image/")) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }

    private fun applyLockScreenWakeFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }
}
