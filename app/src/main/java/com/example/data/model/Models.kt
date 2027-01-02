package com.example.data.model

import android.net.Uri
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject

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
    val timestamp: Long = System.currentTimeMillis(),
    val citationsJson: String = "",
    val searchQueries: String = "",
    val usedWebSearch: Boolean = false,
    val searchEntryPointHtml: String = "",
    val supportedClaimsCount: Int = 0
)

data class SourceCitation(
    val title: String,
    val url: String,
    val domain: String
)

object CitationCodec {
    private const val MAX_CITATIONS = 8
    private const val MAX_QUERIES = 4
    private const val QUERY_SEP = "\n"

    fun extractDomain(rawUrl: String): String {
        val host = try {
            Uri.parse(rawUrl).host.orEmpty()
        } catch (_: Exception) {
            ""
        }
        return host.removePrefix("www.").ifBlank { "web source" }
    }

    fun isSafeWebUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

    fun encode(citations: List<SourceCitation>): String {
        if (citations.isEmpty()) return ""
        val arr = JSONArray()
        citations.take(MAX_CITATIONS).forEach { c ->
            if (isSafeWebUrl(c.url)) {
                arr.put(
                    JSONObject()
                        .put("title", c.title)
                        .put("url", c.url)
                        .put("domain", c.domain)
                )
            }
        }
        return if (arr.length() == 0) "" else arr.toString()
    }

    fun decode(json: String): List<SourceCitation> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<SourceCitation>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (!isSafeWebUrl(url)) continue
                val domain = obj.optString("domain").trim().ifBlank { extractDomain(url) }
                val title = obj.optString("title").trim().ifBlank { domain }
                result.add(SourceCitation(title = title, url = url, domain = domain))
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeQueries(queries: List<String>): String =
        queries.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_QUERIES).joinToString(QUERY_SEP)

    fun decodeQueries(raw: String): List<String> =
        if (raw.isBlank()) emptyList()
        else raw.split(QUERY_SEP).map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Strips any active script tags or inline event handlers from Gemini's
     * searchEntryPoint.renderedContent before rendering in a JS-disabled WebView.
     */
    fun sanitizeSearchEntryPointHtml(rawHtml: String): String {
        if (rawHtml.isBlank()) return ""
        return rawHtml
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<iframe[^>]*>.*?</iframe>"), "")
            .replace(Regex("(?i)\\son[a-z]+\\s*=\\s*\"[^\"]*\""), "")
            .replace(Regex("(?i)\\son[a-z]+\\s*=\\s*'[^']*'"), "")
            .replace(Regex("(?i)href\\s*=\\s*\"javascript:[^\"]*\""), "href=\"#\"")
            .replace(Regex("(?i)href\\s*=\\s*'javascript:[^']*'"), "href='#'")
            .trim()
    }

    /**
     * Builds a safe Google Search URL for a suggested query chip.
     */
    fun buildGoogleSearchUrl(query: String): String =
        "https://www.google.com/search?q=" + Uri.encode(query.trim())
}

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
    val memoryEnabled: Boolean = true,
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
    data class LiveReply(
        val text: String,
        val language: AssistantLanguage,
        val citations: List<SourceCitation> = emptyList(),
        val searchQueries: List<String> = emptyList(),
        val usedWebSearch: Boolean = false,
        val searchEntryPointHtml: String = "",
        val supportedClaimsCount: Int = 0
    ) : AiResult
    data class Error(val message: String) : AiResult
}
