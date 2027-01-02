package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.ui.theme.ThemeMode

enum class AssistantLanguage(
    val code: String,
    val displayName: String,
    val nativeLabel: String,
    val speechLocaleTag: String
) {
    AUTO("auto", "Auto Detect", "Auto (MR / HI / EN)", "en-IN"),
    ENGLISH("en", "English", "English", "en-IN"),
    HINDI("hi", "Hindi", "हिन्दी", "hi-IN"),
    MARATHI("mr", "Marathi", "मराठी", "mr-IN");

    companion object {
        fun fromCode(code: String?): AssistantLanguage =
            entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class AssistantOrbState(val label: String) {
    IDLE("Ready"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    SPEAKING("Speaking")
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val isFromUser: Boolean,
    val languageCode: String = "en",
    val actionTag: String? = null,
    val actionSucceeded: Boolean? = null,
    val isAiPlaceholder: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val triggerAtMillis: Long,
    val isCompleted: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val selectedLanguage: AssistantLanguage = AssistantLanguage.AUTO,
    val selectedVoiceName: String = "",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.12f,
    val autoSpeakReplies: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val continuousConversation: Boolean = true,
    val isMicMuted: Boolean = false,
    val weatherCity: String = "Pune",
    val wallpaperPath: String = "",
    val wallpaperDim: Float = 0f,
    val wallpaperBlurDp: Float = 0f,
    val wallpaperFitCrop: Boolean = true
)

data class VoiceOption(
    val name: String,
    val displayName: String,
    val localeTag: String,
    val isLikelyFemale: Boolean,
    val isOffline: Boolean
)

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class BatteryInfo(
    val levelPercent: Int,
    val isCharging: Boolean,
    val chargingSource: String,
    val temperatureC: Float,
    val voltageMv: Int,
    val health: String,
    val technology: String
)

data class WeatherInfo(
    val cityName: String,
    val country: String,
    val temperatureC: Double,
    val feelsLikeC: Double,
    val humidityPercent: Int,
    val windKmh: Double,
    val condition: String,
    val weatherCode: Int,
    val isDay: Boolean,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class AppUsageItem(
    val appName: String,
    val packageName: String,
    val totalMinutes: Long
)

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String
)

sealed interface PendingSensitiveAction {
    data class PhoneCall(val phoneNumber: String, val displayLabel: String) : PendingSensitiveAction
    data class SendSms(val phoneNumber: String, val message: String) : PendingSensitiveAction
    data class WhatsAppMessage(
        val phoneNumber: String?,
        val displayLabel: String,
        val message: String
    ) : PendingSensitiveAction
    data class AccessibilitySend(val description: String) : PendingSensitiveAction
}

data class ActionExecutionResult(
    val succeeded: Boolean,
    val spokenReply: String,
    val actionTag: String,
    val requiresPermission: String? = null,
    val pendingConfirmation: PendingSensitiveAction? = null,
    val weatherInfo: WeatherInfo? = null,
    val batteryInfo: BatteryInfo? = null,
    val calculatorExpression: String? = null,
    val calculatorValue: String? = null
)

sealed interface AiResult {
    data class LiveReply(val text: String, val language: AssistantLanguage) : AiResult
    data class Error(val message: String) : AiResult
}
