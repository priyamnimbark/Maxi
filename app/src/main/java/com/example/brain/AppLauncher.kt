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
        KnownApp("YouTube", listOf("youtube", "yt")),
        KnownApp("Chrome", listOf("chrome", "google chrome")),
        KnownApp("WhatsApp", listOf("whatsapp", "whats app")),
        KnownApp("Camera", listOf("camera")),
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
        "kholo",
        "chalao",
        "launch",
        "open"
    )

    private val FILLER_PREFIXES = setOf("maxi", "please", "pls", "zara", "jara", "bhai", "yaar", "hey", "ok", "okay", "the")
    private val FILLER_SUFFIXES = setOf("please", "pls", "app", "ko", "zara", "jara")
    private val NON_APP_WORDS = setOf("kya", "kaise", "kyu", "kyun", "kaun", "who", "what", "why", "how", "when", "where", "batao", "explain", "meaning", "matlab")
    private val PUNCT_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    const val NOT_FOUND_MESSAGE = "Ye app phone mein nahi mili."

    /**
     * Extracts the target app name if input matches an open-app command, otherwise returns null.
     * Supports app name either before or after the action phrase.
     */
    fun extractAppQuery(rawInput: String): String? {
        val cleaned = rawInput
            .lowercase(Locale.ROOT)
            .replace(PUNCT_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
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
