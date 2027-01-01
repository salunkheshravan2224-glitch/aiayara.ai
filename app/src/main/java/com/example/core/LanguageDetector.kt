package com.example.core

import com.example.data.model.AssistantLanguage

object LanguageDetector {

    private val marathiStrongMarkers = listOf(
        "आहे", "आहेत", "नाही", "माझ", "तुझ", "तुम्ह", "कसे", "कशी", "काय", "कसा",
        "चालू", "बंद", "उघड", "किती", "वेळ", "झाली", "हवामान", "बॅटरी", "सांग",
        "दाखव", "सुरू", "लावा", "करा", "कॉल", "पाठव", "संदेश", "स्मरणपत्र",
        "कॅल्क्युलेटर", "नमस्कार", "आभारी", "मदत", "आज", "तारीख", "मित्र"
    )

    private val hindiStrongMarkers = listOf(
        "है", "हैं", "नहीं", "मेरा", "मेरी", "आप", "कैसे", "कैसी", "क्या", "कैसा",
        "खोलो", "बंद करो", "चालू करो", "कितना", "कितनी", "समय", "मौसम", "बताओ",
        "दिखाओ", "शुरू", "लगाओ", "करो", "भेजो", "संदेश", "नमस्ते", "धन्यवाद",
        "मदद", "तारीख", "वक्त", "बज", "गया", "गयी", "याद दिलाओ"
    )

    private val marathiRomanHints = listOf(
        "ahe", "nahi", "kasa", "kashi", "kay jhali", "vel ", "kiti ", "chalu kar",
        "band kar", "ughad", "sang", "dakhav", "hawaaman", "havaman", "namaskar",
        "majha", "tujha", "krupaya", "dhanyavad", "smaran"
    )

    private val hindiRomanHints = listOf(
        "kya hua", "batao", "kholo", "dikhao", "samay", "mausam", "mera", "namaste",
        "shukriya", "kitna", "yaad dilao", "chalu karo", "band karo", "karo"
    )

    fun detect(text: String, preferred: AssistantLanguage): AssistantLanguage {
        if (preferred != AssistantLanguage.AUTO) {
            // Even when a language is selected, honor explicit Devanagari input if clearly typed/spoken
            val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
            if (!hasDevanagari) return preferred
        }

        val normalized = text.lowercase()
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }

        if (hasDevanagari) {
            // 'ळ' (U+0933) is strongly characteristic of Marathi in everyday speech
            if (text.contains('\u0933')) return AssistantLanguage.MARATHI

            var mrScore = 0
            var hiScore = 0
            for (word in marathiStrongMarkers) {
                if (normalized.contains(word)) mrScore++
            }
            for (word in hindiStrongMarkers) {
                if (normalized.contains(word)) hiScore++
            }
            return when {
                mrScore > hiScore -> AssistantLanguage.MARATHI
                hiScore > mrScore -> AssistantLanguage.HINDI
                preferred == AssistantLanguage.MARATHI -> AssistantLanguage.MARATHI
                else -> AssistantLanguage.HINDI
            }
        }

        val mrRoman = marathiRomanHints.count { normalized.contains(it) }
        val hiRoman = hindiRomanHints.count { normalized.contains(it) }
        return when {
            mrRoman > hiRoman -> AssistantLanguage.MARATHI
            hiRoman > mrRoman -> AssistantLanguage.HINDI
            preferred != AssistantLanguage.AUTO -> preferred
            else -> AssistantLanguage.ENGLISH
        }
    }

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            if (c in '\u0966'..'\u096F') {
                sb.append('0' + (c - '\u0966'))
            } else {
                sb.append(c)
            }
        }
        return sb.toString()
    }
}
