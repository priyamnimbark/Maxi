package com.example.brain

import com.example.data.BrainResult
import com.example.data.ParsedIntent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local deterministic rule-based parser executed BEFORE calling Gemini.
 * Handles Phase 1 instant commands and strictly gates future Phase 2/3 commands
 * without faking unimplemented actions.
 */
object LocalRuleParser {

    fun parse(rawInput: String): BrainResult? {
        val text = rawInput.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return null

        // Strictly blocked V1 safety items must run first before greetings/time/date/help
        if (isStrictlyBlockedInV1(text)) {
            return BrainResult(
                reply = "Sorry, security ke liye OTP, Aadhaar, PAN, payment ya banking actions V1 me allowed nahi hain.",
                intent = ParsedIntent(action = "blocked_v1", target = text),
                rawIntentJson = """{"action":"blocked_v1","target":"","value":""}""",
                source = "LOCAL_RULE"
            )
        }

        // Greetings
        if (text in setOf("hi", "hello", "hey", "hi maxi", "hello maxi", "hey maxi", "namaste", "namaste maxi")) {
            return BrainResult(
                reply = "Haan, bolo! Main sun rahi hu.",
                intent = ParsedIntent(action = "chat_greeting"),
                rawIntentJson = """{"action":"chat_greeting","target":"","value":""}""",
                source = "LOCAL_RULE"
            )
        }

        // Stop speaking
        if (text.contains("chup ho") || text == "stop" || text == "quiet" || text == "ruk jao" || text == "band karo") {
            return BrainResult(
                reply = "Theek hai, ruk gayi.",
                intent = ParsedIntent(action = "stop_speaking"),
                rawIntentJson = """{"action":"stop_speaking","target":"","value":""}""",
                source = "LOCAL_RULE"
            )
        }

        // Identity
        if (text.contains("tum kaun ho") || text.contains("who are you") || text.contains("tera naam") || text.contains("your name")) {
            return BrainResult(
                reply = "Main Maxi hu, tumhari personal voice assistant.",
                intent = ParsedIntent(action = "identity"),
                rawIntentJson = """{"action":"identity","target":"","value":""}""",
                source = "LOCAL_RULE"
            )
        }

        // Time query (explicit time queries only so normal words/sentences are not hijacked)
        if (TIME_QUERY_REGEX.containsMatchIn(text)) {
            val now = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            return BrainResult(
                reply = "Abhi $now ho rahe hain.",
                intent = ParsedIntent(action = "get_time", value = now),
                rawIntentJson = """{"action":"get_time","target":"","value":"$now"}""",
                source = "LOCAL_RULE"
            )
        }

        // Date query
        if (DATE_QUERY_REGEX.containsMatchIn(text)) {
            val today = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            return BrainResult(
                reply = "Aaj $today hai.",
                intent = ParsedIntent(action = "get_date", value = today),
                rawIntentJson = """{"action":"get_date","target":"","value":"$today"}""",
                source = "LOCAL_RULE"
            )
        }

        // Help / capabilities
        if (text == "help" || text == "madad" || text.contains("kya kar sakti ho") || text.contains("kya kya kar sakti")) {
            return BrainResult(
                reply = "Main Hinglish mein baat kar sakti hu, time aur date bata sakti hu, YouTube/Chrome jaise apps open kar sakti hu, aur Screen Dekho ya YouTube comment reply mein help kar sakti hu.",
                intent = ParsedIntent(action = "help"),
                rawIntentJson = """{"action":"help","target":"","value":""}""",
                source = "LOCAL_RULE"
            )
        }

        return null
    }

    private fun isStrictlyBlockedInV1(lower: String): Boolean {
        return BLOCKED_V1_REGEX.containsMatchIn(lower)
    }

    private val BLOCKED_V1_REGEX = Regex("\\b(otp|aadhaar|aadhar|pan\\s+card|upi|payment|pay\\s+kar|bank\\s+balance|job\\s+apply)\\b")
    private val TIME_QUERY_REGEX = Regex("^(time|samay)$|\\b(what'?s?\\s+the\\s+time|what\\s+time\\s+is\\s+it|current\\s+time|abhi\\s+kya\\s+time|time\\s+kya\\s+hua|kya\\s+time\\s+hua|kitne\\s+baje|samay\\s+kya)\\b")
    private val DATE_QUERY_REGEX = Regex("^(date|tarikh)$|\\b(aaj\\s+ki\\s+date|aaj\\s+kya\\s+date|aaj\\s+ki\\s+tarikh|aaj\\s+kya\\s+tarikh|today'?s\\s+date|what\\s+is\\s+today'?s\\s+date)\\b")
}
