package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val TOKEN_FROM_INTENT_PREFS = "aiyara_appcheck_meta"
private const val TOKEN_FROM_INTENT_KEY = "token_from_intent"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val RECAPTCHA_PENDING_PLACEHOLDER = "recaptcha-site-key-pending-publish"

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    val siteKey = context.getString(resId).trim()
    if (siteKey.isBlank() || siteKey == RECAPTCHA_PENDING_PLACEHOLDER) return null
    return siteKey
}

private fun installRecaptcha(context: Context): Boolean {
    val siteKey = resolveRecaptchaSiteKey(context)
    return if (siteKey != null) {
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            RecaptchaAppCheckProviderFactory.getInstance(siteKey)
        )
        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
        true
    } else {
        Log.e(TAG, "Valid recaptcha_site_key string resource not found.")
        false
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val debugPrefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            val metaPrefs = context.getSharedPreferences(TOKEN_FROM_INTENT_PREFS, Context.MODE_PRIVATE)
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                // Synchronous commit() is required before DebugAppCheckProviderFactory reads the secret.
                debugPrefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                metaPrefs.edit()
                    .putBoolean(TOKEN_FROM_INTENT_KEY, true)
                    .commit()
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "App Check debug secret injected; DebugAppCheckProviderFactory installed.")
            } else if (metaPrefs.getBoolean(TOKEN_FROM_INTENT_KEY, false) &&
                !debugPrefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()
            ) {
                // Previously launched with a registered AI Studio debug token; keep using it.
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "Reusing previously injected App Check debug token.")
            } else {
                // Standalone device install (e.g. downloaded APK) with no injected debug token:
                // use real reCAPTCHA Enterprise App Check instead of generating an unregistered UUID.
                Log.i(TAG, "No injected debug token; installing reCAPTCHA App Check provider for standalone device.")
                if (!installRecaptcha(context)) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    Log.w(TAG, "Falling back to DebugAppCheckProviderFactory (no reCAPTCHA site key).")
                }
            }
        } else {
            installRecaptcha(context)
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
