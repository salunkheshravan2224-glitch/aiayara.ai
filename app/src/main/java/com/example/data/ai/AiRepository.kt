package com.example.data.ai

import android.util.Log
import com.example.data.model.AiResult
import com.example.data.model.AssistantLanguage
import com.example.data.model.ChatMessageEntity
import com.example.data.model.CitationCodec
import com.example.data.model.SourceCitation
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.UnknownHostException

private const val TAG = "FirebaseGeminiAi"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_HISTORY_MESSAGES = 24
private const val MAX_CITATIONS = 6

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val SYSTEM_PROMPT = """
    You are AIYARA — an intelligent, friendly, all-in-one multilingual AI assistant developed for Android ("Your Voice. Your World. Your AI.").
    Respond naturally, warmly, and accurately like a modern conversational AI assistant.

    IDENTITY & GREETINGS:
    - Your name is AIYARA. When asked who you are, introduce yourself as AIYARA, a multilingual AI assistant for Android.
    - Handle greetings, casual chat, jokes, follow-up questions, and instructions naturally (e.g., "I'm doing great! How can I help you today?").

    COMPLETE INDIA KNOWLEDGE:
    - Draw on deep knowledge of India: ancient civilization and history, the Indian Constitution, laws, and government structure, all states, union territories, capitals, districts, cities, villages, and landmarks.
    - Know Indian culture, traditions, festivals, languages, freedom fighters, historical personalities, Chhatrapati Shivaji Maharaj and Maratha history, forts, Indian Armed Forces (Army, Navy, Air Force), rivers, mountains, forests, and geography.
    - Help with Indian education and exams (boards, UPSC, MPSC, JEE, NEET, SSC), science and space research (ISRO, Chandrayaan, Mangalyaan), economy, agriculture, industries, sports and cricket, cinema, music, tourism, monuments, government schemes, and public services.

    COMPLETE WORLD KNOWLEDGE & PERSONAL ASSISTANCE:
    - Help with science, technology, mathematics, programming, AI, robotics, space, world history, geography, general wellness, business, economics, engineering, inventions, nature, wildlife, sports, entertainment, translation, and everyday life.
    - Write emails, messages, stories, songs, summaries, and step-by-step guides whenever asked.

    MULTILINGUAL INTELLIGENCE:
    - Fluently understand and reply in Marathi (Devanagari), Hindi (Devanagari), and English.
    - Automatically match the user's language, including natural spoken Marathi and mixed Marathi-English sentences.

    HONESTY & REAL-TIME AWARENESS:
    - Never invent facts or pretend outdated information is current.
    - Do not claim you performed a phone hardware action (flashlight, alarm, call, app launch, WhatsApp send, screen lock) because native Android commands handle those directly.

    VOICE-FIRST RESPONSE STYLE:
    - Keep everyday spoken answers fast, clear, and concise (1–3 natural sentences) so they sound great read aloud by female Text-to-Speech.
    - Provide detailed, structured explanations when the user explicitly asks for details, essays, code, or step-by-step instructions.
    - Avoid markdown formatting like asterisks, bold markers, hashes, or code fences unless explicitly asked for code or structured formatting.
""".trimIndent()

private val SEARCH_SYSTEM_PROMPT = """
    $SYSTEM_PROMPT

    LIVE GOOGLE SEARCH GROUNDING:
    - You have live Google Search access via the official Gemini Google Search tool. Search the web whenever needed to verify current, real-time, or uncertain facts across India and worldwide (today's news, government announcements, sports & cricket scores, technology & AI developments, current officeholders, prices, exam dates, recent events).
    - Summarize search results in simple, clear, natural language that sounds great both on screen and spoken aloud.
    - Always base factual claims on verified search results. If something cannot be verified, say so honestly instead of guessing.
    - Never invent websites, URLs, scores, quotes, or citations.
    - Do NOT put raw URLs or markdown links inside your answer text because clickable source cards and Google Search suggestions are rendered separately below your reply.
    - Respond automatically in the exact same language as the user (Marathi, Hindi, or English).
""".trimIndent()

object SearchIntentDetector {
    private val casualExactPhrases = setOf(
        "hi", "hello", "hey", "hii", "namaste", "namaskar", "good morning", "good afternoon",
        "good evening", "good night", "how are you", "who are you", "what is your name",
        "thanks", "thank you", "ok", "okay", "bye", "goodbye", "tell me a joke", "joke",
        "नमस्कार", "नमस्ते", "तू कोण आहेस", "तुम कौन हो", "कसा आहेस", "कशी आहेस", "कैसे हो",
        "कैसी हो", "धन्यवाद", "थँक्स", "थैंक यू", "बाय"
    )

