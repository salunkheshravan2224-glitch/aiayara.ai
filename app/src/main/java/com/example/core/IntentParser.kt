package com.example.core

import com.example.data.model.ActionExecutionResult
import com.example.data.model.AssistantLanguage
import com.example.data.model.PendingSensitiveAction
import com.example.data.remote.WeatherRepository
import com.example.service.AiyaraAccessibilityService
import com.example.service.AiyaraNotificationListenerService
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
        val stripped = rawText.trim()
            .replace(Regex("(?i)^(?:hey|hi|hello)?\\s*(?:aiyara|ayara|aiara|अयारा|ऐयारा)[,\\s:]*"), "")
            .trim()
            .ifBlank { rawText.trim() }
        val text = LanguageDetector.normalizeDigits(stripped)
        val lower = text.lowercase()

        // 0. Honest Android power limitations notice
        if (containsAny(lower, "power off", "shut down", "shutdown", "turn off phone", "power on", "reboot", "restart phone", "फोन बंद कर", "फोन बंद करो", "रीस्टार्ट")) {
            val reply = when (language) {
                AssistantLanguage.MARATHI -> "सुरक्षिततेसाठी Android कोणत्याही अॅपला फोन पूर्णपणे बंद किंवा सुरू करण्याची परवानगी देत नाही. मी मात्र स्क्रीन लॉक करू शकते (\"फोन लॉक कर\")."
                AssistantLanguage.HINDI -> "सुरक्षा कारणों से Android किसी भी ऐप को फोन पूरी तरह बंद या चालू करने की अनुमति नहीं देता। हालांकि मैं स्क्रीन लॉक कर सकती हूँ (\"फोन लॉक करो\")।"
                else -> "For security, Android doesn't allow apps to fully power off, restart, or power on your phone. I can lock your screen instead when Accessibility is enabled — just say \"Lock phone\"."
            }
            return ActionExecutionResult(succeeded = false, spokenReply = reply, actionTag = "Android Limit")
        }

        // 0b. Hands-free Accessibility navigation & screen automation
        val acc = AiyaraAccessibilityService.instance
        if (containsAny(lower, "scroll down", "swipe down", "खाली स्क्रोल", "नीचे स्क्रोल", "scroll niche")) {
            return if (acc != null) {
                val ok = acc.performScroll(true)
                ActionExecutionResult(ok, if (ok) "Scrolled down." else "Nothing scrollable on screen.", "Accessibility")
            } else {
                deviceControl.openSettingsScreen("accessibility")
                ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings to scroll hands-free.", "Accessibility")
            }
        }
        if (containsAny(lower, "scroll up", "swipe up", "वर स्क्रोल", "ऊपर स्क्रोल", "scroll upar")) {
            return if (acc != null) {
                val ok = acc.performScroll(false)
                ActionExecutionResult(ok, if (ok) "Scrolled up." else "Nothing scrollable on screen.", "Accessibility")
            } else {
                deviceControl.openSettingsScreen("accessibility")
                ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings to scroll hands-free.", "Accessibility")
            }
        }
        if (lower == "back" || containsAny(lower, "go back", "previous screen", "मागे जा", "पीछे जाओ", "mage ja", "piche jao")) {
            return if (acc != null) {
                val ok = acc.performBack()
                ActionExecutionResult(ok, if (ok) "Went back." else "Couldn't go back right now.", "Accessibility")
            } else {
                deviceControl.openSettingsScreen("accessibility")
                ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings to navigate back.", "Accessibility")
            }
        }
        if (containsAny(lower, "go home", "home screen", "return home", "होम स्क्रीन", "घरी जा")) {
            return if (acc != null) {
                val ok = acc.performHome()
                ActionExecutionResult(ok, if (ok) "Returned to home screen." else "Couldn't go home.", "Accessibility")
            } else {
                deviceControl.openSettingsScreen("accessibility")
                ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings to return home.", "Accessibility")
            }
        }
        if (containsAny(lower, "recent apps", "open recents", "show recents", "अलीकडचे अॅप्स")) {
            return if (acc != null) {
                val ok = acc.performRecents()
                ActionExecutionResult(ok, if (ok) "Opened recent apps." else "Couldn't open recents.", "Accessibility")
            } else {
                deviceControl.openSettingsScreen("accessibility")
                ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings first.", "Accessibility")
            }
        }
        if (containsAny(lower, "lock phone", "lock screen", "lock the phone", "फोन लॉक कर", "फोन लॉक करो", "स्क्रीन लॉक")) {
            return if (acc != null) {
                val (ok, msg) = acc.performLockScreen()
                ActionExecutionResult(ok, msg, "Lock Screen")
            } else {
                deviceControl.openSettingsScreen("accessibility")
                ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings to lock the screen.", "Lock Screen")
            }
        }
        if (lower.startsWith("type ") || lower.startsWith("write ") || lower.contains("टाइप करा") || lower.contains("टाइप करो")) {
            val payload = text
                .replace(Regex("(?i)^(type|write)\\s+"), "")
                .replace(Regex("(टाइप करा|टाइप करो)"), "")
                .trim()
            if (payload.isNotEmpty()) {
                return if (acc != null) {
                    val ok = acc.typeTextIntoFocused(payload)
                    ActionExecutionResult(
                        ok,
                        if (ok) "Typed: \"$payload\"" else "No editable text box is currently focused on screen.",
                        "Type Text"
                    )
                } else {
                    deviceControl.openSettingsScreen("accessibility")
                    ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings to type hands-free.", "Type Text")
                }
            }
        }
        if (lower.contains("send this message") || lower == "send it" || lower.contains("हा संदेश पाठव") || lower.contains("यह मैसेज भेजो")) {
            return ActionExecutionResult(
                succeeded = true,
                spokenReply = when (language) {
                    AssistantLanguage.MARATHI -> "सध्या स्क्रीनवर असलेला संदेश पाठवायचा का? कृपया पुष्टी करा."
                    AssistantLanguage.HINDI -> "क्या स्क्रीन पर लिखा संदेश भेज दूँ? कृपया पुष्टि करें।"
                    else -> "Please confirm before I tap the Send button."
                },
                actionTag = "Send Confirmation",
                pendingConfirmation = PendingSensitiveAction.AccessibilitySend("Tap Send button in the active messaging app.")
            )
        }
        if (lower.startsWith("click ") || lower.startsWith("tap ") || lower.startsWith("press ") || lower.contains("क्लिक कर") || lower.contains("क्लिक करो")) {
            if (containsAny(lower, "this button", "that button", "हे बटण", "यह बटन")) {
                return if (acc != null) {
                    val ok = acc.clickPrimaryButton()
                    ActionExecutionResult(ok, if (ok) "Tapped button." else "Couldn't find a focused button on screen.", "Click")
                } else {
                    deviceControl.openSettingsScreen("accessibility")
                    ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings to tap buttons.", "Click")
                }
            }
            val label = text
                .replace(Regex("(?i)^(click|tap|press)\\s+(on\\s+)?"), "")
                .replace(Regex("(वर\\s+)?(क्लिक कर|क्लिक करो|बटण|बटन)"), "")
                .trim()
            if (label.isNotEmpty()) {
                return if (acc != null) {
                    val ok = acc.clickByText(label)
                    ActionExecutionResult(ok, if (ok) "Tapped \"$label\"." else "Couldn't find \"$label\" on screen.", "Click")
                } else {
                    deviceControl.openSettingsScreen("accessibility")
                    ActionExecutionResult(false, "Enable AIYARA Voice Automation in Accessibility Settings to tap buttons.", "Click")
                }
            }
        }

        // 0c. End Phone Call
        if (containsAny(lower, "end call", "hang up", "cut call", "disconnect call", "कॉल कट कर", "कॉल काटो", "फोन काटो")) {
            val (ok, msg) = deviceControl.endCurrentCall()
            return ActionExecutionResult(ok, msg, "End Call")
        }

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

        // 6. Phone Call (supports phone numbers AND contact names — always confirms!)
        if (containsAny(lower, "call ", "phone ", "dial ", "कॉल करा", "कॉल कर", "फोन करा", "कॉल करो")) {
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
            val contactQuery = text
                .replace(Regex("(?i)^(call|phone|dial)\\s+"), "")
                .replace(Regex("(ला|को)?\\s*(कॉल करा|कॉल कर|फोन करा|कॉल करो)"), "")
                .trim()
            if (contactQuery.isNotBlank()) {
                if (!deviceControl.hasContactsPermission()) {
                    return ActionExecutionResult(
                        succeeded = false,
                        spokenReply = "Please grant Contacts permission in Settings so I can look up \"$contactQuery\".",
                        actionTag = "Contacts"
                    )
                }
                val match = deviceControl.findContactByName(contactQuery)
                return if (match != null) {
                    val reply = when (language) {
                        AssistantLanguage.MARATHI -> "${match.displayName} (${match.phoneNumber}) यांना कॉल करायचा का? कृपया पुष्टी करा."
                        AssistantLanguage.HINDI -> "क्या मैं ${match.displayName} (${match.phoneNumber}) को कॉल करूँ? कृपया पुष्टि करें।"
                        else -> "Call ${match.displayName} (${match.phoneNumber})? Please confirm."
                    }
                    ActionExecutionResult(
                        succeeded = true,
                        spokenReply = reply,
                        actionTag = "Call Confirmation",
                        pendingConfirmation = PendingSensitiveAction.PhoneCall(
                            phoneNumber = match.phoneNumber,
                            displayLabel = "${match.displayName} (${match.phoneNumber})"
                        )
                    )
                } else {
                    ActionExecutionResult(
                        succeeded = false,
                        spokenReply = "I couldn't find a contact named \"$contactQuery\".",
                        actionTag = "Contacts"
                    )
                }
            }
        }

        // 7. WhatsApp & SMS Voice Automation (always asks confirmation!)
        val mentionsWhatsApp = containsAny(lower, "whatsapp", "व्हाट्सअॅप", "व्हाट्सऐप", "व्हॉट्सअॅप", "वॉट्सऐप")
        val wantsMessage = containsAny(lower, "send a message", "send message", "message ", "sms ", "text ", "संदेश पाठव", "मैसेज भेजो")
        if (mentionsWhatsApp && !wantsMessage) {
            val (ok, msg) = deviceControl.openAppByNameOrPackage("WhatsApp")
            return ActionExecutionResult(ok, msg, "WhatsApp")
        }
        if (wantsMessage) {
            val numberMatch = Regex("\\+?[0-9][0-9\\s-]{5,}").find(text)
            val number = numberMatch?.value?.trim()
            if (mentionsWhatsApp || (!lower.contains("sms") && number == null)) {
                // Extract recipient name and message body
                val toMatch = Regex("(?i)(?:to|message)\\s+([A-Za-zअ-ह][A-Za-zअ-ह\\s]{0,24}?)(?:\\s+(?:saying|that|message|:)|$)").find(text)
                val recipientName = toMatch?.groupValues?.get(1)
                    ?.replace(Regex("(?i)\\bon whatsapp\\b"), "")
                    ?.trim()
                    .orEmpty()
                val msgBody = when {
                    text.contains("saying", ignoreCase = true) -> text.substringAfter("saying", "").trim()
                    text.contains(":") -> text.substringAfter(":").trim()
                    else -> ""
                }.ifBlank { "Hello, how are you?" }

                val contact = if (recipientName.isNotBlank() && deviceControl.hasContactsPermission()) {
                    deviceControl.findContactByName(recipientName)
                } else {
                    null
                }
                val targetNumber = number ?: contact?.phoneNumber
                val targetLabel = contact?.displayName ?: recipientName.ifBlank { number ?: "WhatsApp contact" }

                val reply = when (language) {
                    AssistantLanguage.MARATHI -> "$targetLabel यांना WhatsApp वर \"$msgBody\" पाठवायचे का? कृपया पुष्टी करा."
                    AssistantLanguage.HINDI -> "क्या $targetLabel को WhatsApp पर \"$msgBody\" भेज दूँ? कृपया पुष्टि करें।"
                    else -> "Ready to prepare a WhatsApp message to $targetLabel: \"$msgBody\". Please confirm."
                }
                return ActionExecutionResult(
                    succeeded = true,
                    spokenReply = reply,
                    actionTag = "WhatsApp Confirm",
                    pendingConfirmation = PendingSensitiveAction.WhatsAppMessage(
                        phoneNumber = targetNumber,
                        displayLabel = targetLabel,
                        message = msgBody
                    )
                )
            }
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
        if (containsAny(lower, "take a picture", "take photo", "click photo", "capture photo", "take a photo", "फोटो काढा", "फोटो काढ", "फोटो लो", "सेल्फी")) {
            if (lower.contains("selfie") || lower.contains("सेल्फी")) {
                val (ok, msg) = deviceControl.openCameraWithLens(front = true)
                return ActionExecutionResult(ok, msg, "Camera")
            }
            if (acc != null && acc.triggerCameraShutter()) {
                return ActionExecutionResult(true, "Picture captured!", "Camera")
            }
            val (ok, _) = deviceControl.openCameraWithLens(front = null)
            return ActionExecutionResult(
                ok,
                if (acc == null) "Opened Camera. Enable Accessibility Automation to tap the shutter button by voice." else "Opened Camera. Say \"Take a picture\" once the camera preview appears.",
                "Camera"
            )
        }
        if (containsAny(lower, "switch camera", "flip camera", "change camera", "front camera", "rear camera", "कॅमेरा बदला", "कैमरा बदलो")) {
            if (acc != null && acc.switchCameraLens()) {
                return ActionExecutionResult(true, "Switched camera lens.", "Camera")
            }
            val wantsFront = containsAny(lower, "front", "selfie", "समोरचा", "फ्रंट")
            val (ok, msg) = deviceControl.openCameraWithLens(front = if (wantsFront) true else null)
            return ActionExecutionResult(ok, msg, "Camera")
        }
        if (containsAny(lower, "camera", "कॅमेरा", "कैमरा")) {
            val (ok, msg) = deviceControl.openCameraWithLens(front = null)
            return ActionExecutionResult(ok, msg, "Camera")
        }
        if (containsAny(lower, "read notification", "read my notification", "any notification", "new notification", "what are my notification", "माझे नोटिफिकेशन वाच", "नोटिफिकेशन वाच", "मेरी नोटिफिकेशन पढ़ो", "नोटिफिकेशन पढ़ो")) {
            val notifs = AiyaraNotificationListenerService.recentNotifications.value
            val enabled = AiyaraNotificationListenerService.isConnected.value
            return if (!enabled) {
                deviceControl.openSettingsScreen("notification_listener")
                val reply = when (language) {
                    AssistantLanguage.MARATHI -> "नोटिफिकेशन वाचण्यासाठी कृपया Android सेटिंग्जमध्ये AIYARA Notification Reader ला परवानगी द्या."
                    AssistantLanguage.HINDI -> "नोटिफिकेशन पढ़ने के लिए कृपया Android सेटिंग्स में AIYARA Notification Reader को अनुमति दें।"
                    else -> "Please enable AIYARA Notification Reader in Notification Access settings so I can read your notifications."
                }
                ActionExecutionResult(false, reply, "Notifications")
            } else if (notifs.isEmpty()) {
                val reply = when (language) {
                    AssistantLanguage.MARATHI -> "सध्या कोणतेही नवीन नोटिफिकेशन नाहीत."
                    AssistantLanguage.HINDI -> "अभी कोई नई नोटिफिकेशन नहीं है।"
                    else -> "You have no active notifications right now."
                }
                ActionExecutionResult(true, reply, "Notifications")
            } else {
                val summary = notifs.take(5).joinToString(". ") { n ->
                    val body = if (n.text.isNotBlank()) ": ${n.text}" else ""
                    "From ${n.appLabel}, ${n.title}$body"
                }
                val reply = when (language) {
                    AssistantLanguage.MARATHI -> "तुमच्याकडे ${notifs.size} नोटिफिकेशन आहेत. $summary"
                    AssistantLanguage.HINDI -> "आपके पास ${notifs.size} नोटिफिकेशन हैं। $summary"
                    else -> "You have ${notifs.size} notification${if (notifs.size == 1) "" else "s"}. $summary"
                }
                ActionExecutionResult(true, reply, "Notifications")
            }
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

        // 11. Explicit browser search only (conversational live news, scores, and search questions
        //     flow directly to Gemini with Google Search grounding for spoken answers + citations)
        if (lower.startsWith("open google and search ") || lower.startsWith("open browser and search ") ||
            lower.startsWith("search in browser ") || lower.startsWith("google in browser ")
        ) {
            val query = text
                .replace(Regex("(?i)^(open google and search|open browser and search|search in browser|google in browser)\\s+(for\\s+)?"), "")
                .trim()
            if (query.isNotEmpty()) {
                val (ok, msg) = deviceControl.performWebSearch(query)
                return ActionExecutionResult(ok, msg, "Browser Search")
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

        // 13. Open installed app (supports English, Hindi, Marathi & Hinglish/Marathish word order)
        val trailingOpenRegex = Regex("(?i)^(.+?)\\s+(?:app\\s+)?(?:open(?:\\s+kar(?:o)?)?|kholo|khol\\s+do|ughad|ughada|chalu\\s+kar(?:o)?)$")
        val trailingMatch = trailingOpenRegex.find(text)
        if (lower.startsWith("open ") || lower.startsWith("launch ") || lower.startsWith("start ") ||
            lower.contains("उघड") || lower.contains("खोलो") || lower.contains("खोलें") || trailingMatch != null
        ) {
            val targetApp = (trailingMatch?.groupValues?.get(1) ?: text)
                .replace(Regex("(?i)^(open|launch|start)\\s+(the\\s+)?"), "")
                .replace(Regex("(अॅप|ऐप|उघड|उघडा|खोलो|खोलें|चालू कर|चालू करो)"), "")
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
