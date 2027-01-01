package com.example.data.ai

import com.example.data.model.AiResult
import com.example.data.model.AssistantLanguage
import kotlinx.coroutines.delay

/**
 * Abstraction layer for open-ended AI conversations and general knowledge queries.
 * Firebase AI Logic (Gemini) was declined during project setup, so the active
 * implementation is [LocalPlaceholderAiRepository], which returns clearly labeled
 * sample replies without calling external LLM endpoints or embedding API keys.
 */
interface AiRepository {
    val isLiveAiConnected: Boolean
    suspend fun ask(prompt: String, detectedLanguage: AssistantLanguage): AiResult
}

class LocalPlaceholderAiRepository : AiRepository {
    override val isLiveAiConnected: Boolean = false

    override suspend fun ask(prompt: String, detectedLanguage: AssistantLanguage): AiResult {
        delay(550)
        val clean = prompt.trim().lowercase()
        val reply = when (detectedLanguage) {
            AssistantLanguage.MARATHI -> buildMarathiSampleReply(clean)
            AssistantLanguage.HINDI -> buildHindiSampleReply(clean)
            else -> buildEnglishSampleReply(clean)
        }
        return AiResult.PlaceholderReply(text = reply, language = detectedLanguage)
    }

    private fun buildMarathiSampleReply(q: String): String {
        val body = when {
            q.contains("नमस्कार") || q.contains("हॅलो") || q.contains("हाय") || q.contains("hello") ->
                "नमस्कार! मी अयारा एआय आहे. तुमचा आवाज, तुमचे जग, तुमचे एआय. आज मी तुम्हाला कशी मदत करू शकते?"
            q.contains("कोण") || q.contains("नाव") ->
                "मी अयारा एआय आहे — मराठी, हिंदी आणि इंग्रजी समजणारी तुमची व्हॉइस असिस्टंट."
            q.contains("मदत") ->
                "तुम्ही मला 'टॉर्च चालू कर', 'बॅटरी किती आहे', 'पुणे हवामान', 'वेळ काय झाली', '25 गुणिले 8', किंवा 'कॅमेरा उघड' असे सांगू शकता."
            q.contains("आभारी") || q.contains("धन्यवाद") ->
                "तुमचे स्वागत आहे! आणखी काही मदत हवी असल्यास नक्की सांगा."
            else ->
                "हा एक नमुना प्रतिसाद आहे. तुमच्या \"$q\" या प्रश्नासाठी थेट एआय उत्तरे मिळवण्यासाठी कृपया Firebase AI Logic सुरू करा. दरम्यान, तुम्ही हवामान, बॅटरी, कॅल्क्युलेटर, अलार्म आणि फोन कंट्रोल्स थेट वापरू शकता."
        }
        return "[Sample AI Reply] $body"
    }

    private fun buildHindiSampleReply(q: String): String {
        val body = when {
            q.contains("नमस्ते") || q.contains("हेलो") || q.contains("हाय") || q.contains("hello") ->
                "नमस्ते! मैं अयारा एआई हूँ। आपकी आवाज़, आपकी दुनिया, आपका एआई। आज मैं आपकी क्या मदद कर सकती हूँ?"
            q.contains("कौन") || q.contains("नाम") ->
                "मैं अयारा एआई हूँ — मराठी, हिंदी और अंग्रेज़ी समझने वाली आपकी स्मार्ट वॉइस असिस्टंट।"
            q.contains("मदद") ->
                "आप कह सकते हैं: 'टॉर्च चालू करो', 'बैटरी कितनी है', 'मौसम बताओ', 'समय क्या हुआ', '45 गुना 12', या 'कैमरा खोलो'।"
            q.contains("धन्यवाद") || q.contains("शुक्रिया") ->
                "आपका स्वागत है! जब भी मदद चाहिए, बस कहिए।"
            else ->
                "यह एक सैंपल उत्तर है। \"$q\" जैसे सवालों के लाइव एआई जवाब पाने के लिए Firebase AI Logic सक्षम करें। फ़िलहाल आप मौसम, बैटरी, कैलकुलेटर, अलार्म और फोन कंट्रोल सीधे इस्तेमाल कर सकते हैं।"
        }
        return "[Sample AI Reply] $body"
    }

    private fun buildEnglishSampleReply(q: String): String {
        val body = when {
            q.contains("hello") || q.contains("hi") || q.contains("hey") ->
                "Hello! I'm AIYARA AI — Your Voice. Your World. Your AI. Ask me to check weather, battery, calculate math, set alarms, or control your phone."
            q.contains("who are you") || q.contains("your name") ->
                "I'm AIYARA AI, your multilingual Android voice assistant supporting Marathi, Hindi, and English."
            q.contains("help") || q.contains("what can you do") ->
                "Try saying: \"Turn on flashlight\", \"Battery status\", \"Weather in Mumbai\", \"Calculate 128 * 4\", \"Set alarm for 7:30\", \"Open Settings\", or \"Remind me to drink water in 15 minutes\"."
            q.contains("thank") ->
                "You're welcome! I'm right here whenever you need me."
            q.contains("joke") ->
                "Why did the smartphone need glasses? Because it lost all its contacts!"
            else ->
                "Live Gemini AI replies require Firebase AI Logic (declined during setup). Your prompt was received, and all native features — voice recognition, speech, phone controls, calculator, alarms, battery, and live weather — work right now."
        }
        return "[Sample AI Reply] $body"
    }
}