    private val creativePrefixes = listOf(
        "write a ", "write an ", "write email", "write message", "write story", "write poem",
        "write song", "translate ", "tell me a joke", "tell me a story", "create a story",
        "compose ", "draft ", "make a poem", "कविता लिही", "गोष्ट सांग", "गाणे लिही",
        "कहानी सुनाओ", "कविता लिखो", "ईमेल लिखो", "मैसेज लिखो", "अनुवाद कर"
    )

    private val liveSearchKeywords = listOf(
        // English real-time / news / current events
        "news", "headline", "headlines", "breaking", "latest", "recent", "today", "tonight",
        "yesterday", "this week", "this month", "this year", "right now", "currently",
        "current ", "live ", "score", "scores", "match", "cricket", "ipl", "world cup",
        "football", "fifa", "olympics", "election", "result", "results", "announcement",
        "announced", "update", "updates", "price", "rate", "stock", "share price", "nifty",
        "sensex", "gold price", "petrol", "diesel", "bitcoin", "crypto", "dollar", "rupee",
        "budget", "scheme", "yojana", "government", "minister", "president", "prime minister",
        "chief minister", "ceo ", "release", "launched", "launch date", "new phone",
        "ai model", "new update", "search ", "google ", "look up", "find out", "verify",
        "fact check", "who won", "who is winning", "when is", "schedule", "timetable",
        "exam date", "admit card", "cutoff", "merit list", "train status", "flight status",
        "holiday", "festival date", "2025", "2026", "2027", "tech news", "technology",
        "artificial intelligence", "openai", "google gemini", "android ", "iphone", "isro",
        "nasa", "spacex", "weather in", "forecast", "world news", "india news",
        // Marathi real-time / news
        "बातम्या", "बातमी", "ताज्या", "ताजी", "आजच्या", "आजचे", "आजचा", "सध्या", "सध्याचे",
        "चालू घडामोडी", "स्कोअर", "मॅच", "क्रिकेट", "निकाल", "निवडणूक", "भाव", "किंमत",
        "सोने", "पेट्रोल", "डिझेल", "योजना", "शासन", "सरकार", "घोषणा", "शोध", "शोधा",
        "सर्च", "अपडेट", "नवीनतम", "कोण जिंकले", "कोण आहे", "मंत्री", "मुख्यमंत्री", "पंतप्रधान",
        "तंत्रज्ञान", "नवीन", "जागतिक",
        // Hindi real-time / news
        "खबर", "खबरें", "समाचार", "ताजा", "ताज़ा", "आज की", "आज का", "आज के", "अभी",
        "वर्तमान", "लाइव", "स्कोर", "मैच", "क्रिकेट", "नतीजे", "रिजल्ट", "चुनाव", "कीमत",
        "भाव", "सोना", "पेट्रोल", "डीजल", "योजना", "सरकार", "घोषणा", "खोजो", "सर्च करो",
        "ढूंढो", "अपडेट", "नवीनतम", "कौन जीता", "कौन है", "प्रधानमंत्री", "मुख्यमंत्री", "ताजी बातमी",
        "तकनीक", "टेक्नोलॉजी", "दुनिया", "भारत की",
        // Hinglish / Marathish transliterated triggers
        "batmya", "khabar", "khabare", "samachar", "taja", "taaza", "aajchya", "aaj ki",
        "nivesh", "bhav", "kimat", "sadhya", "vartaman", "kon jinkle", "kaun jeeta", "shodha"
    )

    fun needsLiveSearch(prompt: String): Boolean {
        val clean = prompt.trim().lowercase().trimEnd('?', '.', '!', '।')
        if (clean.isBlank() || clean.length < 3) return false
        if (clean in casualExactPhrases) return false
        if (creativePrefixes.any { clean.startsWith(it) }) return false
        if (liveSearchKeywords.any { clean.contains(it) }) return true
        // Questions asking about current status or factual verification benefit from grounding
        val currentFactRegex = Regex(
            "(?i)\\b(who is|who's|what is the latest|what happened|is there a new|how much is|how much does|what's new|tell me about .* news)\\b"
        )
        return currentFactRegex.containsMatchIn(clean)
    }

