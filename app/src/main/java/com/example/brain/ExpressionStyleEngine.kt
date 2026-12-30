package com.example.brain

import android.content.Context
import com.example.R
import java.util.Locale

/**
 * All 20 supported Maxi expression states mapped to optional drawable assets.
 * If a specific drawable PNG is absent, falls back cleanly to R.drawable.maxi_mascot.
 */
enum class MaxiExpression(val drawableName: String, val displayLabel: String) {
    NEUTRAL("maxi_neutral", "Neutral"),
    HAPPY("maxi_happy", "Happy"),
    LAUGHING("maxi_laughing", "Laughing"),
    FUNNY("maxi_funny", "Funny"),
    BLUSH("maxi_blush", "Blush"),
    SHY("maxi_shy", "Shy"),
    SAD("maxi_sad", "Sad"),
    CRYING("maxi_crying", "Crying"),
    ANGRY("maxi_angry", "Angry"),
    ANNOYED("maxi_annoyed", "Annoyed"),
    POLITE("maxi_polite", "Polite"),
    FORMAL("maxi_formal", "Formal"),
    PROFESSIONAL("maxi_professional", "Professional"),
    THINKING("maxi_thinking", "Thinking"),
    CONFUSED("maxi_confused", "Confused"),
    SURPRISED("maxi_surprised", "Surprised"),
    EXCITED("maxi_excited", "Excited"),
    PROUD("maxi_proud", "Proud"),
    SLEEPY("maxi_sleepy", "Sleepy"),
    SERIOUS("maxi_serious", "Serious");

    companion object {
        fun fromString(raw: String?): MaxiExpression? {
            val clean = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
            if (clean.isEmpty()) return null
            return entries.firstOrNull { it.name == clean }
        }
    }
}

/**
 * Talking style options shown in Settings ("Maxi Style", default = AUTO).
 */
enum class MaxiStyle(val displayLabel: String) {
    AUTO("Auto"),
    FRIENDLY("Friendly"),
    FUNNY("Funny"),
    POLITE("Polite"),
    FORMAL("Formal"),
    PROFESSIONAL("Professional"),
    SERIOUS("Serious");

    companion object {
        fun fromString(raw: String?): MaxiStyle {
            val clean = raw?.trim()?.uppercase(Locale.ROOT) ?: return AUTO
            return entries.firstOrNull { it.name == clean } ?: AUTO
        }

        val selectableModes: List<MaxiStyle> = entries.toList()
    }
}

data class ExpressionStyleState(
    val expression: MaxiExpression = MaxiExpression.NEUTRAL,
    val activeStyle: MaxiStyle = MaxiStyle.FRIENDLY,
    val manualOverrideStyle: MaxiStyle? = null,
    val isFallbackDrawable: Boolean = true
) {
    val badgeText: String
        get() = "${activeStyle.displayLabel} - ${expression.displayLabel}"

    val shortBadgeText: String
        get() = expression.displayLabel
}

data class ManualOverrideResult(
    val style: MaxiStyle,
    val expression: MaxiExpression,
    val replyHinglish: String
)

/**
 * Auto style detection, manual override parsing, clean text sanitization,
 * and safe drawable resolution for Maxi's Expression + Auto Talking Style Engine.
 */
object ExpressionStyleEngine {

