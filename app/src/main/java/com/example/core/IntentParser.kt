package com.example.core

import com.example.data.model.ActionExecutionResult
import com.example.data.model.AssistantLanguage
import com.example.data.model.PendingSensitiveAction
import com.example.data.remote.WeatherRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IntentParser(
    private val deviceControl: DeviceControlManager,
    private val weatherRepository: WeatherRepository,
    private val onAddReminder: suspend (title: String, triggerAtMillis: Long) -> Boolean
) {

    suspend fun tryHandleCommand(
        rawText: String,
        language: AssistantLanguage,
        defaultWeatherCity: String
    ): ActionExecutionResult? {
        val text = LanguageDetector.normalizeDigits(rawText.trim())
        val lower = text.lowercase()

        // 1. Flashlight control
        val mentionsLight = containsAny(lower, "flashlight", "torch", "flash", "टॉर्च", "फ्लॅशलाइट", "फ्लैशलाइट", "लाईट", "लाइट")
        if (mentionsLight) {
            val turnOff = containsAny(lower, "off", "stop", "disable", "बंद", "band")
            val turnOn = containsAny(lower, "on", "start", "enable", "चालू", "chalu", "सुरू", "open")
            if (turnOff || turnOn) {
                val target = !turnOff || (turnOn && lower.indexOf("on") > lower.indexOf("off"))
                val (ok, msg) = deviceControl.setFlashlight(target)
                return ActionExecutionResult(
                    succeeded = ok,
                    spokenReply = localizedTorchReply(ok, target, msg, language),
                    actionTag = "Flashlight"
                )
            }
        }

        // 2. Time & Date
        val asksTime = containsAny(lower, "what time", "current time", "time now", "tell me the time", "वेळ काय", "किती वाजले", "समय क्या", "कितने बजे", "vel kay", "samay kya")
        if (asksTime) {
            val locale = localeFor(language)
            val timeStr = SimpleDateFormat("hh:mm a", locale).format(Date())
            val reply = when (language) {
                AssistantLanguage.MARATHI -> "सध्या $timeStr वाजले आहेत."
                AssistantLanguage.HINDI -> "अभी समय $timeStr है।"
                else -> "It's currently $timeStr."
            }
            return ActionExecutionResult(succeeded = true, spokenReply = reply, actionTag = "Time")
        }

        val asksDate = containsAny(lower, "what date", "today's date", "what day", "date today", "आजची तारीख", "आज कोणता वार", "आज की तारीख", "आज कौन सा दिन", "tarikh")
        if (asksDate) {
            val locale = localeFor(language)
            val dateStr = SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(Date())
            val reply = when (language) {
                AssistantLanguage.MARATHI -> "आज $dateStr आहे."
                AssistantLanguage.HINDI -> "आज $dateStr है।"
                else -> "Today is $dateStr."
            }
            return ActionExecutionResult(succeeded = true, spokenReply = reply, actionTag = "Date")
        }

        // 3. Battery info
        if (containsAny(lower, "battery", "charge level", "charging", "बॅटरी", "बैटरी", "चार्जिंग")) {
            val info = deviceControl.getBatteryInfo()
            return if (info != null) {
                val chargingTextEn = if (info.isCharging) "and charging (${info.chargingSource})" else "and not charging"
                val reply = when (language) {
                    AssistantLanguage.MARATHI -> "तुमची बॅटरी ${info.levelPercent}% आहे, ${if (info.isCharging) "चार्जिंग सुरू आहे" else "चार्जिंग बंद आहे"}, तापमान ${info.temperatureC}°C आहे."
                    AssistantLanguage.HINDI -> "आपकी बैटरी ${info.levelPercent}% है, ${if (info.isCharging) "चार्जिंग चालू है" else "चार्जिंग बंद है"}, तापमान ${info.temperatureC}°C है।"
                    else -> "Battery is at ${info.levelPercent}% $chargingTextEn. Temperature is ${info.temperatureC}°C and health is ${info.health}."
                }
                ActionExecutionResult(
                    succeeded = true,
                    spokenReply = reply,
                    actionTag = "Battery",
                    batteryInfo = info
                )
            } else {
                ActionExecutionResult(
                    succeeded = false,
                    spokenReply = "Couldn't read battery status on this device.",
                    actionTag = "Battery"
                )
            }
        }

        // 4. Weather info (real Open-Meteo API)
        if (containsAny(lower, "weather", "temperature", "forecast", "हवामान", "मौसम", "havaman", "hawaaman", "mausam")) {
            val extractedCity = extractCity(text) ?: defaultWeatherCity
            val result = weatherRepository.fetchWeatherByCity(extractedCity)
            return result.fold(
                onSuccess = { w ->
                    val temp = w.temperatureC.toInt()
                    val reply = when (language) {
                        AssistantLanguage.MARATHI -> "${w.cityName} चे सध्याचे हवामान ${temp}°C आणि ${w.condition} आहे. आर्द्रता ${w.humidityPercent}% आहे."
                        AssistantLanguage.HINDI -> "${w.cityName} में अभी तापमान ${temp}°C और मौसम ${w.condition} है। नमी ${w.humidityPercent}% है।"
                        else -> "Currently in ${w.cityName}, it's ${temp}°C with ${w.condition.lowercase()}. Humidity is ${w.humidityPercent}% and wind is ${w.windKmh.toInt()} km/h."
                    }
                    ActionExecutionResult(
                        succeeded = true,
                        spokenReply = reply,
                        actionTag = "Weather",
                        weatherInfo = w
                    )
                },
                onFailure = { e ->
                    ActionExecutionResult(
                        succeeded = false,
                        spokenReply = "Could not fetch live weather for $extractedCity: ${e.localizedMessage ?: "check internet connection"}.",
                        actionTag = "Weather"
                    )
                }
            )
        }

        // 5. Volume controls
        if (containsAny(lower, "volume", "आवाज", "वॉल्यूम", "sound level")) {
            val pctMatch = Regex("(\\d{1,3})\\s*%?").find(lower)
            val result = when {
                pctMatch != null -> {
                    val pct = pctMatch.groupValues[1].toInt().coerceIn(0, 100)
                    deviceControl.setMediaVolumeFraction(pct / 100f)
                }
                containsAny(lower, "mute", "zero", "silent", "म्यूट", "बंद") ->
                    deviceControl.setMediaVolumeFraction(0f)
                containsAny(lower, "max", "full", "hundred", "पूर्ण", "फुल") ->
                    deviceControl.setMediaVolumeFraction(1f)
                containsAny(lower, "up", "increase", "raise", "louder", "वाढव", "बढ़ाओ", "जास्त") ->
                    deviceControl.adjustVolumeStep(true)
                containsAny(lower, "down", "decrease", "lower", "quieter", "कमी", "कम करो") ->
                    deviceControl.adjustVolumeStep(false)
                else -> {
                    val pct = (deviceControl.getMediaVolumeFraction() * 100).toInt()
                    true to "Media volume is currently at $pct%."
                }
            }
            return ActionExecutionResult(
                succeeded = result.first,
                spokenReply = result.second,
                actionTag = "Volume"
            )
        }

        // 6. Phone Call (always asks confirmation before dialing!)
        if (containsAny(lower, "call ", "phone ", "dial ", "कॉल करा", "फोन करा", "कॉल करो")) {
            val digits = Regex("\\+?[0-9][0-9\\s-]{5,}").find(text)?.value?.trim()
            if (!digits.isNullOrBlank()) {
                val reply = when (language) {
                    AssistantLanguage.MARATHI -> "$digits वर कॉल करायचा आहे का? कृपया पुष्टी करा."
                    AssistantLanguage.HINDI -> "क्या मैं $digits पर कॉल करूँ? कृपया पुष्टि करें।"
                    else -> "Please confirm if you'd like me to call $digits."
                }
                return ActionExecutionResult(
                    succeeded = true,
                    spokenReply = reply,
                    actionTag = "Call Confirmation",
                    pendingConfirmation = PendingSensitiveAction.PhoneCall(digits, digits)
                )
            }
        }

        // 7. SMS (always asks confirmation before sending!)
        if (lower.startsWith("sms ") || lower.startsWith("text ") || lower.contains("send sms") || lower.contains("send message") || lower.contains("संदेश पाठव") || lower.contains("मैसेज भेजो")) {
            val numberMatch = Regex("\\+?[0-9][0-9\\s-]{5,}").find(text)
            val number = numberMatch?.value?.trim()
            if (!number.isNullOrBlank()) {
                val msgBody = text.substringAfter(number).trim()
                    .removePrefix("saying").removePrefix("message").removePrefix(":").trim()
                    .ifBlank { "Hi!" }
                val reply = when (language) {
                    AssistantLanguage.MARATHI -> "$number ला \"$msgBody\" हा संदेश पाठवायचा का? कृपया पुष्टी करा."
                    AssistantLanguage.HINDI -> "क्या मैं $number को \"$msgBody\" संदेश भेज दूँ? कृपया पुष्टि करें।"
                    else -> "Ready to send SMS to $number: \"$msgBody\". Please confirm."
                }
                return ActionExecutionResult(
                    succeeded = true,
                    spokenReply = reply,
                    actionTag = "SMS Confirmation",
                    pendingConfirmation = PendingSensitiveAction.SendSms(number, msgBody)
                )
            }
        }

        // 8. Alarm & Timer
        if (containsAny(lower, "alarm", "अलार्म", "गजर")) {
            val timeMatch = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?").find(lower)
            if (timeMatch != null) {
                var hour = timeMatch.groupValues[1].toIntOrNull() ?: 7
                val min = timeMatch.groupValues[2].toIntOrNull() ?: 0
                val ampm = timeMatch.groupValues[3]
                if (ampm.startsWith("p") && hour < 12) hour += 12
                if (ampm.startsWith("a") && hour == 12) hour = 0
                val (ok, msg) = deviceControl.setSystemAlarm(hour, min, "AIYARA Alarm")
                return ActionExecutionResult(succeeded = ok, spokenReply = msg, actionTag = "Alarm")
            }
        }

        if (containsAny(lower, "timer", "टायमर", "टाइमर")) {
            val match = Regex("(\\d+)\\s*(second|sec|minute|min|hour|hr)").find(lower)
            val amount = match?.groupValues?.get(1)?.toIntOrNull() ?: 60
            val unit = match?.groupValues?.get(2).orEmpty()
            val seconds = when {
                unit.startsWith("hour") || unit.startsWith("hr") -> amount * 3600
                unit.startsWith("min") -> amount * 60
                else -> amount
            }
            val (ok, msg) = deviceControl.setSystemTimer(seconds, "AIYARA Timer")
            return ActionExecutionResult(succeeded = ok, spokenReply = msg, actionTag = "Timer")
        }

        // 9. Reminder (local Room + AlarmManager notification)
        if (containsAny(lower, "remind me", "reminder", "स्मरणपत्र", "आठवण", "याद दिलाओ")) {
            val minsMatch = Regex("in\\s+(\\d+)\\s*(min|minute|minutes|hour|hours|hr)").find(lower)
            val delayMillis = if (minsMatch != null) {
                val n = minsMatch.groupValues[1].toLongOrNull() ?: 10L
                val isHour = minsMatch.groupValues[2].startsWith("h")
                if (isHour) n * 3_600_000L else n * 60_000L
            } else {
                15 * 60_000L
            }
            val title = text
                .replace(Regex("(?i)(remind me to|remind me|set a reminder to|set reminder|reminder|in \\d+ \\w+|स्मरणपत्र|याद दिलाओ|आठवण करून दे)"), "")
                .trim()
                .ifBlank { "AIYARA Reminder" }
            val triggerAt = System.currentTimeMillis() + delayMillis
            val ok = onAddReminder(title, triggerAt)
            val minsLabel = delayMillis / 60_000L
            val reply = if (ok) {
                when (language) {
                    AssistantLanguage.MARATHI -> "\"$title\" चे स्मरणपत्र $minsLabel मिनिटांसाठी सेव्ह केले."
                    AssistantLanguage.HINDI -> "\"$title\" का रिमाइंडर $minsLabel मिनट के लिए सेट कर दिया।"
                    else -> "Reminder saved: \"$title\" in $minsLabel minutes."
                }
            } else {
                "Could not schedule that reminder."
            }
            return ActionExecutionResult(succeeded = ok, spokenReply = reply, actionTag = "Reminder")
        }

        // 10. Settings & System Screens
        if (containsAny(lower, "wi-fi", "wifi", "internet settings", "वायफाय", "वाईफाई")) {
            val (ok, msg) = deviceControl.openSettingsScreen("wifi")
            return ActionExecutionResult(ok, msg, "Wi-Fi")
        }
        if (containsAny(lower, "bluetooth", "ब्लूटूथ")) {
            val (ok, msg) = deviceControl.openSettingsScreen("bluetooth")
            return ActionExecutionResult(ok, msg, "Bluetooth")
        }
        if (containsAny(lower, "camera", "कॅमेरा", "कैमरा")) {
            val (ok, msg) = deviceControl.openSettingsScreen("camera")
            return ActionExecutionResult(ok, msg, "Camera")
        }
        if (containsAny(lower, "notification", "नोटिफिकेशन", "सूचना")) {
            val (ok, msg) = deviceControl.openNotificationsShade()
            return ActionExecutionResult(ok, msg, "Notifications")
        }
        if (containsAny(lower, "app usage", "screen time", "वापर", "उपयोग")) {
            val (ok, msg) = if (deviceControl.hasUsageStatsAccess()) {
                val top = deviceControl.getTodayAppUsage(3)
                if (top.isEmpty()) true to "No foreground app usage data recorded yet today."
                else true to "Top apps today: " + top.joinToString(", ") { "${it.appName} (${it.totalMinutes} min)" }
            } else {
                deviceControl.openSettingsScreen("usage").let { (launched, _) ->
                    launched to "App Usage Access is required. Opened Usage Access settings so you can grant permission."
                }
            }
            return ActionExecutionResult(ok, msg, "App Usage")
        }
        if (containsAny(lower, "brightness", "ब्राईटनेस", "चमक", "प्रखरता")) {
            val (ok, msg) = deviceControl.openSettingsScreen("display")
            return ActionExecutionResult(ok, "Opened Display settings. You can also drag the Brightness slider in the Controls tab.", "Brightness")
        }
        if (containsAny(lower, "settings", "सेटिंग्ज", "सेटिंग्स", "सेटिंग")) {
            val (ok, msg) = deviceControl.openSettingsScreen("general")
            return ActionExecutionResult(ok, msg, "Settings")
        }

        // 11. Web Search
        if (lower.startsWith("search for ") || lower.startsWith("search ") || lower.startsWith("google ") || containsAny(lower, "शोधा", "सर्च करो", "खोजो")) {
            val query = text
                .replace(Regex("(?i)^(search for|search|google|look up)\\s+"), "")
                .replace(Regex("(शोधा|सर्च करो|खोजो)"), "")
                .trim()
            if (query.isNotEmpty()) {
                val (ok, msg) = deviceControl.performWebSearch(query)
                return ActionExecutionResult(ok, msg, "Web Search")
            }
        }

        // 12. Calculator (offline expression parser)
        val calc = MathCalculator.tryExtractAndEvaluate(text)
        if (calc != null) {
            val reply = when (language) {
                AssistantLanguage.MARATHI -> "${calc.expression} चे उत्तर ${calc.valueText} आहे."
                AssistantLanguage.HINDI -> "${calc.expression} का उत्तर ${calc.valueText} है।"
                else -> "${calc.expression} equals ${calc.valueText}."
            }
            return ActionExecutionResult(
                succeeded = true,
                spokenReply = reply,
                actionTag = "Calculator",
                calculatorExpression = calc.expression,
                calculatorValue = calc.valueText
            )
        }

        // 13. Open installed app
        if (lower.startsWith("open ") || lower.startsWith("launch ") || lower.contains("उघड") || lower.contains("खोलो")) {
            val targetApp = text
                .replace(Regex("(?i)^(open|launch|start)\\s+"), "")
                .replace(Regex("(अॅप|ऐप|उघड|उघडा|खोलो|चालू कर)"), "")
                .trim()
            if (targetApp.isNotEmpty()) {
                val (ok, msg) = deviceControl.openAppByNameOrPackage(targetApp)
                return ActionExecutionResult(ok, msg, "Launch App")
            }
        }

        return null
    }

    private fun extractCity(text: String): String? {
        val enMatch = Regex("(?i)\\b(?:in|at|for)\\s+([A-Za-z][A-Za-z\\s]{1,28})").find(text)
        if (enMatch != null) {
            val candidate = enMatch.groupValues[1]
                .replace(Regex("(?i)\\b(today|now|tomorrow|right now|please)\\b"), "")
                .trim()
            if (candidate.isNotBlank()) return candidate
        }
        return null
    }

    private fun localizedTorchReply(ok: Boolean, on: Boolean, fallback: String, lang: AssistantLanguage): String {
        if (!ok) return fallback
        return when (lang) {
            AssistantLanguage.MARATHI -> if (on) "फ्लॅशलाइट चालू केला आहे." else "फ्लॅशलाइट बंद केला आहे."
            AssistantLanguage.HINDI -> if (on) "फ्लैशलाइट चालू कर दिया है।" else "फ्लैशलाइट बंद कर दिया है।"
            else -> if (on) "Flashlight turned on." else "Flashlight turned off."
        }
    }

    private fun localeFor(lang: AssistantLanguage): Locale = when (lang) {
        AssistantLanguage.MARATHI -> Locale("mr", "IN")
        AssistantLanguage.HINDI -> Locale("hi", "IN")
        else -> Locale("en", "IN")
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any { text.contains(it) }
}
