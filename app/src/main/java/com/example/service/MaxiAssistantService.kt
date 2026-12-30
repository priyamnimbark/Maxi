package com.example.service

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RoundRectShape
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.util.TypedValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.MaxiApplication
import com.example.R
import com.example.brain.ExpressionStyleEngine
import com.example.brain.ExpressionStyleState
import com.example.data.AssistantStatus
import com.example.data.LogCategory
import com.example.voice.SherpaWakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * SINGLE unified foreground service hosting BOTH:
 * 1. Offline sherpa-onnx wake word spotting ("Hello Maxi")
 * 2. Draggable white floating pill mascot overlay (tap backup -> SpeechRecognizer hi-IN)
 *
 * Uses exactly ONE persistent notification.
 */
class MaxiAssistantService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: MaxiApplication
    private lateinit var wakeEngine: SherpaWakeWordEngine

    private var windowManager: WindowManager? = null
    private var mascotView: MaxiMascotOverlayView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private val touchHandler = Handler(Looper.getMainLooper())
    private var pendingLongPress: Runnable? = null
    private var edgeSnapAnimator: ValueAnimator? = null
    private var currentNotifText = "Maxi AI ready"
    @Volatile
    private var wakeStartInProgress = false
    @Volatile
    private var wakeFailedThisSession = false
    @Volatile
    private var isForegroundStarted = false

    override fun onCreate() {
        super.onCreate()
        app = application as MaxiApplication
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        wakeEngine = SherpaWakeWordEngine(
            scope = serviceScope,
            onKeywordDetected = { kw ->
                serviceScope.launch {
                    app.repository.log(LogCategory.WAKE, "Wake word detected", kw)
                    app.coordinator.startVoiceCapture(trigger = "WAKE_WORD")
                }
            },
            onStatusLog = { title, detail ->
                serviceScope.launch {
                    app.repository.log(LogCategory.WAKE, title, detail)
                }
            },
            onEngineError = { err ->
                serviceScope.launch {
                    // Prevent repeated native failure / restart loops
                    if (wakeFailedThisSession) return@launch
                    wakeFailedThisSession = true
                    wakeStartInProgress = false
                    app.repository.log(
                        LogCategory.ERROR,
                        "Wake word auto-disabled due to error",
                        err
                    )
                    app.securePrefs.setWakeWordEnabled(false)
                    wakeEngine.release()
                    val userMsg = "Wake word band kar diya: $err"
                    app.coordinator.updateServiceStatus(AssistantStatus.Error(userMsg))
                    if (mascotView != null) {
                        updateNotification("Wake word off — tap mascot")
                    } else {
                        stopSelf()
                    }
                }
            }
        )

        app.coordinator.onPauseWakeWord = { wakeEngine.pause() }
        app.coordinator.onResumeWakeWord = { wakeEngine.resume() }
        app.coordinator.isWakeWordActive = { wakeEngine.isRunning() }

        createNotificationChannel()

        // Observe status changes to update the floating pill dot & notification text
        serviceScope.launch {
            app.coordinator.status.collectLatest { st ->
                val isListening = st is AssistantStatus.WakeListening || st is AssistantStatus.SttListening
                val isBusy = st is AssistantStatus.Thinking || st is AssistantStatus.Speaking
                mascotView?.updateVisualState(isListening = isListening, isBusy = isBusy)

                val notifText = when (st) {
                    is AssistantStatus.WakeListening -> "Sun rahi hu - Hello Maxi bolo"
                    is AssistantStatus.SttListening -> "Sun rahi hu..."
                    is AssistantStatus.Thinking -> "Soch rahi hu..."
                    is AssistantStatus.Speaking -> "Bol rahi hu..."
                    is AssistantStatus.ModelMissing -> "Model download karo (tap backup active)"
                    is AssistantStatus.Error -> "Ready - tap mascot to speak"
                    AssistantStatus.Idle -> "Wake word band hai - tap mascot"
                }
                updateNotification(notifText)
            }
        }

        // Observe expression + talking style changes to update floating mascot expression and badge
        serviceScope.launch {
            app.coordinator.expressionState.collectLatest { exprState ->
                mascotView?.updateExpressionState(exprState)
            }
        }
    }

    private fun resolveEarlyExitFgType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

    private fun promoteForegroundSafely(fgType: Int): Boolean {
        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(currentNotifText),
                fgType
            )
            isForegroundStarted = true
            true
        } catch (e: Exception) {
            isForegroundStarted = false
            serviceScope.launch {
                app.repository.log(
                    LogCategory.ERROR,
                    "startForeground failed (${e.javaClass.simpleName})",
                    e.message ?: ""
                )
            }
            false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            if (!isForegroundStarted) {
                promoteForegroundSafely(resolveEarlyExitFgType())
            }
            serviceScope.launch {
                try {
                    app.securePrefs.setWakeWordEnabled(false)
                    app.securePrefs.setOverlayEnabled(false)
                    app.repository.log(LogCategory.SYSTEM, "MaxiAssistantService stopped from notification")
                } finally {
                    if (isForegroundStarted) {
                        ServiceCompat.stopForeground(this@MaxiAssistantService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        isForegroundStarted = false
                    }
                    stopSelf()
                }
            }
            return START_NOT_STICKY
        }

        val config = app.securePrefs.getCurrentConfig()
        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val canShowOverlay = config.overlayEnabled && Settings.canDrawOverlays(this)
        val wantWakeWord = config.wakeWordEnabled && hasMicPerm

        // Never keep a foreground service running if neither feature is enabled with permission
        if (!wantWakeWord && !canShowOverlay) {
            if (intent?.action == ACTION_START_OR_SYNC && !isForegroundStarted) {
                promoteForegroundSafely(resolveEarlyExitFgType())
            }
            wakeEngine.release()
            removeOverlayMascot()
            serviceScope.launch {
                try {
                    app.repository.log(
                        LogCategory.SYSTEM,
                        "Service not started (toggle off or permission missing)",
                        "wakeEnabled=${config.wakeWordEnabled} micPerm=$hasMicPerm | overlayEnabled=${config.overlayEnabled} overlayPerm=${Settings.canDrawOverlays(this@MaxiAssistantService)}"
                    )
                } finally {
                    if (isForegroundStarted) {
                        ServiceCompat.stopForeground(this@MaxiAssistantService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        isForegroundStarted = false
                    }
                    stopSelf()
                }
            }
            return START_NOT_STICKY
        }

        // Start foreground immediately with dynamic type (ONE service, ONE notification)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var type = 0
            if (wantWakeWord) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (canShowOverlay) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            type
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wantWakeWord) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }

        if (!promoteForegroundSafely(fgType)) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Manage floating pill mascot overlay
        if (canShowOverlay) {
            showOverlayMascot()
        } else {
            removeOverlayMascot()
        }

        // Scan model files off the main thread before starting sherpa-onnx wake word
        if (wantWakeWord) {
            if (!wakeStartInProgress && !wakeFailedThisSession && !wakeEngine.isRunning()) {
                wakeStartInProgress = true
                serviceScope.launch {
                    try {
                        val modelInfo = withContext(Dispatchers.IO) {
                            app.kwsModelManager.refreshModelInfoAsync()
                        }
                        if (!modelInfo.isReady) {
                            wakeEngine.release()
                            app.repository.log(
                                LogCategory.WAKE,
                                "Wake word waiting — model files missing",
                                "enc=${modelInfo.encoderFile.isNotEmpty()} dec=${modelInfo.decoderFile.isNotEmpty()} join=${modelInfo.joinerFile.isNotEmpty()} tokens=${modelInfo.tokensFile.isNotEmpty()} kw=${modelInfo.keywordsLine.isNotEmpty()}"
                            )
                            app.coordinator.updateServiceStatus(AssistantStatus.ModelMissing)
                        } else {
                            val started = wakeEngine.start(
                                modelInfo = modelInfo,
                                boostScore = config.kwsBoostScore,
                                threshold = config.kwsThreshold
                            )
                            if (started) {
                                app.coordinator.updateServiceStatus(AssistantStatus.WakeListening)
                            }
                        }
                    } catch (t: Throwable) {
                        val err = "${t.javaClass.simpleName}: ${t.message ?: "unexpected wake word failure"}"
                        wakeFailedThisSession = true
                        app.repository.log(
                            LogCategory.ERROR,
                            "Wake word auto-disabled due to crash",
                            err
                        )
                        app.securePrefs.setWakeWordEnabled(false)
                        wakeEngine.release()
                        app.coordinator.updateServiceStatus(AssistantStatus.Error("Wake word band kar diya: $err"))
                        if (mascotView != null) {
                            updateNotification("Wake word off — tap mascot")
                        } else {
                            stopSelf()
                        }
                    } finally {
                        wakeStartInProgress = false
                    }
                }
            }
        } else {
            // Reset failure guard when wake word is turned off so a fresh manual toggle can retry
            wakeFailedThisSession = false
            wakeStartInProgress = false
            wakeEngine.release()
            app.coordinator.updateServiceStatus(AssistantStatus.Idle)
        }

        return START_NOT_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlayMascot() {
        if (mascotView != null) {
            applySavedOverlayBounds()
            return
        }
        val density = resources.displayMetrics.density
        // Exact floating mascot size: 76dp width x 96dp height, transparent background
        val widthPx = (76 * density).toInt()
        val heightPx = (96 * density).toInt()

        val (initialX, initialY) = computeClampedPosition(widthPx, heightPx)

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        val view = MaxiMascotOverlayView(this)
        view.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var isDrag = false
            private var longPressTriggered = false
            private val touchSlop = 12 * density
            private val longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong().coerceIn(450L, 700L)

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val bounds = getOverlayBounds(widthPx, heightPx)
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        edgeSnapAnimator?.cancel()
                        edgeSnapAnimator = null
                        startX = params.x
                        startY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        isDrag = false
                        longPressTriggered = false
                        pendingLongPress?.let { touchHandler.removeCallbacks(it) }
                        val runnable = Runnable {
                            if (!isDrag) {
                                longPressTriggered = true
                                if (app.securePrefs.getCurrentConfig().hapticFeedbackEnabled) {
                                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                }
                                // Long press: normal voice assistant (SpeechRecognizer hi-IN)
                                app.coordinator.startVoiceCapture(trigger = "MASCOT_LONG_PRESS")
                            }
                        }
                        pendingLongPress = runnable
                        touchHandler.postDelayed(runnable, longPressTimeoutMs)
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - touchX
                        val dy = event.rawY - touchY
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            isDrag = true
                            pendingLongPress?.let { touchHandler.removeCallbacks(it) }
                            pendingLongPress = null
                        }
                        if (isDrag && !longPressTriggered) {
                            params.x = (startX + dx.toInt()).coerceIn(bounds.minX, bounds.maxX)
                            params.y = (startY + dy.toInt()).coerceIn(bounds.minY, bounds.maxY)
                            try {
                                windowManager?.updateViewLayout(v, params)
                            } catch (_: Exception) {
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        pendingLongPress?.let { touchHandler.removeCallbacks(it) }
                        pendingLongPress = null
                        if (longPressTriggered) {
                            return true
                        }
                        if (!isDrag) {
                            // Single tap: Screen Dekho / YouTube Comment War Mode
                            app.coordinator.triggerScreenUnderstanding()
                        } else {
                            // Snap smoothly to nearest horizontal edge inside screen bounds and persist fractions
                            val mid = (bounds.minX + bounds.maxX) / 2
                            val targetX = if (params.x < mid) bounds.minX else bounds.maxX
                            val targetY = params.y.coerceIn(bounds.minY, bounds.maxY)
                            val reducedMotion = app.securePrefs.getCurrentConfig().reducedMotion
                            params.y = targetY
                            edgeSnapAnimator?.cancel()
                            if (reducedMotion || abs(targetX - params.x) <= 2) {
                                params.x = targetX
                                try {
                                    windowManager?.updateViewLayout(v, params)
                                } catch (_: Exception) {
                                }
                            } else {
                                val startSnapX = params.x
                                edgeSnapAnimator = ValueAnimator.ofInt(startSnapX, targetX).apply {
                                    duration = 220L
                                    interpolator = OvershootInterpolator(0.85f)
                                    addUpdateListener { anim ->
                                        val nextX = (anim.animatedValue as Int).coerceIn(bounds.minX, bounds.maxX)
                                        params.x = nextX
                                        try {
                                            windowManager?.updateViewLayout(v, params)
                                        } catch (_: Exception) {
                                            anim.cancel()
                                        }
                                    }
                                    start()
                                }
                            }
                            val xRange = (bounds.maxX - bounds.minX).coerceAtLeast(1)
                            val yRange = (bounds.maxY - bounds.minY).coerceAtLeast(1)
                            val xFrac = ((targetX - bounds.minX).toFloat() / xRange).coerceIn(0f, 1f)
                            val yFrac = ((targetY - bounds.minY).toFloat() / yRange).coerceIn(0f, 1f)
                            serviceScope.launch {
                                app.securePrefs.saveOverlayPosition(xFrac, yFrac)
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        pendingLongPress?.let { touchHandler.removeCallbacks(it) }
                        pendingLongPress = null
                        return true
                    }
                }
                return false
            }
        })

        try {
            windowManager?.addView(view, params)
            mascotView = view
            overlayParams = params
            serviceScope.launch {
                app.repository.log(LogCategory.SYSTEM, "Floating mascot overlay shown")
            }
        } catch (e: Exception) {
            serviceScope.launch {
                app.repository.log(LogCategory.ERROR, "Overlay attach failed", e.message ?: "")
            }
        }
    }

    private data class OverlayBounds(val minX: Int, val maxX: Int, val minY: Int, val maxY: Int)

    private fun getOverlayBounds(widthPx: Int, heightPx: Int): OverlayBounds {
        val density = resources.displayMetrics.density
        val marginPx = (8 * density).toInt()
        val topMarginPx = (28 * density).toInt()
        val bottomMarginPx = (48 * density).toInt()

        val (screenW, screenH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wmBounds = windowManager?.currentWindowMetrics?.bounds
            val w = wmBounds?.width() ?: resources.displayMetrics.widthPixels
            val h = wmBounds?.height() ?: resources.displayMetrics.heightPixels
            w to h
        } else {
            resources.displayMetrics.widthPixels to resources.displayMetrics.heightPixels
        }

        val minX = marginPx
        val maxX = (screenW - widthPx - marginPx).coerceAtLeast(minX)
        val minY = topMarginPx
        val maxY = (screenH - heightPx - bottomMarginPx).coerceAtLeast(minY)
        return OverlayBounds(minX, maxX, minY, maxY)
    }

    private fun computeClampedPosition(widthPx: Int, heightPx: Int): Pair<Int, Int> {
        val cfg = app.securePrefs.getCurrentConfig()
        val bounds = getOverlayBounds(widthPx, heightPx)
        val x = bounds.minX + ((bounds.maxX - bounds.minX) * cfg.overlayXFraction).toInt()
        val y = bounds.minY + ((bounds.maxY - bounds.minY) * cfg.overlayYFraction).toInt()
        return x.coerceIn(bounds.minX, bounds.maxX) to y.coerceIn(bounds.minY, bounds.maxY)
    }

    private fun applySavedOverlayBounds() {
        val view = mascotView ?: return
        val params = overlayParams ?: return
        val (newX, newY) = computeClampedPosition(params.width, params.height)
        params.x = newX
        params.y = newY
        try {
            windowManager?.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySavedOverlayBounds()
    }

    private fun removeOverlayMascot() {
        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = null
        pendingLongPress?.let { touchHandler.removeCallbacks(it) }
        pendingLongPress = null
        val v = mascotView ?: return
        try {
            windowManager?.removeView(v)
        } catch (_: Exception) {
        }
        mascotView = null
        overlayParams = null
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, MaxiAssistantService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_maxi)
            .setContentTitle("Maxi AI")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Stop", stopPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification(text: String) {
        if (!isForegroundStarted) return
        if (currentNotifText == text) return
        currentNotifText = text
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        isForegroundStarted = false
        wakeEngine.release()
        removeOverlayMascot()
        app.coordinator.onPauseWakeWord = null
        app.coordinator.onResumeWakeWord = null
        app.coordinator.isWakeWordActive = null
        app.coordinator.updateServiceStatus(AssistantStatus.Idle)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Transparent floating mascot overlay displaying the resolved expression drawable
     * (falling back safely to maxi_mascot.png) with a compact flat expression/style badge.
     * No circular crop, no white background, no card background around the character.
     */
    private class MaxiMascotOverlayView(context: Context) : FrameLayout(context) {
        private val statusDot = StatusDotView(context)
        private val imageView = ImageView(context)
        private val badgeView = TextView(context)
        private var lastExprName: String? = null

        init {
            background = null
            setBackgroundColor(Color.TRANSPARENT)
            setWillNotDraw(true)
            clipChildren = false
            clipToPadding = false

            imageView.apply {
                setImageResource(R.drawable.maxi_mascot)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                background = null
                setBackgroundColor(Color.TRANSPARENT)
                contentDescription = "Maxi AI mascot"
            }
            addView(
                imageView,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            )

            val density = resources.displayMetrics.density
            val dotSizePx = (11 * density).toInt()
            val dotMarginPx = (4 * density).toInt()
            val dotParams = LayoutParams(dotSizePx, dotSizePx, Gravity.TOP or Gravity.END).apply {
                topMargin = dotMarginPx
                marginEnd = dotMarginPx
            }
            statusDot.visibility = View.GONE
            addView(statusDot, dotParams)

            // Compact rounded flat Dark Forest pill badge showing current expression/style label (no gradient, no emoji)
            val badgeRadius = 8f * density
            val badgeBg = ShapeDrawable(
                RoundRectShape(
                    floatArrayOf(
                        badgeRadius, badgeRadius,
                        badgeRadius, badgeRadius,
                        badgeRadius, badgeRadius,
                        badgeRadius, badgeRadius
                    ),
                    null,
                    null
                )
            ).apply {
                paint.color = 0xD90D1107.toInt()
                paint.isAntiAlias = true
            }
            badgeView.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                setTextColor(0xFFB6E619.toInt())
                background = badgeBg
                val padH = (6 * density).toInt()
                val padV = (1.5f * density).toInt()
                setPadding(padH, padV, padH, padV)
                maxLines = 1
                gravity = Gravity.CENTER
                text = "Neutral"
            }
            val badgeParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = (1 * density).toInt()
            }
            addView(badgeView, badgeParams)
        }

        fun updateVisualState(isListening: Boolean, isBusy: Boolean) {
            statusDot.setState(isListening = isListening, isBusy = isBusy)
        }

        fun updateExpressionState(state: ExpressionStyleState) {
            val (resId, _) = ExpressionStyleEngine.resolveDrawableRes(context, state.expression)
            imageView.setImageResource(resId)
            badgeView.text = state.shortBadgeText
            if (lastExprName != null && lastExprName != state.expression.name) {
                imageView.animate().cancel()
                imageView.scaleX = 0.9f
                imageView.scaleY = 0.9f
                imageView.animate().scaleX(1f).scaleY(1f).setDuration(180L).start()
            }
            lastExprName = state.expression.name
        }
    }

    private class StatusDotView(context: Context) : View(context) {
        private var listening = false
        private var busy = false

        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0D1107.toInt()
            style = Paint.Style.STROKE
            strokeWidth = resources.displayMetrics.density * 1.5f
        }
        private val listeningPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFB6E619.toInt()
            style = Paint.Style.FILL
        }
        private val busyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD9A62E.toInt()
            style = Paint.Style.FILL
        }

        fun setState(isListening: Boolean, isBusy: Boolean) {
            if (listening == isListening && busy == isBusy) return
            listening = isListening
            busy = isBusy
            visibility = if (listening || busy) View.VISIBLE else View.GONE
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!listening && !busy) return
            val cx = width / 2f
            val cy = height / 2f
            val radius = (minOf(width, height) / 2f) - borderPaint.strokeWidth
            canvas.drawCircle(cx, cy, radius, if (listening) listeningPaint else busyPaint)
            canvas.drawCircle(cx, cy, radius, borderPaint)
        }
    }

    companion object {
        private const val TAG = "MaxiAssistantService"
        const val CHANNEL_ID = "maxi_assistant_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START_OR_SYNC = "com.example.action.START_OR_SYNC"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"

        fun syncService(context: Context, shouldRun: Boolean): String? {
            val intent = Intent(context, MaxiAssistantService::class.java)
            return if (shouldRun) {
                intent.action = ACTION_START_OR_SYNC
                try {
                    ContextCompat.startForegroundService(context, intent)
                    null
                } catch (e: Exception) {
                    val isNotAllowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        e is ForegroundServiceStartNotAllowedException
                    val reason = if (isNotAllowed) {
                        "ForegroundServiceStartNotAllowedException: ${e.message ?: "blocked by Android background limit"}"
                    } else {
                        "${e.javaClass.simpleName}: ${e.message ?: "startForegroundService failed"}"
                    }
                    Log.w(TAG, reason, e)
                    reason
                }
            } else {
                try {
                    context.stopService(intent)
                } catch (_: Exception) {
                }
                null
            }
        }
    }
}
