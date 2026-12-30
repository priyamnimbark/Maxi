package com.example.brain

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

data class AppLaunchResult(
    val launched: Boolean,
    val displayName: String,
    val packageName: String? = null,
    val replyText: String
)

data class AppDryRunResult(
    val command: String,
    val expectedDisplayName: String,
    val extractedQuery: String?,
    val resolvedKnownApp: String?,
    val installedPackage: String?,
    val parserMatched: Boolean,
    val appInstalled: Boolean
)

/**
 * Common command handler for opening installed apps via Hindi/Hinglish/English commands.
 * Queries launcher apps dynamically with ACTION_MAIN + CATEGORY_LAUNCHER (no QUERY_ALL_PACKAGES).
 */
object AppLauncher {

    private data class KnownApp(
        val displayName: String,
        val aliases: List<String>
    )

    private data class LauncherEntry(
        val label: String,
        val normalizedLabel: String,
        val packageName: String
    )

    // Order longer/more specific names first (e.g. YouTube Studio before YouTube)
    private val KNOWN_APPS = listOf(
        KnownApp("YouTube Studio", listOf("youtube studio", "yt studio")),
        KnownApp("YouTube", listOf("youtube", "yt", "yutub", "yutube", "utube", "you tube", "u tube")),
        KnownApp("Chrome", listOf("chrome", "google chrome")),
        KnownApp("WhatsApp", listOf("whatsapp", "whats app", "whatsup", "watsapp")),
        KnownApp("Camera", listOf("camera", "cam")),
        KnownApp("Instagram", listOf("instagram", "insta")),
        KnownApp("Meta AI", listOf("meta ai", "metaai")),
        KnownApp("ChatGPT", listOf("chatgpt", "chat gpt")),
        KnownApp("Gemini", listOf("gemini", "google gemini")),
        KnownApp("Claude", listOf("claude")),
        KnownApp("DeepSeek", listOf("deepseek", "deep seek")),
        KnownApp("GitHub", listOf("github", "git hub"))
    )

    // Ordered longest-first so multi-word actions match cleanly before single words
    private val OPEN_ACTIONS = listOf(
        "open karo",
        "khol do",
        "chalu karo",
        "start karo",
        "launch karo",
        "kholo",
        "chalao",
        "launch",
        "open",
        "chalu",
        "start"
    )

    // Long/unambiguous Devanagari + common Roman STT app phrases (longest first)
    private val APP_PHRASE_MAP = listOf(
        // YouTube Studio (must stay before YouTube)
        "यूट्यूब स्टूडियो" to "youtube studio",
        "यू ट्यूब स्टूडियो" to "youtube studio",
        "युट्युब स्टूडियो" to "youtube studio",
        "युट्यूब स्टूडियो" to "youtube studio",
        "यूटूब स्टूडियो" to "youtube studio",
        "यूटुब स्टूडियो" to "youtube studio",
        "वाईटी स्टूडियो" to "youtube studio",
        "वायटी स्टूडियो" to "youtube studio",
        // YouTube & common hi-IN STT variants
        "यूट्यूब" to "youtube",
        "यू ट्यूब" to "youtube",
        "युट्यूब" to "youtube",
        "युट्युब" to "youtube",
        "यूत्यूब" to "youtube",
        "यूटूब" to "youtube",
        "यू टूब" to "youtube",
        "यूटुब" to "youtube",
        "युटुब" to "youtube",
        "यु ट्यूब" to "youtube",
        "यु टुब" to "youtube",
        "यूतूब" to "youtube",
        "you tube" to "youtube",
        "yutube" to "youtube",
        "yutub" to "youtube",
        "u tube" to "youtube",
        "utube" to "youtube",
        // WhatsApp
        "व्हाट्सएप" to "whatsapp",
        "व्हाट्सऐप" to "whatsapp",
        "व्हाट्स ऐप" to "whatsapp",
        "व्हाट्स अप" to "whatsapp",
        "व्हाटसअप" to "whatsapp",
        "वॉट्सऐप" to "whatsapp",
        "वॉट्सएप" to "whatsapp",
        "वाट्सएप" to "whatsapp",
        "वाटसअप" to "whatsapp",
        // Chrome
        "गूगल क्रोम" to "chrome",
        "क्रोम" to "chrome",
        // Camera
        "कैमरा" to "camera",
        "केमरा" to "camera",
        "कैमरे" to "camera",
        // Instagram
        "इंस्टाग्राम" to "instagram",
        "इन्सटाग्राम" to "instagram",
        "इंस्टा" to "instagram",
        "इन्सटा" to "instagram",
        // Meta AI
        "मेटा एआई" to "meta ai",
        "मेटा ए आई" to "meta ai",
        "मेटाएआई" to "meta ai",
        "मेटा आई" to "meta ai",
        // ChatGPT
        "चैट जीपीटी" to "chatgpt",
        "चैटजीपीटी" to "chatgpt",
        "चेट जीपीटी" to "chatgpt",
        "चेटजीपीटी" to "chatgpt",
        "चाट जीपीटी" to "chatgpt",
        "चाटजीपीटी" to "chatgpt",
        // Gemini
        "गूगल जेमिनी" to "gemini",
        "जेमिनाई" to "gemini",
        "जैमिनाई" to "gemini",
        "जेमिनी" to "gemini",
        "जैमिनी" to "gemini",
        "जेमनी" to "gemini",
        // Claude
        "क्लॉड" to "claude",
        "क्लौड" to "claude",
        // DeepSeek
        "डीप सीक" to "deepseek",
        "डीपसीक" to "deepseek",
        "डिप सीक" to "deepseek",
        "डिपसीक" to "deepseek",
        "डीपसिक" to "deepseek",
        // GitHub
        "गिट हब" to "github",
        "गिटहब" to "github",
        "गीट हब" to "github",
        "गीटहब" to "github"
    )