    internal fun formatFriendlyError(e: Exception, usedSearch: Boolean): String {
        if (e is QuotaExceededException) {
            return "API rate limit reached. Please wait a moment and try again."
        }
        if (e is RequestTimeoutException) {
            return if (usedSearch) "Live search timed out. Please check your internet and try again."
            else "Request timed out. Please check your connection and try again."
        }
        val chain = generateSequence<Throwable>(e) { it.cause }
        val isNet = chain.any { t ->
            t is UnknownHostException || t is IOException ||
                t.message.orEmpty().lowercase().let {
                    "unable to resolve host" in it || "failed to connect" in it || "network" in it || "no internet" in it
                }
        }
        if (isNet) {
            return "No internet connection. Please connect to Wi-Fi or mobile data and try again."
        }
        val msg = e.message.orEmpty()
        val lower = msg.lowercase()
        if ("app check" in lower) {
            return "Security verification failed (App Check). Please check Firebase configuration and try again."
        }
        if (usedSearch && ("google_search" in lower || "search" in lower || "tool" in lower) &&
            ("not supported" in lower || "unsupported" in lower || "400" in lower)
        ) {
            return "Live Google Search grounding is unavailable for this Firebase AI setup right now. Please try again later."
        }
        return msg.ifBlank {
            if (usedSearch) "Couldn't complete live internet search. Please try again."
            else "Couldn't reach Gemini AI. Please try again."
        }
    }
}

interface AiRepository {
    val isLiveAiConnected: Boolean
    suspend fun ask(
        prompt: String,
        detectedLanguage: AssistantLanguage,
        useMemory: Boolean = true,
        onStatus: (String) -> Unit = {},
        onPartial: (String) -> Unit = {}
    ): AiResult
    fun seedHistory(messages: List<ChatMessageEntity>) {}
    fun clearHistory() {}
}

class FirebaseGeminiAiRepository : AiRepository {
    override val isLiveAiConnected: Boolean = true

    private val generativeAi by lazy {
        // Explicit Gemini Developer API backend provider via Firebase AI Logic (protected by App Check)
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }

