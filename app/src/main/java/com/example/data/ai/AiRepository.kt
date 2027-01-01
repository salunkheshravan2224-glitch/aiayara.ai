package com.example.data.ai

import android.util.Log
import com.example.data.model.AiResult
import com.example.data.model.AssistantLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "FirebaseGeminiAi"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_HISTORY_MESSAGES = 20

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
    You are AIYARA AI — a warm, intelligent, concise voice assistant for Android ("Your Voice. Your World. Your AI.").
    Always reply in the same language as the user's message or the requested language (Marathi in Devanagari, Hindi in Devanagari, or natural English).
    Write in a natural, conversational tone suitable for reading aloud with Text-to-Speech: keep most answers to 1–3 clear sentences unless the user asks for details.
    Avoid markdown formatting like asterisks, bold markers, bullet symbols, or code fences unless explicitly asked.
    Do not claim you performed a phone hardware action (like toggling flashlight, placing a call, or setting an alarm) because native commands handle those directly.
""".trimIndent()

interface AiRepository {
    val isLiveAiConnected: Boolean
    suspend fun ask(
        prompt: String,
        detectedLanguage: AssistantLanguage,
        onPartial: (String) -> Unit = {}
    ): AiResult
    fun clearHistory() {}
}

class FirebaseGeminiAiRepository : AiRepository {
    override val isLiveAiConnected: Boolean = true

    private val sharedSystemInstruction by lazy {
        content { text(SYSTEM_PROMPT) }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = sharedSystemInstruction,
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

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) hit transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    override suspend fun ask(
        prompt: String,
        detectedLanguage: AssistantLanguage,
        onPartial: (String) -> Unit
    ): AiResult {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) {
            return AiResult.Error("Please enter or speak a message.")
        }

        val snapshotHistory = synchronized(historyLock) { history.toList() }

        return try {
            val replyText = runWithFallback { model ->
                val chat = model.startChat(history = snapshotHistory)
                val accumulated = StringBuilder()
                chat.sendMessageStream(cleanPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onPartial(accumulated.toString())
                    }
                }
                accumulated.toString().trim()
            }

            if (replyText.isBlank()) {
                AiResult.Error("Gemini returned an empty response. Please try again.")
            } else {
                synchronized(historyLock) {
                    history.add(content("user") { text(cleanPrompt) })
                    history.add(content("model") { text(replyText) })
                    while (history.size > MAX_HISTORY_MESSAGES) {
                        history.removeAt(0)
                    }
                }
                AiResult.LiveReply(text = replyText, language = detectedLanguage)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini streaming timed out after fallback attempt", e)
            AiResult.Error("Request timed out. Please check your connection and try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic generation failed", e)
            AiResult.Error(e.localizedMessage ?: "Couldn't reach Gemini AI. Please try again.")
        }
    }

    override fun clearHistory() {
        synchronized(historyLock) {
            history.clear()
        }
    }
}