    // Devanagari wake/name variants stripped before command extraction
    private val WAKE_WORD_DEVANAGARI = listOf(
        "मैक्सी", "मेक्सी", "मॅक्सी", "मैक्सि", "मेक्सि", "मक्सी", "माक्सी"
    )

    // Devanagari action phrase normalization (longest first, matched as whole words/phrases)
    private val ACTION_PHRASE_MAP = listOf(
        "ओपन कर दो" to "open karo",
        "ओपन करो" to "open karo",
        "ओपन कर" to "open karo",
        "चालू कर दो" to "chalu karo",
        "चालू करो" to "chalu karo",
        "चालू कर" to "chalu karo",
        "स्टार्ट कर दो" to "start karo",
        "स्टार्ट करो" to "start karo",
        "स्टार्ट कर" to "start karo",
        "लॉन्च कर दो" to "launch karo",
        "लॉन्च करो" to "launch karo",
        "खोल दीजिए" to "khol do",
        "खोल दो" to "khol do",
        "खोल दे" to "khol do",
        "खोलिए" to "kholo",
        "खोलना" to "kholo",
        "खोलो" to "kholo",
        "चलाओ" to "chalao",
        "ओपन" to "open",
        "चालू" to "chalu",
        "स्टार्ट" to "start",
        "लॉन्च" to "launch",
        "करो" to "karo",
        "खोल" to "kholo"
    )

    // Devanagari filler words normalized to Roman equivalents
    private val FILLER_PHRASE_MAP = listOf(
        "प्लीज़" to "please",
        "प्लीज" to "please",
        "ज़रा" to "zara",
        "जरा" to "zara",
        "भाई" to "bhai",
        "यार" to "yaar",
        "ओके" to "ok",
        "हे" to "hey",
        "ऐप" to "app",
        "एप" to "app",
        "जी" to "ji",
        "को" to "ko"
    )

