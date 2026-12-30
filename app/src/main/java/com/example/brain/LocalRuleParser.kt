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

        // Time query (word-boundary check so words like timeout/timeline/runtime are not hijacked)
        if (TIME_QUERY_REGEX.containsMatchIn(text) || text.contains("kitne baje")) {
            val now = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            return BrainResult(
                reply = "Abhi $now ho rahe hain.",
                intent = ParsedIntent(action = "get_time", value = now),
                rawIntentJson = """{"action":"get_time","target":"","value":"$now"}""",
                source = "LOCAL_RULE"
            )
        }

        // Date query
        if (text.contains("aaj ki date") || text.contains("aaj kya date") || text.contains("today's date") || text == "date" || text.contains("tarikh")) {
            val today = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            return BrainResult(
                reply = "Aaj $today hai.",
                intent = ParsedIntent(action = "get_date", value = today),
                rawIntentJson = """{"action":"get_date","target":"","value":"$today"}""",
                source = "LOCAL_RULE"
            )
        }

        // Help / capabilities
        if (text == "help" || text.contains("kya kar sakti ho") || text.contains("madad")) {
            return BrainResult(
                reply = "Main Hinglish mein baat kar sakti hu, time aur date bata sakti hu, YouTube/Chrome jaise apps open kar sakti hu, aur Screen Dekho ya YouTube comment reply mein help kar sakti hu.",
                intent = ParsedIntent(action = "help"),
                rawIntentJson = """{"action":"help","target":"","value":""}""",
                source = "LOCAL_RULE"
            )
        }

        // Strictly blocked V1 safety items
        if (isStrictlyBlockedInV1(text)) {
            return BrainResult(
                reply = "Sorry, security ke liye OTP, Aadhaar, PAN, payment ya banking actions V1 me allowed nahi hain.",
                intent = ParsedIntent(action = "blocked_v1", target = text),
                rawIntentJson = """{"action":"blocked_v1","target":"","value":""}""",
                source = "LOCAL_RULE"
            )
        }

        return null
    }

    private fun isStrictlyBlockedInV1(lower: String): Boolean {
        val blocked = listOf("otp", "aadhaar", "aadhar", "pan card", "upi", "payment", "pay kar", "bank balance", "job apply")
        return blocked.any { lower.contains(it) }
    }

    private val TIME_QUERY_REGEX = Regex("\\b(time|samay)\\b")
}
