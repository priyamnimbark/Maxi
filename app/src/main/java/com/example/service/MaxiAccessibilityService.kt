package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.brain.ScreenCaptureResult
import com.example.brain.ScreenSnapshot
import com.example.brain.ScreenTextNode
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * On-demand AccessibilityService for Maxi AI Screen Understanding.
 *
 * Privacy guarantees:
 * - Never reads screens automatically in onAccessibilityEvent (strictly passive).
 * - Only reads visible nodes when explicitly triggered by user tap.
 * - Blocks sensitive banking, payment, wallet, UPI, password, and authenticator apps.
 * - Never persists or logs screen text content.
 * - Never clicks Send/Post buttons automatically.
 */
class MaxiAccessibilityService : AccessibilityService() {

    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: never read screen content automatically in background.
    }

    override fun onInterrupt() {
        // No continuous feedback state to interrupt.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) {
            instance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        screenshotExecutor.shutdownNow()
        super.onDestroy()
    }

    /**
     * Reads visible text nodes from the active foreground app window once.
     * Enforces sensitive-app blocking, deduplication, and the 4000-character limit.
     */
    fun captureVisibleScreen(): ScreenCaptureResult {
        val root = resolveTargetRootWindow()
            ?: return ScreenCaptureResult.Failure(reason = "Active window root unavailable")

        val ownRoot = root
        val pkgName = ownRoot.packageName?.toString().orEmpty()
        if (pkgName.isBlank()) {
            safeRecycle(ownRoot)
            return ScreenCaptureResult.Failure(reason = "Foreground package name unavailable")
        }

        if (isSensitivePackage(pkgName)) {
            safeRecycle(ownRoot)
            return ScreenCaptureResult.Blocked(packageName = pkgName)
        }

        val collectedNodes = mutableListOf<ScreenTextNode>()
        val seenTexts = HashSet<String>()
        val combinedBuilder = StringBuilder()
        var reachedCharLimit = false

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_TRAVERSAL_DEPTH || collectedNodes.size >= MAX_NODES) {
                return
            }

            if (node.isVisibleToUser) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)

                val className = node.className?.toString().orEmpty()
                val viewId = node.viewIdResourceName.orEmpty()
                val isEditable = node.isEditable || className.contains("EditText", ignoreCase = true)
                val isFocused = node.isFocused || node.isAccessibilityFocused
                val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.trim().orEmpty()
                } else {
                    ""
                }

                val rawText = node.text?.toString()?.trim().orEmpty()
                val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
                val candidateText = if (rawText.isNotEmpty()) rawText else rawDesc

                val normalized = candidateText
                    .replace(WHITESPACE_REGEX, " ")
                    .trim()

                val isValidText = normalized.isNotEmpty() &&
                    !bounds.isEmpty &&
                    bounds.width() > 0 &&
                    bounds.height() > 0

                if (isEditable) {
                    // Always keep visible editable fields so reply-box detection never misses empty boxes
                    collectedNodes.add(
                        ScreenTextNode(
                            text = normalized,
                            bounds = bounds,
                            isEditable = true,
                            isFocused = isFocused,
                            className = className,
                            viewId = viewId,
                            hintText = hintText
                        )
                    )
                } else if (isValidText && !reachedCharLimit) {
                    val dedupKey = normalized.lowercase()
                    if (seenTexts.add(dedupKey)) {
                        val remaining = MAX_TOTAL_CHARS - combinedBuilder.length
                        if (remaining > 0) {
                            val chunk = if (normalized.length <= remaining) {
                                normalized
                            } else {
                                reachedCharLimit = true
                                normalized.substring(0, remaining)
                            }
                            if (combinedBuilder.isNotEmpty()) {
                                val separatorSpace = MAX_TOTAL_CHARS - combinedBuilder.length
                                if (separatorSpace > 1) {
                                    combinedBuilder.append('\n')
                                } else {
                                    reachedCharLimit = true
                                }
                            }
                            if (!reachedCharLimit || chunk.isNotEmpty()) {
                                val safeChunk = chunk.take((MAX_TOTAL_CHARS - combinedBuilder.length).coerceAtLeast(0))
                                if (safeChunk.isNotEmpty()) {
                                    combinedBuilder.append(safeChunk)
                                    collectedNodes.add(
                                        ScreenTextNode(
                                            text = safeChunk,
                                            bounds = bounds,
                                            isEditable = false,
                                            isFocused = isFocused,
                                            className = className,
                                            viewId = viewId,
                                            hintText = hintText
                                        )
                                    )
                                }
                            }
                            if (combinedBuilder.length >= MAX_TOTAL_CHARS) {
                                reachedCharLimit = true
                            }
                        } else {
                            reachedCharLimit = true
                        }
                    }
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (collectedNodes.size >= MAX_NODES) break
                val child = node.getChild(i) ?: continue
                try {
                    traverse(child, depth + 1)
                } finally {
                    safeRecycle(child)
                }
            }
        }

        try {
            traverse(ownRoot, 0)
        } finally {
            safeRecycle(ownRoot)
        }

        return ScreenCaptureResult.Success(
            ScreenSnapshot(
                packageName = pkgName,
                nodes = collectedNodes,
                combinedText = combinedBuilder.toString(),
                totalNodeCount = collectedNodes.size
            )
        )
    }

    /**
     * Fills the currently visible/focused YouTube comment reply EditText using ACTION_SET_TEXT.
     * Never taps Send/Post buttons.
     */
    fun fillReplyBoxText(reply: String, expectedPackage: String = YOUTUBE_PACKAGE): Boolean {
        val root = resolveTargetRootWindow() ?: return false
        try {
            val pkg = root.packageName?.toString().orEmpty()
            if (isSensitivePackage(pkg)) return false
            if (expectedPackage.isNotEmpty() && pkg != expectedPackage) return false

            val focusedMatch = findEditableNode(root, requireFocused = true)
            val target = focusedMatch ?: findEditableNode(root, requireFocused = false) ?: return false

            try {
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        reply
                    )
                }
                return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally {
                safeRecycle(target)
            }
        } finally {
            safeRecycle(root)
        }
    }

    /**
     * Captures a single on-demand screenshot in memory (API 30+ only, user tap only).
     * Never writes to disk, Room, or logs. Refuses sensitive banking/payment/auth apps.
     */
    suspend fun takeScreenshotBytes(): Result<ByteArray> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Result.failure(
                UnsupportedOperationException("Screenshot fallback Android 11+ par hi available hai.")
            )
        }

        // Re-check active foreground app before taking any screenshot
        val root = resolveTargetRootWindow()
        val activePkg = root?.packageName?.toString().orEmpty()
        if (root != null) safeRecycle(root)
        if (activePkg.isBlank() || isSensitivePackage(activePkg)) {
            return Result.failure(IllegalStateException("Ye screen private hai, screenshot nahi liya."))
        }

        return suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    screenshotExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            var hwBitmap: Bitmap? = null
                            var softBitmap: Bitmap? = null
                            var scaledBitmap: Bitmap? = null
                            val buffer = screenshot.hardwareBuffer
                            try {
                                hwBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                    ?: throw IllegalStateException("HardwareBuffer bitmap wrap failed")
                                softBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    ?: throw IllegalStateException("Software bitmap copy failed")

                                val maxDim = max(softBitmap.width, softBitmap.height)
                                val outputBitmap = if (maxDim > MAX_SCREENSHOT_DIMENSION) {
                                    val ratio = MAX_SCREENSHOT_DIMENSION.toFloat() / maxDim.toFloat()
                                    val targetW = (softBitmap.width * ratio).roundToInt().coerceAtLeast(1)
                                    val targetH = (softBitmap.height * ratio).roundToInt().coerceAtLeast(1)
                                    scaledBitmap = Bitmap.createScaledBitmap(softBitmap, targetW, targetH, true)
                                    scaledBitmap
                                } else {
                                    softBitmap
                                }

                                val out = ByteArrayOutputStream()
                                val compressed = outputBitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                                if (!compressed || out.size() == 0) {
                                    throw IllegalStateException("JPEG compression failed")
                                }
                                if (cont.isActive) {
                                    cont.resume(Result.success(out.toByteArray()))
                                }
                            } catch (t: Throwable) {
                                if (cont.isActive) {
                                    cont.resume(Result.failure(t))
                                }
                            } finally {
                                try {
                                    scaledBitmap?.let { if (it !== softBitmap) it.recycle() }
                                } catch (_: Throwable) {
                                }
                                try {
                                    softBitmap?.recycle()
                                } catch (_: Throwable) {
                                }
                                try {
                                    hwBitmap?.recycle()
                                } catch (_: Throwable) {
                                }
                                try {
                                    buffer.close()
                                } catch (_: Throwable) {
                                }
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) {
                                cont.resume(
                                    Result.failure(
                                        IllegalStateException("Screenshot failed (code=$errorCode)")
                                    )
                                )
                            }
                        }
                    }
                )
            } catch (t: Throwable) {
                if (cont.isActive) {
                    cont.resume(Result.failure(t))
                }
            }
        }
    }

    private fun findEditableNode(
        root: AccessibilityNodeInfo,
        requireFocused: Boolean
    ): AccessibilityNodeInfo? {
        val matches = mutableListOf<AccessibilityNodeInfo>()

        fun search(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_TRAVERSAL_DEPTH) return

            val className = node.className?.toString().orEmpty()
            val viewId = node.viewIdResourceName.orEmpty().lowercase()
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.lowercase().orEmpty()
            } else {
                ""
            }
            val text = node.text?.toString()?.lowercase().orEmpty()
            val isEditable = node.isEditable || className.contains("EditText", ignoreCase = true)
            val isSearchBar = viewId.contains("search") ||
                hint.contains("search youtube") ||
                text == "search youtube"

            if (node.isVisibleToUser && isEditable && !isSearchBar) {
                val isFocused = node.isFocused || node.isAccessibilityFocused
                if (!requireFocused || isFocused) {
                    val copy = AccessibilityNodeInfo.obtain(node)
                    matches.add(copy)
                    return
                }
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                try {
                    search(child, depth + 1)
                } finally {
                    safeRecycle(child)
                }
            }
        }

        search(root, 0)
        if (matches.isEmpty()) return null

        // Prefer nodes whose hint/text clearly mentions reply/comment, otherwise the first match
        val preferred = matches.firstOrNull { node ->
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.lowercase().orEmpty()
            } else {
                ""
            }
            val text = node.text?.toString()?.lowercase().orEmpty()
            hint.contains("reply") || text.contains("reply") ||
                hint.contains("comment") || text.contains("comment")
        } ?: matches.first()

        matches.forEach { node ->
            if (node !== preferred) safeRecycle(node)
        }
        return preferred
    }

    private fun resolveTargetRootWindow(): AccessibilityNodeInfo? {
        val ownPkg = packageName

        // Prefer the active non-systemui, non-self root window when available
        val activeRoot = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        }
        val activePkg = activeRoot?.packageName?.toString().orEmpty()
        if (activeRoot != null &&
            activePkg.isNotBlank() &&
            activePkg != ownPkg &&
            activePkg != SYSTEM_UI_PACKAGE
        ) {
            return activeRoot
        }

        // Scan interactive windows (handles floating overlay + IME keyboard open reliably)
        val windowList = try {
            windows.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        var bestWindow: AccessibilityWindowInfo? = null
        var bestScore = -1
        for (window in windowList) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = try {
                window.root
            } catch (_: Exception) {
                null
            } ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            safeRecycle(root)
            if (pkg.isBlank() || pkg == ownPkg || pkg == SYSTEM_UI_PACKAGE) continue

            val score = (if (window.isFocused) 100 else 0) +
                (if (window.isActive) 50 else 0) +
                window.layer.coerceAtMost(40)
            if (score > bestScore) {
                bestScore = score
                bestWindow = window
            }
        }

        val bestRoot = try {
            bestWindow?.root
        } catch (_: Exception) {
            null
        }
        if (bestRoot != null) {
            if (activeRoot != null) safeRecycle(activeRoot)
            return bestRoot
        }

        return activeRoot
    }

    private fun safeRecycle(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                @Suppress("DEPRECATION")
                node.recycle()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val MAX_TOTAL_CHARS = 4000
        private const val MAX_SCREENSHOT_DIMENSION = 1024
        private const val MAX_NODES = 400
        private const val MAX_TRAVERSAL_DEPTH = 40
        private val WHITESPACE_REGEX = Regex("\\s+")

        @Volatile
        var instance: MaxiAccessibilityService? = null
            private set

        private val SENSITIVE_KEYWORDS = listOf(
            "bank",
            "pay",
            "wallet",
            "upi",
            "password",
            "authenticator"
        )

        private val KNOWN_SENSITIVE_PACKAGES = setOf(
            "com.phonepe.app",
            "net.one97.paytm",
            "com.google.android.apps.nbu.paisa.user",
            "com.csam.icici.bank.imobile",
            "com.sbi.sbifreedomplus",
            "com.sbi.lotusintouch",
            "com.snapwork.hdfc",
            "com.axis.mobile",
            "in.org.npci.upiapp",
            "com.dreamplug.androidapp",
            "com.mobikwik_new",
            "com.freecharge.android",
            "com.kotak.bank.mobile",
            "com.bankofbaroda.mconnect",
            "com.authy.authy",
            "com.google.android.apps.authenticator2",
            "com.azure.authenticator",
            "com.x8bit.bitwarden",
            "com.onepassword.android",
            "com.lastpass.lpandroid",
            "com.dashlane",
            "keepass2android.keepass2android",
            "com.binance.dev",
            "com.coinbase.android"
        )

        fun isSensitivePackage(pkgName: String): Boolean {
            val lower = pkgName.trim().lowercase()
            if (lower.isEmpty()) return false
            if (lower in KNOWN_SENSITIVE_PACKAGES) return true
            return SENSITIVE_KEYWORDS.any { lower.contains(it) }
        }

        fun isEnabledInSettings(context: Context): Boolean {
            val expected = ComponentName(context, MaxiAccessibilityService::class.java)
            val enabledServices = try {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ).orEmpty()
            } catch (_: Exception) {
                return false
            }

            if (enabledServices.isBlank()) return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val entry = splitter.next()
                val component = ComponentName.unflattenFromString(entry)
                if (component == expected) {
                    return true
                }
            }
            return false
        }
    }
}