    private val FILLER_PREFIXES = setOf("maxi", "please", "pls", "zara", "jara", "bhai", "yaar", "hey", "ok", "okay", "the", "ji")
    private val FILLER_SUFFIXES = setOf("please", "pls", "app", "ko", "zara", "jara", "ji")
    private val NON_APP_WORDS = setOf(
        "kya", "kaise", "kyu", "kyun", "kaun", "who", "what", "why", "how", "when", "where",
        "batao", "explain", "meaning", "matlab",
        "क्या", "कैसे", "क्यों", "कौन", "बताओ", "मतलब"
    )
    // Preserve \p{M} combining marks so Devanagari matras/virama/anusvara stay intact!
    private val PUNCT_REGEX = Regex("[^\\p{L}\\p{M}\\p{N}\\s]")
    private val ZERO_WIDTH_REGEX = Regex("[\\u200B-\\u200D\\uFEFF]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    // Single-pass word-boundary regex prevents short variants like "utube" from corrupting "youtube"
    private val APP_PHRASE_LOOKUP: Map<String, String> = APP_PHRASE_MAP.toMap()
    private val APP_PHRASE_REGEX = Regex(
        "(?<![\\p{L}\\p{M}\\p{N}])(" +
            APP_PHRASE_MAP
                .map { it.first }
                .sortedByDescending { it.length }
                .joinToString("|") { Regex.escape(it) } +
            ")(?![\\p{L}\\p{M}\\p{N}])"
    )

    const val NOT_FOUND_MESSAGE = "Ye app phone mein nahi mili."

    /**
     * Normalizes Hindi (Devanagari), Hinglish, and English voice/text input
     * into a clean lowercase command string with wake words stripped.
     */
    fun normalizeCommandText(rawInput: String): String {
        var text = rawInput
            .replace(ZERO_WIDTH_REGEX, "")
            .lowercase(Locale.ROOT)
            .replace(PUNCT_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        if (text.isEmpty()) return ""

        // Strip glued or spaced Devanagari wake words
        for (wake in WAKE_WORD_DEVANAGARI) {
            text = text.replace(wake, " ")
        }

        // Single-pass word-boundary replacement for Devanagari/STT app spellings
        text = APP_PHRASE_REGEX.replace(text) { match ->
            val canonical = APP_PHRASE_LOOKUP[match.value] ?: match.value
            " $canonical "
        }
        text = text.replace(MULTI_SPACE_REGEX, " ").trim()

        // Strip Roman "maxi", Devanagari action phrases & fillers on word boundaries
        var padded = " $text ".replace(" maxi ", " ")
        for ((dev, roman) in ACTION_PHRASE_MAP) {
            padded = padded.replace(" $dev ", " $roman ")
        }
        for ((dev, roman) in FILLER_PHRASE_MAP) {
            padded = padded.replace(" $dev ", " $roman ")
        }

        return padded.replace(MULTI_SPACE_REGEX, " ").trim()
    }

    /**
     * Extracts the target app name if input matches an open-app command, otherwise returns null.
     * Supports Devanagari Hindi, Hinglish, and English with app name before or after action word.
     */
    fun extractAppQuery(rawInput: String): String? {
        val cleaned = normalizeCommandText(rawInput)
        if (cleaned.isEmpty()) return null

        val stripped = stripEdgeFillers(cleaned)
        if (stripped.isEmpty()) return null

        for (action in OPEN_ACTIONS) {
            val candidate = when {
                stripped.endsWith(" $action") -> stripEdgeFillers(stripped.removeSuffix(" $action").trim())
                stripped.startsWith("$action ") -> stripEdgeFillers(stripped.removePrefix("$action ").trim())
                else -> continue
            }
            if (isValidAppTarget(candidate)) return candidate
        }
        return null
    }

    private fun isValidAppTarget(target: String): Boolean {
        if (target.isEmpty()) return false
        val words = target.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 3) return false
        if (words.any { it in NON_APP_WORDS }) return false
        return true
    }

    /**
     * Finds the best matching installed launcher app and opens it with FLAG_ACTIVITY_NEW_TASK.
     */
    fun openApp(context: Context, rawAppQuery: String): AppLaunchResult {
        val queryNormalized = normalizeKey(rawAppQuery)
        if (queryNormalized.isEmpty()) {
            return AppLaunchResult(
                launched = false,
                displayName = rawAppQuery,
                replyText = NOT_FOUND_MESSAGE
            )
        }

        val knownApp = findKnownApp(queryNormalized)
        val candidateKeys = buildList {
            if (knownApp != null) {
                add(normalizeKey(knownApp.displayName))
                knownApp.aliases.forEach { add(normalizeKey(it)) }
            } else {
                add(queryNormalized)
            }
        }.distinct()

        val labelForWordMatch = knownApp?.aliases
            ?.map { it.lowercase(Locale.ROOT).trim() }
            ?: listOf(rawAppQuery.lowercase(Locale.ROOT).trim())

        val installedApps = queryLauncherApps(context.packageManager)
        val match = findBestInstalledMatch(
            installedApps = installedApps,
            candidateKeys = candidateKeys,
            phraseAliases = labelForWordMatch,
            isYouTubeBase = knownApp?.displayName == "YouTube"
        )

        if (match == null) {
            return AppLaunchResult(
                launched = false,
                displayName = knownApp?.displayName ?: rawAppQuery,
                replyText = NOT_FOUND_MESSAGE
            )
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?: return AppLaunchResult(
                launched = false,
                displayName = knownApp?.displayName ?: match.label,
                packageName = match.packageName,
                replyText = NOT_FOUND_MESSAGE
            )

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(launchIntent)
            val display = knownApp?.displayName ?: match.label
            AppLaunchResult(
                launched = true,
                displayName = display,
                packageName = match.packageName,
                replyText = "$display khol diya."
            )
        } catch (_: Exception) {
            AppLaunchResult(
                launched = false,
                displayName = knownApp?.displayName ?: match.label,
                packageName = match.packageName,
                replyText = NOT_FOUND_MESSAGE
            )
        }
    }

    /**
     * Dry-run match only for Self-Test: tests command parsing and launcher package lookup
     * without launching any app on the phone.
     */
    fun dryRunMatch(
        context: Context,
        command: String,
        expectedDisplayName: String
    ): AppDryRunResult {
        val extracted = extractAppQuery(command)
        if (extracted.isNullOrBlank()) {
            return AppDryRunResult(
                command = command,
                expectedDisplayName = expectedDisplayName,
                extractedQuery = null,
                resolvedKnownApp = null,
                installedPackage = null,
                parserMatched = false,
                appInstalled = false
            )
        }

        val queryNormalized = normalizeKey(extracted)
        val knownApp = findKnownApp(queryNormalized)
        val parserMatched = knownApp?.displayName.equals(expectedDisplayName, ignoreCase = true)

        val candidateKeys = buildList {
            if (knownApp != null) {
                add(normalizeKey(knownApp.displayName))
                knownApp.aliases.forEach { add(normalizeKey(it)) }
            } else {
                add(queryNormalized)
            }
        }.distinct()

        val phraseAliases = knownApp?.aliases
            ?.map { it.lowercase(Locale.ROOT).trim() }
            ?: listOf(extracted.lowercase(Locale.ROOT).trim())

        val installedApps = queryLauncherApps(context.packageManager)
        val match = findBestInstalledMatch(
            installedApps = installedApps,
            candidateKeys = candidateKeys,
            phraseAliases = phraseAliases,
            isYouTubeBase = knownApp?.displayName == "YouTube"
        )

        return AppDryRunResult(
            command = command,
            expectedDisplayName = expectedDisplayName,
            extractedQuery = extracted,
            resolvedKnownApp = knownApp?.displayName,
            installedPackage = match?.packageName,
            parserMatched = parserMatched,
            appInstalled = match != null
        )
    }

    private fun findKnownApp(queryNormalized: String): KnownApp? {
        // Exact alias or canonical match first
        for (app in KNOWN_APPS) {
            if (normalizeKey(app.displayName) == queryNormalized) return app
            if (app.aliases.any { normalizeKey(it) == queryNormalized }) return app
        }
        return null
    }

    private fun queryLauncherApps(pm: PackageManager): List<LauncherEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val rawLabel = try {
                info.loadLabel(pm)?.toString()?.trim().orEmpty()
            } catch (_: Exception) {
                ""
            }
            if (rawLabel.isEmpty()) return@mapNotNull null
            LauncherEntry(
                label = rawLabel,
                normalizedLabel = normalizeKey(rawLabel),
                packageName = pkg
            )
        }.distinctBy { "${it.packageName}:${it.normalizedLabel}" }
    }

    private fun findBestInstalledMatch(
        installedApps: List<LauncherEntry>,
        candidateKeys: List<String>,
        phraseAliases: List<String>,
        isYouTubeBase: Boolean
    ): LauncherEntry? {
        // 1. Exact normalized label match against canonical name or aliases
        for (key in candidateKeys) {
            installedApps.firstOrNull { it.normalizedLabel == key }?.let { return it }
        }

        // 2. Word-boundary / phrase match (handles labels like "Google Chrome", "Pixel Camera", etc.)
        val wordMatches = installedApps.filter { entry ->
            val lowerLabel = entry.label.lowercase(Locale.ROOT)
                .replace(PUNCT_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
            if (isYouTubeBase && (lowerLabel.contains("studio") || lowerLabel.contains("music"))) {
                return@filter false
            }
            phraseAliases.any { alias ->
                if (alias.length < 3) return@any false
                val paddedLabel = " $lowerLabel "
                paddedLabel.contains(" $alias ")
            }
        }
        if (wordMatches.isNotEmpty()) {
            return wordMatches.minByOrNull { it.label.length }
        }

        // 3. Safe normalized substring match for longer keys (e.g. "chatgpt" inside "ChatGPT App")
        val subMatches = installedApps.filter { entry ->
            if (isYouTubeBase && entry.normalizedLabel.contains("studio")) return@filter false
            if (isYouTubeBase && entry.normalizedLabel.contains("music")) return@filter false
            candidateKeys.any { key ->
                key.length >= 4 && entry.normalizedLabel.contains(key)
            }
        }
        return subMatches.minByOrNull { it.label.length }
    }

    private fun stripEdgeFillers(input: String): String {
        val tokens = input.split(" ").filter { it.isNotBlank() }.toMutableList()
        while (tokens.isNotEmpty() && tokens.first() in FILLER_PREFIXES) {
            tokens.removeAt(0)
        }
        while (tokens.isNotEmpty() && tokens.last() in FILLER_SUFFIXES) {
            tokens.removeAt(tokens.lastIndex)
        }
        return tokens.joinToString(" ").trim()
    }

    private fun normalizeKey(text: String): String = text
        .lowercase(Locale.ROOT)
        .replace(PUNCT_REGEX, "")
        .replace(MULTI_SPACE_REGEX, "")
        .trim()
}