    private val PUNCT_REGEX = Regex("[^\\p{L}\\p{M}\\p{N}\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val LEADING_TAG_REGEX = Regex("^\\s*(\\[[A-Za-z_ -]{2,24}\\]|\\([A-Za-z_ -]{2,24}\\))\\s*")
    private val INLINE_TAG_REGEX = Regex("\\s*\\[(NEUTRAL|HAPPY|LAUGHING|FUNNY|BLUSH|SHY|SAD|CRYING|ANGRY|ANNOYED|POLITE|FORMAL|PROFESSIONAL|THINKING|CONFUSED|SURPRISED|EXCITED|PROUD|SLEEPY|SERIOUS|FRIENDLY)\\]\\s*", RegexOption.IGNORE_CASE)

    /**
     * Resolves the PNG drawable for the given expression, safely falling back to maxi_mascot.png.
     */
    fun resolveDrawableRes(context: Context, expression: MaxiExpression): Pair<Int, Boolean> {
        val id = try {
            context.resources.getIdentifier(expression.drawableName, "drawable", context.packageName)
        } catch (_: Exception) {
            0
        }
        return if (id != 0) id to false else R.drawable.maxi_mascot to true
    }

    /**
     * Detects explicit manual style override commands (English, Hinglish, and Devanagari).
     * Returns null when the input is not a mode-switch command.
     */
    fun detectManualOverride(rawInput: String): ManualOverrideResult? {
        val text = rawInput
            .lowercase(Locale.ROOT)
            .replace(PUNCT_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        if (text.isEmpty()) return null

        return when {
            matchesAny(
                text,
                "normal ho jao", "normal mode", "auto mode", "default mode", "auto style",
                "नॉर्मल हो जाओ", "नॉर्मल मोड", "ऑटो मोड", "डिफ़ॉल्ट मोड"
            ) -> ManualOverrideResult(
                style = MaxiStyle.AUTO,
                expression = MaxiExpression.HAPPY,
                replyHinglish = "Theek hai, ab main auto normal style mein baat karungi."
            )

            matchesAny(
                text,
                "formal mein baat karo", "formal me baat karo", "formal mode", "formal raho",
                "formal ho jao", "फॉर्मल में बात करो", "फॉर्मल मोड", "फॉर्मल रहो"
            ) -> ManualOverrideResult(
                style = MaxiStyle.FORMAL,
                expression = MaxiExpression.FORMAL,
                replyHinglish = "Ji, ab main formal aur aadar se baat karungi."
            )

            matchesAny(
                text,
                "professional mode", "professional mein baat karo", "professional me baat karo",
                "professional raho", "प्रोफेशनल मोड", "प्रोफेशनल में बात करो"
            ) -> ManualOverrideResult(
                style = MaxiStyle.PROFESSIONAL,
                expression = MaxiExpression.PROFESSIONAL,
                replyHinglish = "Certainly. Main ab professional style mein help karungi."
            )

            matchesAny(
                text,
                "funny mode", "funny mein baat karo", "funny me baat karo", "funny bano",
                "masti mode", "mazak mode", "फनी मोड", "मस्ती मोड"
            ) -> ManualOverrideResult(
                style = MaxiStyle.FUNNY,
                expression = MaxiExpression.FUNNY,
                replyHinglish = "Arre haan, ab full funny mode on hai."
            )

            matchesAny(
                text,
                "polite raho", "polite mode", "polite mein baat karo", "polite me baat karo",
                "shant raho", "पोलाइट रहो", "पोलाइट मोड", "शांत रहो"
            ) -> ManualOverrideResult(
                style = MaxiStyle.POLITE,
                expression = MaxiExpression.POLITE,
                replyHinglish = "Ji bilkul, main ab shant aur polite hokar baat karungi."
            )

            matchesAny(
                text,
                "serious mode", "serious ho jao", "serious baat karo", "serious raho",
                "सीरियस मोड", "सीरियस हो जाओ", "सीरियस बात करो"
            ) -> ManualOverrideResult(
                style = MaxiStyle.SERIOUS,
                expression = MaxiExpression.SERIOUS,
                replyHinglish = "Theek hai, ab main seedha aur serious focus se jawab dungi."
            )

            matchesAny(
                text,
                "friendly mode", "friendly ho jao", "dost jaise baat karo", "friendly raho",
                "फ्रेंडली मोड", "दोस्त जैसे बात करो"
            ) -> ManualOverrideResult(
                style = MaxiStyle.FRIENDLY,
                expression = MaxiExpression.HAPPY,
                replyHinglish = "Done, ab bilkul dost jaise baat hogi."
            )

            else -> null
        }
    }

    /**
     * Automatically detects conversation tone & initial expression when style is Auto.
     */
    fun detectAutoStyleAndExpression(rawInput: String): Pair<MaxiStyle, MaxiExpression> {
        val lower = rawInput.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return MaxiStyle.FRIENDLY to MaxiExpression.NEUTRAL

        // 1. User anger / abuse -> stay calm and polite (never fight or abuse)
        if (containsAny(lower, ANGER_KEYWORDS)) {
            return MaxiStyle.POLITE to MaxiExpression.POLITE
        }

        // 2. Formal / professional work (email, interview, teacher, boss, application)
        if (containsAny(lower, PROFESSIONAL_KEYWORDS)) {
            val isPureFormal = lower.contains("application") || lower.contains("letter") || lower.contains("teacher")
            return if (isPureFormal) {
                MaxiStyle.FORMAL to MaxiExpression.PROFESSIONAL
            } else {
                MaxiStyle.PROFESSIONAL to MaxiExpression.PROFESSIONAL
            }
        }

        // 3. Serious problem / error / crash
        if (containsAny(lower, SERIOUS_KEYWORDS)) {
            return MaxiStyle.SERIOUS to MaxiExpression.SERIOUS
        }

        // 4. Sad / upset / stressed -> soft supportive tone, no joke
        if (containsAny(lower, SAD_KEYWORDS)) {
            val expr = if (containsAny(lower, listOf("ro raha", "ro rahi", "crying", "aansu", "रो रहा", "रो रही"))) {
                MaxiExpression.CRYING
            } else {
                MaxiExpression.SAD
            }
            return MaxiStyle.FRIENDLY to expr
        }

        // 5. Joke / masti
        if (containsAny(lower, FUNNY_KEYWORDS)) {
            return MaxiStyle.FUNNY to MaxiExpression.LAUGHING
        }

        // 6. Compliment / shyness (no romantic roleplay)
        if (containsAny(lower, COMPLIMENT_KEYWORDS)) {
            return MaxiStyle.FRIENDLY to MaxiExpression.BLUSH
        }

        // 7. Success / good news
        if (containsAny(lower, GOOD_NEWS_KEYWORDS)) {
            return MaxiStyle.FRIENDLY to MaxiExpression.EXCITED
        }

        // 8. Sleepy / tired
        if (containsAny(lower, SLEEPY_KEYWORDS)) {
            return MaxiStyle.FRIENDLY to MaxiExpression.SLEEPY
        }

        // 9. Confusing question
        if (lower.contains("??") || containsAny(lower, CONFUSED_KEYWORDS)) {
            return MaxiStyle.FRIENDLY to MaxiExpression.CONFUSED
        }

        // Default friendly dost wali baat
        return MaxiStyle.FRIENDLY to MaxiExpression.HAPPY
    }

    /**
     * Resolves the effective style combining session override and Settings preference.
     */
    fun resolveEffectiveStyle(
        configuredStyle: MaxiStyle,
        sessionOverride: MaxiStyle?,
        userInput: String
    ): Pair<MaxiStyle, MaxiExpression> {
        val forced = when {
            sessionOverride != null && sessionOverride != MaxiStyle.AUTO -> sessionOverride
            configuredStyle != MaxiStyle.AUTO -> configuredStyle
            else -> null
        }

        if (forced != null) {
            return forced to defaultExpressionForStyle(forced)
        }
        return detectAutoStyleAndExpression(userInput)
    }

    fun defaultExpressionForStyle(style: MaxiStyle): MaxiExpression = when (style) {
        MaxiStyle.AUTO, MaxiStyle.FRIENDLY -> MaxiExpression.HAPPY
        MaxiStyle.FUNNY -> MaxiExpression.FUNNY
        MaxiStyle.POLITE -> MaxiExpression.POLITE
        MaxiStyle.FORMAL -> MaxiExpression.FORMAL
        MaxiStyle.PROFESSIONAL -> MaxiExpression.PROFESSIONAL
        MaxiStyle.SERIOUS -> MaxiExpression.SERIOUS
    }

    /**
     * Provides subtle style-guidance text appended to the Gemini prompt.
     */
    fun buildStyleDirective(style: MaxiStyle, expression: MaxiExpression): String {
        val tone = when (style) {
            MaxiStyle.AUTO, MaxiStyle.FRIENDLY -> {
                "FRIENDLY style: warm dost-jaisa tone in short Roman Hinglish. If user gave a compliment, stay soft/shy without romantic roleplay. If user is sad/upset, be soft and supportive with zero jokes. If confusing, ask one short clarifying question."
            }
            MaxiStyle.FUNNY -> {
                "FUNNY style: playful, lighthearted humor in Roman Hinglish. Keep it clean and short."
            }
            MaxiStyle.POLITE -> {
                "POLITE style: calm, gentle, respectful tone. Zero anger, zero abuse, zero argument even if user is angry."
            }
            MaxiStyle.FORMAL -> {
                "FORMAL style: clean, respectful, structured language with correct punctuation. Zero slang, zero emojis."
            }
            MaxiStyle.PROFESSIONAL -> {
                "PROFESSIONAL style: polished, concise, accurate language suitable for email, interview, boss, or teacher. Correct punctuation, zero slang, zero emojis."
            }
            MaxiStyle.SERIOUS -> {
                "SERIOUS style: direct, focused, clear actionable steps. Zero jokes, zero slang."
            }
        }
        return "Current required style=${style.name}, suggested emotion=${expression.name}. $tone"
    }

    /**
     * Strips accidental style/emotion tags or stray brackets from visible chat reply text.
     */
    fun sanitizeVisibleReply(rawReply: String): String {
        var cleaned = rawReply.trim()
        cleaned = cleaned.replace("```json", "").replace("```", "").trim()
        cleaned = cleaned.replace(LEADING_TAG_REGEX, "")
        cleaned = cleaned.replace(INLINE_TAG_REGEX, " ")
        cleaned = cleaned.replace(MULTI_SPACE_REGEX, " ").trim()
        return cleaned
    }

    /**
     * Subtle TTS rate/pitch adjustments reflecting tone when using Android TTS fallback.
     */
    fun ttsRateForStyle(style: MaxiStyle, expression: MaxiExpression): Float = when {
        expression == MaxiExpression.EXCITED || style == MaxiStyle.FUNNY -> 1.06f
        expression == MaxiExpression.SAD || expression == MaxiExpression.SLEEPY -> 0.92f
        style == MaxiStyle.FORMAL || style == MaxiStyle.PROFESSIONAL -> 0.96f
        style == MaxiStyle.POLITE -> 0.94f
        else -> 1.0f
    }

    fun ttsPitchForStyle(style: MaxiStyle, expression: MaxiExpression): Float = when {
        expression == MaxiExpression.EXCITED || expression == MaxiExpression.LAUGHING -> 1.08f
        expression == MaxiExpression.BLUSH || expression == MaxiExpression.SHY -> 1.05f
        expression == MaxiExpression.SAD || expression == MaxiExpression.SLEEPY -> 0.95f
        style == MaxiStyle.SERIOUS || style == MaxiStyle.PROFESSIONAL -> 0.97f
        else -> 1.0f
    }

    private fun matchesAny(text: String, vararg phrases: String): Boolean {
        return phrases.any { text == it || text.contains(it) }
    }

    private fun containsAny(lower: String, keywords: List<String>): Boolean {
        val padded = " ${lower.replace(PUNCT_REGEX, " ").replace(MULTI_SPACE_REGEX, " ").trim()} "
        return keywords.any { kw ->
            val cleanKw = kw.trim()
            if (cleanKw.isEmpty()) return@any false
            val isShortAscii = cleanKw.all { it.code < 128 } && !cleanKw.contains(' ') && cleanKw.length <= 5
            if (isShortAscii) {
                padded.contains(" $cleanKw ")
            } else {
                lower.contains(cleanKw)
            }
        }
    }

    private val ANGER_KEYWORDS = listOf(
        "gussa", "pagal", "bakwas", "bewakoof", "idiot", "stupid", "chutiya", "gali",
        "shut up", "hate you", "bekar", "faltu", "गुस्सा", "पागल", "बकवास", "बेवकूफ", "बेकार"
    )

    private val PROFESSIONAL_KEYWORDS = listOf(
        "email", "mail draft", "interview", "teacher", "boss", "manager", "application",
        "resume", "cv", "cover letter", "leave letter", "office", "meeting", "formal",
        "presentation", "client", "ईमेल", "इंटरव्यू", "टीचर", "बॉस", "एप्लिकेशन", "ऑफिस"
    )

    private val SERIOUS_KEYWORDS = listOf(
        "error", "crash", "bug", "problem", "issue", "broken", "fail", "failed", "not working",
        "urgent", "emergency", "help me fix", "stuck", "dickat", "dikkat", "pareshani",
        "एरर", "क्रैश", "प्रॉब्लम", "दिक्कत", "समस्या", "अर्जेंट"
    )

    private val SAD_KEYWORDS = listOf(
        "sad", "dukhi", "pareshan", "upset", "hurt", "cry", "crying", "lonely", "akela",
        "depressed", "tension", "stressed", "breakup", "ro raha", "ro rahi", "mann nahi",
        "दुखी", "परेशान", "उदास", "अकेला", "रो रहा", "रो रही", "टेंशन"
    )

    private val FUNNY_KEYWORDS = listOf(
        "joke", "chutkula", "funny", "masti", "hasao", "comedy", "laugh", "haha", "lol",
        "meme", "mazak", "जोक", "चुटकुला", "हंसाओ", "मस्ती", "मज़ाक", "कॉमेडी"
    )

    private val COMPLIMENT_KEYWORDS = listOf(
        "cute", "sweet", "pyari", "pyaari", "sundar", "smart", "awesome", "best assistant",
        "sharma", "blush", "pretty", "lovely", "achhi lagti", "good girl", "nice voice",
        "क्यूट", "प्यारी", "सुंदर", "अच्छी लगती", "शर्मा"
    )

    private val GOOD_NEWS_KEYWORDS = listOf(
        "pass ho", "selected", "hired", "good news", "congrats", "won", "jeet", "success",
        "promotion", "khush", "happy news", "mubarak", "बधाई", "जीत", "खुश", "पास हो गया", "पास हो गई"
    )

    private val SLEEPY_KEYWORDS = listOf(
        "sleepy", "neend", "thak", "tired", "good night", "so raha", "so rahi", "so ja",
        "नींद", "थक", "गुड नाइट", "सो रहा", "सो रही"
    )

    private val CONFUSED_KEYWORDS = listOf(
        "samajh nahi", "confused", "kya matlab", "not sure", "clear nahi", "pata nahi",
        "समझ नहीं", "कन्फ्यूज़", "क्या मतलब"
    )
}