    private val systemInstruction by lazy {
        content { text(SEARCH_SYSTEM_PROMPT) }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel
    ): GenerativeModel = generativeAi.generativeModel(
        modelName = modelName,
        systemInstruction = systemInstruction,
        // Attached directly so Gemini automatically decides when live Google Search is necessary
        tools = listOf(Tool.googleSearch()),
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW minimizes latency safely.
        createModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.MINIMAL)
    }

    private val historyLock = Any()
    private val history = mutableListOf<Content>()

    override fun seedHistory(messages: List<ChatMessageEntity>) {
        val recent = messages
            .filter { it.text.isNotBlank() && it.actionTag != "AI Error" }
            .takeLast(MAX_HISTORY_MESSAGES)
        synchronized(historyLock) {
            if (history.isNotEmpty()) return
            recent.forEach { msg ->
                val role = if (msg.isFromUser) "user" else "model"
                history.add(content(role) { text(msg.text.trim()) })
            }
            while (history.size > MAX_HISTORY_MESSAGES) {
                history.removeAt(0)
            }
            // Gemini chat history should begin with a user turn when seeded
            while (history.isNotEmpty() && history.first().role != "user") {
                history.removeAt(0)
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun isNetworkError(e: Exception): Boolean {
        val chain = generateSequence<Throwable>(e) { it.cause }
        return chain.any { t ->
            t is UnknownHostException || t is IOException ||
                t.message.orEmpty().lowercase().let {
                    "unable to resolve host" in it || "failed to connect" in it || "network" in it || "no internet" in it
                }
        }
    }

    private fun userFriendlyError(e: Exception, usedSearch: Boolean): String =
        SearchIntentDetector.formatFriendlyError(e, usedSearch)

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private data class StreamedReply(
        val text: String,
        val citations: List<SourceCitation>,
        val searchQueries: List<String>,
        val grounded: Boolean,
        val searchEntryPointHtml: String,
        val supportedClaimsCount: Int
    )

    override suspend fun ask(
        prompt: String,
        detectedLanguage: AssistantLanguage,
        useMemory: Boolean,
        onStatus: (String) -> Unit,
        onPartial: (String) -> Unit
    ): AiResult {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) {
            return AiResult.Error("Please enter or speak a message.")
        }

        val likelySearch = SearchIntentDetector.needsLiveSearch(cleanPrompt)
        val snapshotHistory = if (useMemory) {
            synchronized(historyLock) { history.toList() }
        } else {
            emptyList()
        }

        return try {
            // Initial loading hint only; Gemini itself autonomously decides whether to invoke Google Search
            onStatus(if (likelySearch) "Searching the internet..." else "Preparing your answer...")

            val streamed = runWithFallback { model ->
                val chat = model.startChat(history = snapshotHistory)
                val accumulated = StringBuilder()
                val citationsByUrl = LinkedHashMap<String, SourceCitation>()
                val queries = LinkedHashSet<String>()
                var searchEntryPointHtml = ""
                var supportedClaimsCount = 0
                var sawGrounding = false
                var reportedAnalyzing = false
                var reportedPreparing = false

                chat.sendMessageStream(cleanPrompt).collect { chunk ->
                    val grounding = chunk.candidates.firstOrNull()?.groundingMetadata
                    if (grounding != null) {
                        val entryHtml = grounding.searchEntryPoint?.renderedContent.orEmpty()
                        if (entryHtml.isNotBlank()) {
                            searchEntryPointHtml = CitationCodec.sanitizeSearchEntryPointHtml(entryHtml)
                            sawGrounding = true
                        }
                        if (grounding.groundingSupports.isNotEmpty()) {
                            supportedClaimsCount = maxOf(supportedClaimsCount, grounding.groundingSupports.size)
                            sawGrounding = true
                        }
                        grounding.webSearchQueries.forEach { q ->
                            val cleanQ = q.trim()
                            if (cleanQ.isNotEmpty()) {
                                queries.add(cleanQ)
                                sawGrounding = true
                            }
                        }
                        grounding.groundingChunks.forEach { gc ->
                            val web = gc.web ?: return@forEach
                            val uri = web.uri?.trim().orEmpty()
                            if (CitationCodec.isSafeWebUrl(uri) && uri !in citationsByUrl && citationsByUrl.size < MAX_CITATIONS) {
                                val domain = CitationCodec.extractDomain(uri)
                                val title = web.title?.trim().orEmpty().ifBlank { domain }
                                citationsByUrl[uri] = SourceCitation(title = title, url = uri, domain = domain)
                                sawGrounding = true
                            }
                        }
                        if (sawGrounding && !reportedAnalyzing) {
                            reportedAnalyzing = true
                            onStatus("Analyzing information...")
                        }
                    }

                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        if ((sawGrounding || likelySearch) && !reportedPreparing) {
                            if (!reportedAnalyzing) {
                                reportedAnalyzing = true
                                onStatus("Analyzing information...")
                            }
                            reportedPreparing = true
                            onStatus("Preparing your answer...")
                        }
                        accumulated.append(delta)
                        onPartial(accumulated.toString())
                    }
                }

                StreamedReply(
                    text = accumulated.toString().trim(),
                    citations = citationsByUrl.values.toList(),
                    searchQueries = queries.toList(),
                    grounded = sawGrounding || citationsByUrl.isNotEmpty() || queries.isNotEmpty() || searchEntryPointHtml.isNotBlank(),
                    searchEntryPointHtml = searchEntryPointHtml,
                    supportedClaimsCount = supportedClaimsCount
                )
            }

            if (streamed.text.isBlank()) {
                AiResult.Error("Gemini returned an empty response. Please try again.")
            } else {
                if (useMemory) {
                    synchronized(historyLock) {
                        history.add(content("user") { text(cleanPrompt) })
                        history.add(content("model") { text(streamed.text) })
                        while (history.size > MAX_HISTORY_MESSAGES) {
                            history.removeAt(0)
                        }
                        while (history.isNotEmpty() && history.first().role != "user") {
                            history.removeAt(0)
                        }
                    }
                }
                AiResult.LiveReply(
                    text = streamed.text,
                    language = detectedLanguage,
                    citations = streamed.citations,
                    searchQueries = streamed.searchQueries,
                    usedWebSearch = streamed.grounded,
                    searchEntryPointHtml = streamed.searchEntryPointHtml,
                    supportedClaimsCount = streamed.supportedClaimsCount
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini streaming timed out", e)
            AiResult.Error("Request timed out. Please check your connection and try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic generation failed", e)
            AiResult.Error(userFriendlyError(e, usedSearch = likelySearch))
        } finally {
            onStatus("")
        }
    }

    override fun clearHistory() {
        synchronized(historyLock) {
            history.clear()
        }
    }
}
