package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import com.example.data.model.AssistantLanguage
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aiyaraDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "aiyara_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val VOICE_NAME = stringPreferencesKey("voice_name")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val WAKE_WORD = booleanPreferencesKey("wake_word")
        val CONTINUOUS_CONVERSATION = booleanPreferencesKey("continuous_conversation")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val MIC_MUTED = booleanPreferencesKey("mic_muted")
        val WEATHER_CITY = stringPreferencesKey("weather_city")
        val WALLPAPER_PATH = stringPreferencesKey("wallpaper_path")
        val WALLPAPER_DIM = floatPreferencesKey("wallpaper_dim")
        val WALLPAPER_BLUR_DP = floatPreferencesKey("wallpaper_blur_dp")
        val WALLPAPER_SHARP_V2 = booleanPreferencesKey("wallpaper_sharp_v2")
        val WALLPAPER_FIT_CROP = booleanPreferencesKey("wallpaper_fit_crop")
    }

    val settingsFlow: Flow<AppSettings> = context.aiyaraDataStore.data.map { prefs ->
        val themeName = prefs[Keys.THEME_MODE]
        val themeMode = ThemeMode.entries.firstOrNull { it.name == themeName } ?: ThemeMode.DARK
        AppSettings(
            themeMode = themeMode,
            selectedLanguage = AssistantLanguage.fromCode(prefs[Keys.LANGUAGE]),
            selectedVoiceName = prefs[Keys.VOICE_NAME] ?: "",
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.5f),
            speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.12f).coerceIn(0.75f, 1.4f),
            autoSpeakReplies = prefs[Keys.AUTO_SPEAK] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD] ?: false,
            continuousConversation = prefs[Keys.CONTINUOUS_CONVERSATION] ?: true,
            memoryEnabled = prefs[Keys.MEMORY_ENABLED] ?: true,
            isMicMuted = prefs[Keys.MIC_MUTED] ?: false,
            weatherCity = prefs[Keys.WEATHER_CITY]?.takeIf { it.isNotBlank() } ?: "Pune",
            wallpaperPath = prefs[Keys.WALLPAPER_PATH] ?: "",
            wallpaperDim = if (prefs[Keys.WALLPAPER_SHARP_V2] == true) {
                (prefs[Keys.WALLPAPER_DIM] ?: 0f).coerceIn(0f, 0.80f)
            } else {
                0f
            },
            wallpaperBlurDp = if (prefs[Keys.WALLPAPER_SHARP_V2] == true) {
                (prefs[Keys.WALLPAPER_BLUR_DP] ?: 0f).coerceIn(0f, 28f)
            } else {
                0f
            },
            wallpaperFitCrop = prefs[Keys.WALLPAPER_FIT_CROP] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.aiyaraDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setLanguage(language: AssistantLanguage) {
        context.aiyaraDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setVoiceName(voiceName: String) {
        context.aiyaraDataStore.edit { it[Keys.VOICE_NAME] = voiceName }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.aiyaraDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.5f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.aiyaraDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.75f, 1.4f) }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.aiyaraDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.aiyaraDataStore.edit { it[Keys.WAKE_WORD] = enabled }
    }

    suspend fun setContinuousConversation(enabled: Boolean) {
        context.aiyaraDataStore.edit { it[Keys.CONTINUOUS_CONVERSATION] = enabled }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        context.aiyaraDataStore.edit { it[Keys.MEMORY_ENABLED] = enabled }
    }

    suspend fun setMicMuted(muted: Boolean) {
        context.aiyaraDataStore.edit { it[Keys.MIC_MUTED] = muted }
    }

    suspend fun setWeatherCity(city: String) {
        val clean = city.trim()
        if (clean.isNotEmpty()) {
            context.aiyaraDataStore.edit { it[Keys.WEATHER_CITY] = clean }
        }
    }

    suspend fun setWallpaperPath(path: String) {
        context.aiyaraDataStore.edit { it[Keys.WALLPAPER_PATH] = path }
    }

    suspend fun setWallpaperDim(dim: Float) {
        context.aiyaraDataStore.edit {
            it[Keys.WALLPAPER_SHARP_V2] = true
            it[Keys.WALLPAPER_DIM] = dim.coerceIn(0f, 0.80f)
        }
    }

    suspend fun setWallpaperBlurDp(blurDp: Float) {
        context.aiyaraDataStore.edit {
            it[Keys.WALLPAPER_SHARP_V2] = true
            it[Keys.WALLPAPER_BLUR_DP] = blurDp.coerceIn(0f, 28f)
        }
    }

    suspend fun setWallpaperFitCrop(fitCrop: Boolean) {
        context.aiyaraDataStore.edit { it[Keys.WALLPAPER_FIT_CROP] = fitCrop }
    }
}
