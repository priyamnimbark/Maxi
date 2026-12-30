package com.example.brain

import com.example.data.ApiConfig
import com.example.data.BrainResult
import com.example.data.ChatMessageEntity
import com.example.data.ChatSender
import com.example.data.ParsedIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Direct Gemini REST API client using the user's API key stored in EncryptedSharedPreferences.
 * Always requests strict JSON output: {"reply": "...", "intent": {"action": "...", "target": "...", "value": "..."}}.
 * Free text is never interpreted as an executable device action.
 */
class GeminiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun chat(
        config: ApiConfig,
        userText: String,
        history: List<ChatMessageEntity>
    ): Result<BrainResult> = withContext(Dispatchers.IO) {
        val apiKey = config.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Gemini API key Settings me save karo pehle.")
            )
        }

        val model = config.geminiModel.trim().ifBlank { ApiConfig.DEFAULT_GEMINI_MODEL }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

        try {
            val contents = JSONArray()
            // Include compact recent history for natural multi-turn Hinglish replies
            for (msg in history.takeLast(8)) {
                val role = if (msg.sender == ChatSender.USER.name) "user" else "model"
                val text = if (role == "model") {
                    JSONObject().put("reply", msg.text).put("intent", JSONObject.NULL).toString()
                } else {
                    msg.text
                }
                contents.put(
                    JSONObject()
                        .put("role", role)
                        .put("parts", JSONArray().put(JSONObject().put("text", text)))
                )
            }
            contents.put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", userText)))
            )

            val payload = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", SYSTEM_INSTRUCTION))
                    )
                )
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.5)
                        .put("maxOutputTokens", 300)
                        .put("responseMimeType", "application/json")
                )

            val request = Request.Builder()
                .url(url)
                .addHeader("x-goog-api-key", apiKey)
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errDetail = parseApiError(rawBody).ifBlank { "HTTP ${response.code}" }
                    return@withContext Result.failure(IllegalStateException("Gemini error: $errDetail"))
                }

                val root = JSONObject(rawBody)
                val candidates = root.optJSONArray("candidates")
                val candidateText = candidates
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text", "")
                    .orEmpty()
                    .trim()

                if (candidateText.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Gemini ne khali jawab diya."))
                }

                val parsedResult = parseStructuredJson(candidateText)
                Result.success(parsedResult)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun testConnection(apiKey: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Gemini API key khali hai."))
        }
        val cleanModel = model.trim().ifBlank { ApiConfig.DEFAULT_GEMINI_MODEL }
        val testConfig = ApiConfig(geminiApiKey = cleanKey, geminiModel = cleanModel)
        chat(
            config = testConfig,
            userText = "Ek short Hinglish greeting bolo.",
            history = emptyList()
        ).map { it.reply }
    }

    /**
     * YouTube Comment War Mode: returns strict JSON with meaning_hinglish, emotion, reply, and reply_language.
     * Reply stays debate-ready, max 35 words, lore/power-scaling focused, ending with a counter-question.
     */
    suspend fun analyzeYoutubeComment(
        config: ApiConfig,
        parentComment: String,
        previousReply: String? = null
    ): Result<YoutubeCommentResult> = withContext(Dispatchers.IO) {
        val cleanComment = parentComment.trim()
        if (cleanComment.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Parent comment khali hai."))
        }

        val prompt = buildString {
            append("Parent YouTube comment:\n")
            append(cleanComment.take(1200))
            if (!previousReply.isNullOrBlank()) {
                append("\n\nPrevious reply already generated (do NOT repeat it, take a fresh debate angle/logic):\n")
                append(previousReply.take(400))
            }
        }

        executeJsonRequest(
            config = config,
            systemInstruction = YOUTUBE_WAR_SYSTEM_INSTRUCTION,
            userPrompt = prompt,
            temperature = if (previousReply.isNullOrBlank()) 0.7 else 0.9,
            maxOutputTokens = 350
        ).mapCatching { rawText ->
            val cleaned = stripCodeFences(rawText)
            val json = JSONObject(cleaned)
            val meaning = json.optString("meaning_hinglish", "").trim()
            val emotion = json.optString("emotion", "neutral").trim().ifBlank { "neutral" }
            val reply = json.optString("reply", "").trim()
            val replyLanguage = json.optString("reply_language", "Hinglish").trim().ifBlank { "Hinglish" }

            if (reply.isEmpty()) {
                throw IllegalStateException("Gemini ne khali reply diya.")
            }

            YoutubeCommentResult(
                meaningHinglish = meaning.ifBlank { "Ye comment debate ya opinion share kar raha hai." },
                emotion = emotion,
                reply = enforceNoMarkdownQuotes(reply),
                replyLanguage = replyLanguage
            )
        }
    }

    /**
     * Dekho Mode (non-YouTube apps): returns a concise Hinglish summary of visible screen text
     * plus a helpful next step without inventing unseen content.
     */
    suspend fun summarizeScreen(
        config: ApiConfig,
        packageName: String,
        visibleText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanText = visibleText.trim().take(4000)
        if (cleanText.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Screen pe readable text nahi mila."))
        }

        val prompt = "App package: $packageName\nVisible screen text:\n$cleanText"

        executeJsonRequest(
            config = config,
            systemInstruction = SCREEN_SUMMARY_SYSTEM_INSTRUCTION,
            userPrompt = prompt,
            temperature = 0.4,
            maxOutputTokens = 260
        ).mapCatching { rawText ->
            val cleaned = stripCodeFences(rawText)
            val summary = try {
                JSONObject(cleaned).optString("summary_hinglish", "").trim()
            } catch (_: Exception) {
                cleaned
            }
            if (summary.isEmpty()) {
                throw IllegalStateException("Gemini ne screen summary khali di.")
            }
            summary.take(360)
        }
    }

    private fun executeJsonRequest(
        config: ApiConfig,
        systemInstruction: String,
        userPrompt: String,
        temperature: Double,
        maxOutputTokens: Int
    ): Result<String> {
        val apiKey = config.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            return Result.failure(
                IllegalStateException("Gemini API key Settings me save karo pehle.")
            )
        }

        val model = config.geminiModel.trim().ifBlank { ApiConfig.DEFAULT_GEMINI_MODEL }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

        return try {
            val contents = JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            )

            val payload = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction))
                    )
                )
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", temperature)
                        .put("maxOutputTokens", maxOutputTokens)
                        .put("responseMimeType", "application/json")
                )

            val request = Request.Builder()
                .url(url)
                .addHeader("x-goog-api-key", apiKey)
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errDetail = parseApiError(rawBody).ifBlank { "HTTP ${response.code}" }
                    return Result.failure(IllegalStateException("Gemini error: $errDetail"))
                }

                val root = JSONObject(rawBody)
                val candidateText = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text", "")
                    .orEmpty()
                    .trim()

                if (candidateText.isEmpty()) {
                    return Result.failure(IllegalStateException("Gemini ne khali jawab diya."))
                }

                Result.success(candidateText)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun stripCodeFences(raw: String): String = raw
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()

    private fun enforceNoMarkdownQuotes(text: String): String = text
        .trim()
        .removeSurrounding("\"")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun parseStructuredJson(raw: String): BrainResult {
        // Strip accidental markdown fences if a model emits them
        val cleaned = stripCodeFences(raw)

        return try {
            val json = JSONObject(cleaned)
            val reply = json.optString("reply", "").trim()
                .ifBlank { "Samajh nahi aaya, ek baar phir bol do?" }

            val intentObj = json.optJSONObject("intent")
            val parsedIntent = if (intentObj != null) {
                val action = intentObj.optString("action", "").trim()
                if (action.isNotEmpty() && !action.equals("none", ignoreCase = true)) {
                    ParsedIntent(
                        action = action,
                        target = intentObj.optString("target", "").trim(),
                        value = intentObj.optString("value", "").trim()
                    )
                } else {
                    null
                }
            } else {
                null
            }

            BrainResult(
                reply = reply,
                intent = parsedIntent,
                rawIntentJson = intentObj?.toString(),
                source = "GEMINI"
            )
        } catch (_: Exception) {
            // Never execute any action from non-JSON text
            BrainResult(
                reply = cleaned.take(240),
                intent = null,
                rawIntentJson = null,
                source = "GEMINI"
            )
        }
    }

    private fun parseApiError(body: String): String {
        return try {
            JSONObject(body).optJSONObject("error")?.optString("message", "").orEmpty()
        } catch (_: Exception) {
            body.take(160)
        }
    }

    companion object {
        private val SYSTEM_INSTRUCTION = """
            You are Maxi, a warm, friendly female personal voice assistant on Android.
            Always respond in short, natural Hinglish (Roman Hindi mixed with simple English). Keep replies concise (1-2 short sentences, voice-friendly, NO emojis).
            Always output ONLY a strict JSON object with this exact shape:
            {"reply":"<short Hinglish text>","intent":{"action":"<action_name_or_none>","target":"<optional>","value":"<optional>"}}
            Rules:
            - For general chat/questions, set intent.action to "none".
            - If user asks for a device action (e.g., volume_up, volume_down, torch_on, torch_off, silent_mode, vibrate_mode, open_app, web_search, youtube_search, youtube_play_index, spotify_play, whatsapp_message, whatsapp_location, phone_call, email_draft, screen_look, open_panel), return that intent JSON AND clearly say in reply if it belongs to Phase 2 or Phase 3 (not enabled yet in Phase 1).
            - Never invent fake completed actions.
            - Refuse OTP reading, Aadhaar/PAN, payments, UPI, banking screenshots, or job applications.
        """.trimIndent()

        private val YOUTUBE_WAR_SYSTEM_INSTRUCTION = """
            You analyze a YouTube comment (often from character VS / anime / comic / movie / gaming debates) and write a sharp debate reply.
            Always output ONLY a strict JSON object with this exact shape:
            {"meaning_hinglish":"...","emotion":"...","reply":"...","reply_language":"..."}
            Rules:
            - meaning_hinglish: 1 short natural Hinglish sentence explaining what the commenter is claiming (voice-friendly, no emojis).
            - emotion: 1-2 words (e.g. confident, sarcastic, angry, curious, fanboy, neutral).
            - reply: debate-ready reply using lore, feats, or power-scaling logic.
            - Always end the reply with a sharp question that provokes a counter-reply.
            - NO abuse, NO insults, NO personal attacks, NO spam words, NO emojis.
            - MAX 35 words strictly.
            - Match the commenter's language: Hinglish comment -> Hinglish reply, English comment -> English reply, Hindi comment -> Hindi/Hinglish reply.
            - reply_language: detected language name (e.g. Hinglish, English, Hindi).
        """.trimIndent()

        private val SCREEN_SUMMARY_SYSTEM_INSTRUCTION = """
            You are Maxi, a warm, concise female personal assistant on Android.
            You read ONLY the visible screen text provided and explain in short Hinglish what is on the screen and what the user can do next.
            Always output ONLY a strict JSON object with this exact shape:
            {"summary_hinglish":"<2-3 short Hinglish sentences>"}
            Rules:
            - Strictly base your summary ONLY on the provided text. Never invent facts, prices, names, or buttons not present.
            - Keep it voice-friendly (2-3 short sentences max), NO emojis.
        """.trimIndent()
    }
}
