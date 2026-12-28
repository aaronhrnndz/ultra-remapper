package com.aaronhrndz.ultraremapper

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.*

/**
 * Non-blocking system overlay showing futuristic perimeter ring animation,
 * animated mode pill, and sequential linked button-action peek on round Wear OS.
 * Prefers trusted TYPE_ACCESSIBILITY_OVERLAY when BottomButtonService is active,
 * falling back cleanly to TYPE_APPLICATION_OVERLAY.
 */
object ModeOverlayManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeRingView: ModeOverlayCanvasView? = null
    private var activeRingWm: WindowManager? = null
    private var activePillView: ModePillView? = null
    private var activePillWm: WindowManager? = null
    private var pendingShow: PendingShow? = null

    private data class PendingShow(
        val appCtx: Context,
        val winCtx: Context,
        val ringWm: WindowManager,
        val usedTrusted: Boolean,
        val ringWindowType: Int,
        val mode: ButtonMode,
        val config: ModeOverlayConfig,
        val steps: List<PeekStep>,
        val screenMinPx: Float,
        val screenHeightPx: Int
    )

    fun show(context: Context, mode: ButtonMode, config: ModeOverlayConfig = ModeStore.getOverlayConfig(context)) {
        val appCtx = context.applicationContext
        val a11ySvc = BottomButtonService.instance
        if (a11ySvc == null && !Settings.canDrawOverlays(appCtx)) return

        mainHandler.post {
            try {
                val winCtx: Context = a11ySvc ?: appCtx
                val primaryWm = winCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
                val fallbackWm = if (a11ySvc != null && Settings.canDrawOverlays(appCtx)) {
                    appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                } else null

                val dm = winCtx.resources.displayMetrics
                val screenMinPx = min(dm.widthPixels, dm.heightPixels).toFloat()
                val screenHeightPx = dm.heightPixels
                val steps = if (config.showActionPeek) buildPeekSteps(appCtx, mode) else emptyList()

                val existingRing = activeRingView
                val existingRingWm = activeRingWm
                if (existingRing != null && existingRingWm != null && existingRing.isAttachedToWindow) {
                    // Smooth interruption / handoff: coalesce to latest pending mode without abrupt removal
                    val usedTrusted = (a11ySvc != null && existingRingWm === primaryWm)
                    val ringWindowType = if (usedTrusted) {
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                    } else {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    }
                    pendingShow = PendingShow(
                        appCtx = appCtx,
                        winCtx = winCtx,
                        ringWm = existingRingWm,
                        usedTrusted = usedTrusted,
                        ringWindowType = ringWindowType,
                        mode = mode,
                        config = config,
                        steps = steps,
                        screenMinPx = screenMinPx,
                        screenHeightPx = screenHeightPx
                    )
                    existingRing.startHandoff(
                        targetColorArgb = mode.colorArgb,
                        onPillFade = { factor ->
                            activePillView?.setHandoffFade(factor)
                        },
                        onComplete = {
                            val next = pendingShow ?: return@startHandoff
                            pendingShow = null
                            if (activeRingView !== existingRing) return@startHandoff
                            removeActivePillOnly()
                            startModeOnRing(
                                ringView = existingRing,
                                pending = next,
                                seamlessFromHandoff = true
                            )
                        }
                    )
                    return@post
                }

                dismissNow()

                val ringView = ModeOverlayCanvasView(winCtx)
                val ringFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

                fun makeRingParams(windowType: Int) = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    windowType,
                    ringFlags,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    alpha = 1.0f
                    windowAnimations = 0
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }

                val usedTrusted: Boolean
                val ringWm: WindowManager
                val ringWindowType: Int
                if (a11ySvc != null) {
                    var addedTrusted = false
                    try {
                        primaryWm.addView(ringView, makeRingParams(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY))
                        addedTrusted = true
                    } catch (_: Throwable) {
                        addedTrusted = false
                    }
                    if (addedTrusted) {
                        usedTrusted = true
                        ringWm = primaryWm
                        ringWindowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                    } else if (fallbackWm != null) {
                        usedTrusted = false
                        ringWm = fallbackWm
                        ringWindowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        ringWm.addView(ringView, makeRingParams(ringWindowType))
                    } else {
                        return@post
                    }
                } else {
                    usedTrusted = false
                    ringWm = primaryWm
                    ringWindowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    ringWm.addView(ringView, makeRingParams(ringWindowType))
                }
                activeRingView = ringView
                activeRingWm = ringWm

                val initial = PendingShow(
                    appCtx = appCtx,
                    winCtx = winCtx,
                    ringWm = ringWm,
                    usedTrusted = usedTrusted,
                    ringWindowType = ringWindowType,
                    mode = mode,
                    config = config,
                    steps = steps,
                    screenMinPx = screenMinPx,
                    screenHeightPx = screenHeightPx
                )
                startModeOnRing(ringView = ringView, pending = initial, seamlessFromHandoff = false)
            } catch (_: Throwable) {
                dismissNow()
            }
        }
    }

    private fun startModeOnRing(
        ringView: ModeOverlayCanvasView,
        pending: PendingShow,
        seamlessFromHandoff: Boolean
    ) {
        val config = pending.config
        val mode = pending.mode
        val hasPeek = config.showActionPeek && pending.steps.isNotEmpty()
        val scale = (config.pillSizePct / 100f) * (pending.screenMinPx / 400f)

        var pillView: ModePillView? = null
        var centerY = 0
        var topY = (28f * (pending.screenMinPx / 400f)).roundToInt()

        if (config.showPill && mode.name.isNotBlank()) {
            val modeColorOpaque = Color.rgb(
                Color.red(mode.colorArgb),
                Color.green(mode.colorArgb),
                Color.blue(mode.colorArgb)
            )
            val bgAlphaInt = ((config.pillAlphaPct.coerceIn(20, 100) / 100f) * 255f).roundToInt()
            val lum = (0.299f * Color.red(modeColorOpaque) +
                0.587f * Color.green(modeColorOpaque) +
                0.114f * Color.blue(modeColorOpaque)) / 255f
            val contrastTextColor = if (lum > 0.58f) Color.rgb(10, 13, 18) else Color.WHITE
            val maxWidthPx = (pending.screenMinPx * 0.84f).roundToInt().coerceAtLeast(80)

            val pillCtx = if (pending.usedTrusted) pending.winCtx else pending.appCtx
            val pv = ModePillView(
                context = pillCtx,
                modeName = mode.name,
                modeColorOpaque = modeColorOpaque,
                contrastTextColor = contrastTextColor,
                bgAlphaInt = bgAlphaInt,
                scale = scale,
                maxWidthPx = maxWidthPx
            )

            // Measure base pill height so we can reserve the vertical travel range in one static window
            // (zero WindowManager.updateViewLayout calls during animation -> no SurfaceFlinger flicker)
            pv.measure(
                View.MeasureSpec.makeMeasureSpec(maxWidthPx, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(pending.screenHeightPx, View.MeasureSpec.AT_MOST)
            )
            val pillH = pv.pillHeightPx.coerceAtLeast(1)
            centerY = ((pending.screenHeightPx - pillH) / 2f).roundToInt()
            topY = (28f * (pending.screenMinPx / 400f)).roundToInt()
            val travelPx = if (hasPeek) (centerY - topY).coerceAtLeast(0) else 0
            pv.setTravelPx(travelPx)

            val pillFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                pending.ringWindowType,
                pillFlags,
                PixelFormat.TRANSLUCENT
            ).apply {
                alpha = 1.0f
                windowAnimations = 0
                if (hasPeek) {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = topY
                } else {
                    gravity = when (config.pillPosition) {
                        ModeOverlayConfig.POS_CENTER -> Gravity.CENTER
                        ModeOverlayConfig.POS_BOTTOM -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                        else -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    }
                    y = if (config.pillPosition == ModeOverlayConfig.POS_CENTER) {
                        0
                    } else {
                        (36f * (pending.screenMinPx / 400f)).roundToInt()
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            pending.ringWm.addView(pv, lp)
            activePillView = pv
            activePillWm = pending.ringWm
            pillView = pv
        }

        ringView.playSequence(
            colorArgb = mode.colorArgb,
            cfg = config,
            steps = pending.steps,
            hasPill = pillView != null,
            seamlessFromHandoff = seamlessFromHandoff,
            onPillUpdate = { alphaVal, scaleVal, dockProgress ->
                pillView?.setVisualState(alphaVal, scaleVal, dockProgress)
            },
            onEnd = { dismissNow() }
        )
    }

    private fun buildPeekSteps(context: Context, mode: ButtonMode): List<PeekStep> {
        val groups = listOf(
            -30f to listOf("top_double", "top_long"),
            0f to listOf("single", "double", "long"),
            30f to listOf("bottom_single", "bottom_double_tap", "bottom_triple_tap", "bottom_long"),
            null to listOf("toctoc")
        )
        val result = ArrayList<PeekStep>(4)
        for ((angleDeg, gestures) in groups) {
            val actions = ArrayList<PeekAction>(gestures.size)
            for (g in gestures) {
                val act = mode.mappings[g]
                if (!act.isNullOrBlank() && act != "none") {
                    actions.add(
                        PeekAction(
                            iconType = iconTypeForGesture(g),
                            label = Mapping.label(context, act)
                        )
                    )
                }
            }
            if (actions.isNotEmpty()) {
                result.add(PeekStep(angleDeg = angleDeg, actions = actions))
            }
        }
        return result
    }

    private fun iconTypeForGesture(gesture: String): Int = when (gesture) {
        "single", "bottom_single" -> PeekIconType.SINGLE
        "double", "top_double", "bottom_double_tap" -> PeekIconType.DOUBLE
        "bottom_triple_tap" -> PeekIconType.TRIPLE
        "long", "top_long", "bottom_long" -> PeekIconType.LONG
        "toctoc" -> PeekIconType.WRIST
        else -> PeekIconType.SINGLE
    }

    private fun removeActivePillOnly() {
        val pill = activePillView
        val pillWm = activePillWm
        activePillView = null
        activePillWm = null
        if (pill != null) {
            try {
                pillWm?.removeViewImmediate(pill)
            } catch (_: Throwable) {
                try {
                    pillWm?.removeView(pill)
                } catch (_: Throwable) {}
            }
        }
    }

    private fun dismissNow() {
        pendingShow = null
        val ring = activeRingView
        val ringWm = activeRingWm
        activeRingView = null
        activeRingWm = null
        ring?.stop()
        removeActivePillOnly()
        if (ring != null) {
            try {
                ringWm?.removeViewImmediate(ring)
            } catch (_: Throwable) {
                try {
                    ringWm?.removeView(ring)
                } catch (_: Throwable) {}
            }
        }
    }
}

private object PeekIconType {
    const val SINGLE = 0
    const val DOUBLE = 1
    const val TRIPLE = 2
    const val LONG = 3
    const val WRIST = 4
}

data class PeekAction(
    val iconType: Int,
    val label: String
)

data class PeekStep(
    val angleDeg: Float?,
    val actions: List<PeekAction>
)

/**
 * Software-rendered pill writing exact 0xAARRGGBB pixels via PorterDuff.Mode.SRC
 * so 100% opacity produces completely solid, non-blended background pixels.
 */
private class ModePillView(
    context: Context,
    private val modeName: String,
    private val modeColorOpaque: Int,
    private val contrastTextColor: Int,
    private val bgAlphaInt: Int,
    scale: Float,
    private val maxWidthPx: Int
) : View(context) {

    private val padH: Float = max(8f, 18f * scale)
    private val padV: Float = max(4f, 8f * scale)
    private var fadeEnv: Float = 0f
    private var currentAlpha: Float = 0f
    private var currentScale: Float = 0.85f
    private var currentDockProgress: Float = 0f
    private var travelPx: Int = 0
    private var handoffBaseAlpha: Float = 1f
    private var handoffBaseScale: Float = 1f
    private var handoffBaseDock: Float = 0f

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = 15f * scale
        val maxTextW = (maxWidthPx - padH * 2f).coerceAtLeast(24f)
        while (textSize > 9f && measureText(modeName) > maxTextW) {
            textSize *= 0.9f
        }
    }

    private val pillWidthPx: Int = run {
        val textW = textPaint.measureText(modeName)
        (textW + padH * 2f).roundToInt().coerceIn(1, maxWidthPx)
    }

    val pillHeightPx: Int = run {
        val fm = textPaint.fontMetrics
        val textH = fm.descent - fm.ascent
        (textH + padV * 2f).roundToInt().coerceAtLeast(1)
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
    }

    private val pillRect = RectF()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        alpha = 1f
    }

    fun setTravelPx(px: Int) {
        travelPx = px.coerceAtLeast(0)
        requestLayout()
    }

    fun setVisualState(alphaVal: Float, scaleVal: Float, dockProgress: Float) {
        val nextAlpha = alphaVal.coerceIn(0f, 1f)
        val nextDock = dockProgress.coerceIn(0f, 1f)
        val changed = (nextAlpha != fadeEnv) || (scaleVal != currentScale) || (nextDock != currentDockProgress)
        currentAlpha = nextAlpha
        currentScale = scaleVal
        currentDockProgress = nextDock
        handoffBaseAlpha = currentAlpha
        handoffBaseScale = currentScale
        handoffBaseDock = currentDockProgress
        fadeEnv = currentAlpha
        if (changed) invalidate()
    }

    fun setHandoffFade(factor: Float) {
        val f = factor.coerceIn(0f, 1f)
        val nextAlpha = handoffBaseAlpha * f
        val nextScale = handoffBaseScale * (0.90f + 0.10f * f)
        if (fadeEnv != nextAlpha || currentScale != nextScale) {
            fadeEnv = nextAlpha
            currentScale = nextScale
            currentDockProgress = handoffBaseDock
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(pillWidthPx, pillHeightPx + travelPx)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = pillWidthPx.toFloat()
        val h = pillHeightPx.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        val effBgAlpha = (bgAlphaInt * fadeEnv).roundToInt().coerceIn(0, 255)
        val effTextAlpha = (255f * fadeEnv).roundToInt().coerceIn(0, 255)
        if (effBgAlpha <= 0 && effTextAlpha <= 0) return

        val yOffset = travelPx * (1f - currentDockProgress)
        val cx = w / 2f
        val cy = yOffset + h / 2f

        // Scale vector geometry in Canvas before software rasterization -> crisp text at any scale
        canvas.save()
        canvas.scale(currentScale, currentScale, cx, cy)

        bgPaint.color = Color.argb(
            effBgAlpha,
            Color.red(modeColorOpaque),
            Color.green(modeColorOpaque),
            Color.blue(modeColorOpaque)
        )
        pillRect.set(0f, yOffset, w, yOffset + h)
        canvas.drawRoundRect(pillRect, h / 2f, h / 2f, bgPaint)

        textPaint.color = Color.argb(
            effTextAlpha,
            Color.red(contrastTextColor),
            Color.green(contrastTextColor),
            Color.blue(contrastTextColor)
        )
        val fm = textPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(modeName, cx, baseline, textPaint)

        canvas.restore()
    }
}

/**
 * Custom canvas view that renders the 4 approved futuristic perimeter ring animations
 * plus the linked pointer and staggered button-action peek, driven by real wall-clock
 * uptimeMillis (immune to system Animator Duration Scale).
 */
class ModeOverlayCanvasView(context: Context) : View(context) {

    companion object {
        private const val HANDOFF_EXIT_MS = 140f
        private const val PILL_ENTER_MS = 220f
        private const val PILL_DOCK_MS = 260f
        private const val DOCK_PEEK_OVERLAP_MS = 60f
        private const val BUTTON_OVERLAP_MS = 180f
        private const val OUTRO_MS = 220f
        private const val ROW_ENTER_DELAY_MS = 50f
        private const val ROW_ENTER_DUR_MS = 160f
        private const val ROW_EXIT_DELAY_MS = 40f
        private const val ROW_EXIT_DUR_MS = 130f
    }

    private var modeColor: Int = 0xFFFF5500.toInt()
    private var config: ModeOverlayConfig = ModeOverlayConfig()
    private var steps: List<PeekStep> = emptyList()
    private var hasPill: Boolean = true
    private var seamlessFromHandoff: Boolean = false

    private var progress: Float = 1f
    private var elapsedMs: Float = 0f
    private var totalDurMs: Float = 1000f
    private var peekStartMs: Float = 0f
    private var stepDurMs: Float = 1000f
    private var overlapMs: Float = 0f
    private var stepStrideMs: Float = 1000f
    private var outroStartMs: Float = 1000f
    private var hasPeek: Boolean = false

    private var startUptimeMs: Long = 0L
    private var isPlaying: Boolean = false

    // Handoff state
    private var inHandoff: Boolean = false
    private var handoffStartUptimeMs: Long = 0L
    private var handoffFromColor: Int = modeColor
    private var handoffToColor: Int = modeColor
    private var handoffFrozenElapsedMs: Float = 0f
    private var onHandoffPillFade: ((Float) -> Unit)? = null
    private var onHandoffComplete: (() -> Unit)? = null

    private var onPillUpdateCallback: ((alpha: Float, scale: Float, dockProgress: Float) -> Unit)? = null
    private var onEndCallback: (() -> Unit)? = null

    private val wristDrawable: Drawable? by lazy {
        try {
            context.getDrawable(R.drawable.ic_wrist_gesture)?.mutate()
        } catch (_: Throwable) {
            null
        }
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!isPlaying) return
            val now = SystemClock.uptimeMillis()

            if (inHandoff) {
                val hElapsed = (now - handoffStartUptimeMs).toFloat()
                val ht = (hElapsed / HANDOFF_EXIT_MS).coerceIn(0f, 1f)
                modeColor = lerpColor(handoffFromColor, handoffToColor, easeOutCubic(ht))
                onHandoffPillFade?.invoke(1f - ht)
                invalidate()
                if (ht < 1f) {
                    postOnAnimation(this)
                } else {
                    inHandoff = false
                    val cb = onHandoffComplete
                    onHandoffComplete = null
                    onHandoffPillFade = null
                    cb?.invoke()
                }
                return
            }

            elapsedMs = (now - startUptimeMs).toFloat()
            progress = (elapsedMs / totalDurMs).coerceIn(0f, 1f)
            updatePillForElapsed(elapsedMs)
            invalidate()

            if (progress < 1f) {
                postOnAnimation(this)
            } else {
                isPlaying = false
                onEndCallback?.invoke()
            }
        }
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val pointerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val pointerPath = Path()
    private val pointerDrawnPath = Path()
    private val pointerMeasure = PathMeasure()
    private val pointerTipPos = FloatArray(2)
    private val arcRect = RectF()
    private val cardRect = RectF()
    private val barRect = RectF()
    private val sweepMatrix = Matrix()

    fun play(
        colorArgb: Int,
        cfg: ModeOverlayConfig,
        onFrame: ((Float) -> Unit)? = null,
        onEnd: (() -> Unit)? = null
    ) {
        playSequence(
            colorArgb = colorArgb,
            cfg = cfg,
            steps = emptyList(),
            hasPill = true,
            seamlessFromHandoff = false,
            onPillUpdate = { alpha, scale, _ ->
                onFrame?.invoke(progress)
                if (alpha < 0f && scale < 0f) Unit
            },
            onEnd = onEnd
        )
    }

    fun playSequence(
        colorArgb: Int,
        cfg: ModeOverlayConfig,
        steps: List<PeekStep>,
        hasPill: Boolean,
        seamlessFromHandoff: Boolean,
        onPillUpdate: ((alpha: Float, scale: Float, dockProgress: Float) -> Unit)? = null,
        onEnd: (() -> Unit)? = null
    ) {
        stop()
        modeColor = Color.rgb(Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
        config = cfg
        this.steps = steps
        this.hasPill = hasPill
        this.seamlessFromHandoff = seamlessFromHandoff
        this.onPillUpdateCallback = onPillUpdate
        this.onEndCallback = onEnd

        hasPeek = cfg.showActionPeek && steps.isNotEmpty()
        if (hasPeek) {
            val enterMs = if (hasPill) PILL_ENTER_MS else 0f
            val dockMs = if (hasPill) PILL_DOCK_MS else 0f
            peekStartMs = if (hasPill) (enterMs + dockMs - DOCK_PEEK_OVERLAP_MS) else 60f
            stepDurMs = cfg.peekPerButtonMs.coerceIn(500, 2000).toFloat()
            overlapMs = if (steps.size > 1) min(BUTTON_OVERLAP_MS, stepDurMs * 0.28f) else 0f
            stepStrideMs = stepDurMs - overlapMs
            outroStartMs = peekStartMs + (steps.size - 1) * stepStrideMs + stepDurMs
            totalDurMs = outroStartMs + OUTRO_MS
        } else {
            totalDurMs = cfg.durationMs.toFloat().coerceIn(350f, 3000f)
            outroStartMs = totalDurMs * 0.88f
            peekStartMs = totalDurMs
        }

        progress = 0f
        elapsedMs = 0f
        startUptimeMs = SystemClock.uptimeMillis()
        isPlaying = true
        updatePillForElapsed(0f)
        postOnAnimation(frameRunnable)
    }

    fun startHandoff(
        targetColorArgb: Int,
        onPillFade: (Float) -> Unit,
        onComplete: () -> Unit
    ) {
        val targetOpaque = Color.rgb(
            Color.red(targetColorArgb),
            Color.green(targetColorArgb),
            Color.blue(targetColorArgb)
        )
        onHandoffPillFade = onPillFade
        onHandoffComplete = onComplete

        if (inHandoff) {
            // Coalesce rapid switches: update target color in place without restarting timer
            handoffToColor = targetOpaque
            return
        }

        handoffFromColor = modeColor
        handoffToColor = targetOpaque
        handoffFrozenElapsedMs = elapsedMs
        handoffStartUptimeMs = SystemClock.uptimeMillis()
        inHandoff = true
        if (!isPlaying) {
            isPlaying = true
            postOnAnimation(frameRunnable)
        }
    }

    fun stop() {
        isPlaying = false
        inHandoff = false
        removeCallbacks(frameRunnable)
        onPillUpdateCallback = null
        onEndCallback = null
        onHandoffPillFade = null
        onHandoffComplete = null
    }

    private fun updatePillForElapsed(ms: Float) {
        val cb = onPillUpdateCallback ?: return
        if (!hasPeek) {
            val fadeIn = if (ms < 110f) (ms / 110f).coerceIn(0f, 1f) else 1f
            val fadeOut = if (progress > 0.88f) ((1f - (progress - 0.88f) / 0.12f)).coerceIn(0f, 1f) else 1f
            val scaleIn = if (progress < 0.08f) 0.94f + (progress / 0.08f) * 0.06f else 1f
            cb.invoke(min(fadeIn, fadeOut), scaleIn, 0f)
            return
        }

        // With Action Peek:
        // 1. Entrance at center (0..PILL_ENTER_MS): scale 0.85 -> 1.0, fade-in 0 -> 1
        // 2. Dock to top (PILL_ENTER_MS..PILL_ENTER_MS + PILL_DOCK_MS): slide center -> top, scale 1.0 -> 0.78
        // 3. Outro (outroStartMs..totalDurMs): fade out 1 -> 0
        val dockStart = PILL_ENTER_MS
        val dockEnd = PILL_ENTER_MS + PILL_DOCK_MS
        val dockT = ((ms - dockStart) / PILL_DOCK_MS).coerceIn(0f, 1f)
        val dockEase = easeInOutCubic(dockT)

        val alphaIn = (ms / 140f).coerceIn(0f, 1f)
        val alphaOut = if (ms > outroStartMs) {
            (1f - (ms - outroStartMs) / OUTRO_MS).coerceIn(0f, 1f)
        } else {
            1f
        }
        val pillAlpha = min(alphaIn, alphaOut)

        val pillScale = when {
            ms < dockStart -> {
                val u = easeOutCubic((ms / PILL_ENTER_MS).coerceIn(0f, 1f))
                0.85f + 0.15f * u
            }
            ms < dockEnd -> {
                1.0f - 0.22f * dockEase
            }
            ms > outroStartMs -> {
                val u = ((ms - outroStartMs) / OUTRO_MS).coerceIn(0f, 1f)
                0.78f * (1f - 0.06f * u)
            }
            else -> 0.78f
        }

        cb.invoke(pillAlpha, pillScale, dockEase)
    }

    private fun withAlpha(color: Int, alphaFloat: Float): Int {
        val a = (alphaFloat.coerceIn(0f, 1f) * 255f).roundToInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        if (!inHandoff && progress >= 1f) return

        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f
        val thickPct = config.thicknessPct / 100f
        val maxAlpha = config.intensityPct / 100f

        val effElapsed = if (inHandoff) handoffFrozenElapsedMs else elapsedMs
        // Continuous ring phase: during peek, cycle smoothly at ~1000ms rhythm so ring never stalls or flickers
        val ringCycleMs = config.durationMs.toFloat().coerceIn(450f, 2500f)
        val ringT = if (hasPeek) {
            ((effElapsed % ringCycleMs) / ringCycleMs).coerceIn(0f, 1f)
        } else {
            (effElapsed / totalDurMs).coerceIn(0f, 1f)
        }

        val env = if (inHandoff) {
            1f
        } else if (hasPeek) {
            val inEnv = if (seamlessFromHandoff) 1f else (effElapsed / 140f).coerceIn(0f, 1f)
            val outEnv = if (effElapsed > outroStartMs) {
                ((1f - (effElapsed - outroStartMs) / OUTRO_MS).coerceIn(0f, 1f)).pow(1.25f)
            } else 1f
            min(inEnv, outEnv)
        } else {
            val inEnv = if (seamlessFromHandoff) 1f else if (ringT < 0.14f) ringT / 0.14f else 1f
            val outEnv = if (ringT > 0.72f) ((1f - (ringT - 0.72f) / 0.28f).coerceIn(0f, 1f)).pow(1.25f) else 1f
            min(inEnv, outEnv)
        }
        val a = env * maxAlpha

        val speed = config.speedPct / 100f
        when (config.style) {
            ModeOverlayConfig.STYLE_BREATHING -> drawBreathing(canvas, cx, cy, r, ringT * speed, thickPct, a)
            ModeOverlayConfig.STYLE_ORBITAL -> drawOrbital(canvas, cx, cy, r, (ringT * speed).coerceAtMost(1f), thickPct, a)
            ModeOverlayConfig.STYLE_DUALWAVE -> drawDualWave(canvas, cx, cy, r, (ringT * speed).coerceAtMost(1f), thickPct, maxAlpha * env, a)
            ModeOverlayConfig.STYLE_TWINARC -> drawTwinArc(canvas, cx, cy, r, ringT * speed, thickPct, a)
            else -> drawBreathing(canvas, cx, cy, r, ringT * speed, thickPct, a)
        }

        if (hasPeek) {
            val handoffFade = if (inHandoff) {
                val ht = ((SystemClock.uptimeMillis() - handoffStartUptimeMs) / HANDOFF_EXIT_MS).coerceIn(0f, 1f)
                1f - ht
            } else 1f
            drawPeekSequence(canvas, cx, cy, r, effElapsed, handoffFade)
        }
    }

    private fun drawPeekSequence(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        ms: Float,
        handoffFade: Float
    ) {
        if (ms < peekStartMs || handoffFade <= 0.01f) return

        val outroAlpha = if (ms > outroStartMs) {
            (1f - (ms - outroStartMs) / OUTRO_MS).coerceIn(0f, 1f)
        } else 1f
        val globalEnv = outroAlpha * handoffFade
        if (globalEnv <= 0.01f) return

        val scale = r / 200f
        val peekCenterY = cy

        // Determine active step(s) and pointer interpolation
        var activeIdx = -1
        for (i in steps.indices) {
            val sStart = peekStartMs + i * stepStrideMs
            val sEnd = if (i == steps.lastIndex) totalDurMs else sStart + stepDurMs
            if (ms in sStart..sEnd) {
                activeIdx = i
                break
            }
        }
        if (activeIdx == -1) return

        // Measure actual text width of this step so the pointer starts right beside the actions
        val contentLeft = cx - r * 0.78f
        val maxContentRight = cx + r * 0.42f
        val iconSlotW = 30f * scale
        val iconGap = 10f * scale
        val textStartX = contentLeft + iconSlotW + iconGap
        val maxAvailTextW = (maxContentRight - textStartX).coerceAtLeast(48f)
        val activeStep = steps[activeIdx]
        val stepTextSize = computeStepTextSize(activeStep.actions, maxAvailTextW, scale)
        labelPaint.textSize = stepTextSize
        var maxRowTextW = 0f
        for (act in activeStep.actions) {
            val ell = TextUtils.ellipsize(act.label, labelPaint, maxAvailTextW, TextUtils.TruncateAt.END).toString()
            maxRowTextW = max(maxRowTextW, labelPaint.measureText(ell))
        }
        val pointerStartX = (textStartX + maxRowTextW + 14f * scale)
            .coerceIn(cx - r * 0.08f, cx + r * 0.46f)
        val edgeRadius = r * 0.93f

        drawLinkedPointer(
            canvas = canvas,
            cx = cx,
            cy = cy,
            peekCenterY = peekCenterY,
            r = r,
            scale = scale,
            ms = ms,
            pointerStartX = pointerStartX,
            edgeRadius = edgeRadius,
            globalEnv = globalEnv
        )

        // Draw active step(s) (during overlap, outgoing and incoming may crossfade)
        for (i in steps.indices) {
            val sStart = peekStartMs + i * stepStrideMs
            val sEnd = if (i == steps.lastIndex) totalDurMs else sStart + stepDurMs
            if (ms < sStart || ms > sEnd) continue

            val step = steps[i]
            val localMs = ms - sStart
            val isLast = (i == steps.lastIndex)

            if (step.angleDeg == null) {
                drawToctocStep(
                    canvas = canvas,
                    cx = cx,
                    peekCenterY = peekCenterY,
                    r = r,
                    scale = scale,
                    step = step,
                    localMs = localMs,
                    isLast = isLast,
                    globalEnv = globalEnv
                )
            } else {
                drawButtonStep(
                    canvas = canvas,
                    cx = cx,
                    peekCenterY = peekCenterY,
                    r = r,
                    scale = scale,
                    step = step,
                    localMs = localMs,
                    isLast = isLast,
                    globalEnv = globalEnv
                )
            }
        }
    }

    private fun drawLinkedPointer(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        peekCenterY: Float,
        r: Float,
        scale: Float,
        ms: Float,
        pointerStartX: Float,
        edgeRadius: Float,
        globalEnv: Float
    ) {
        // Check if we are in an overlap between two steps
        var pointerAngle: Float? = null
        var lineProgress = 1f
        var pointerAlpha = 1f

        var matchedOverlap = false
        for (i in 0 until steps.size - 1) {
            val nextStart = peekStartMs + (i + 1) * stepStrideMs
            val prevEnd = peekStartMs + i * stepStrideMs + stepDurMs
            if (ms in nextStart..prevEnd && overlapMs > 0f) {
                val u = ((ms - nextStart) / overlapMs).coerceIn(0f, 1f)
                val eased = easeInOutCubic(u)
                val a1 = steps[i].angleDeg
                val a2 = steps[i + 1].angleDeg
                if (a1 != null && a2 != null) {
                    pointerAngle = a1 + (a2 - a1) * eased
                    lineProgress = 1f
                    pointerAlpha = 1f
                    matchedOverlap = true
                } else if (a1 != null && a2 == null) {
                    pointerAngle = a1
                    lineProgress = 1f - eased * 0.4f
                    pointerAlpha = 1f - eased
                    matchedOverlap = true
                } else if (a1 == null && a2 != null) {
                    pointerAngle = a2
                    lineProgress = eased
                    pointerAlpha = eased
                    matchedOverlap = true
                }
                break
            }
        }

        if (!matchedOverlap) {
            for (i in steps.indices) {
                val sStart = peekStartMs + i * stepStrideMs
                val sEnd = if (i == steps.lastIndex) totalDurMs else sStart + stepDurMs
                if (ms in sStart..sEnd) {
                    val ang = steps[i].angleDeg ?: return
                    pointerAngle = ang
                    val localMs = ms - sStart
                    val drawDur = 180f
                    lineProgress = easeOutCubic((localMs / drawDur).coerceIn(0f, 1f))
                    pointerAlpha = (localMs / 100f).coerceIn(0f, 1f)
                    break
                }
            }
        }

        val angleDeg = pointerAngle ?: return
        val effAlpha = pointerAlpha * globalEnv
        if (effAlpha <= 0.01f) return

        val rad = Math.toRadians(angleDeg.toDouble())
        val targetX = (cx + cos(rad) * edgeRadius).toFloat()
        val targetY = (cy + sin(rad) * edgeRadius).toFloat()

        val startX = pointerStartX
        val startY = peekCenterY + (targetY - peekCenterY) * 0.14f
        val elbowX = startX + (targetX - startX) * 0.34f
        val elbowY = targetY

        pointerPath.reset()
        pointerPath.moveTo(startX, startY)
        val dx = elbowX - startX
        val dy = elbowY - startY
        val d1 = hypot(dx, dy)
        val d2 = abs(targetX - elbowX)
        if (abs(dy) > 2f * scale && d1 > 2f && d2 > 2f) {
            val cornerR = min(26f * scale, min(d1 * 0.46f, d2 * 0.46f))
            val p1x = elbowX - (dx / d1) * cornerR
            val p1y = elbowY - (dy / d1) * cornerR
            val p2x = elbowX + cornerR
            pointerPath.lineTo(p1x, p1y)
            pointerPath.quadTo(elbowX, elbowY, p2x, elbowY)
        }
        pointerPath.lineTo(targetX, targetY)

        pointerMeasure.setPath(pointerPath, false)
        val totalLen = pointerMeasure.length.coerceAtLeast(1f)
        val drawnLen = (totalLen * lineProgress).coerceIn(0f, totalLen)
        pointerDrawnPath.reset()
        pointerMeasure.getSegment(0f, drawnLen, pointerDrawnPath, true)
        pointerMeasure.getPosTan(drawnLen, pointerTipPos, null)
        val endX = pointerTipPos[0]
        val endY = pointerTipPos[1]

        // Dark outer halo for contrast on any watchface
        pointerLinePaint.strokeWidth = 6.2f * scale
        pointerLinePaint.color = withAlpha(Color.BLACK, effAlpha * 0.55f)
        canvas.drawPath(pointerDrawnPath, pointerLinePaint)

        // Bold mode-colored pointer line
        pointerLinePaint.strokeWidth = 3.5f * scale
        pointerLinePaint.color = withAlpha(modeColor, effAlpha * 0.96f)
        canvas.drawPath(pointerDrawnPath, pointerLinePaint)

        // Prominent glowing pointer dot at watch edge
        val glowR = 14.5f * scale
        fillPaint.shader = RadialGradient(
            endX, endY, glowR,
            intArrayOf(
                withAlpha(modeColor, effAlpha * 0.92f),
                withAlpha(modeColor, effAlpha * 0.42f),
                withAlpha(modeColor, 0f)
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(endX, endY, glowR, fillPaint)
        fillPaint.shader = null

        fillPaint.color = withAlpha(modeColor, effAlpha)
        canvas.drawCircle(endX, endY, 6.2f * scale, fillPaint)

        fillPaint.color = withAlpha(Color.WHITE, effAlpha)
        canvas.drawCircle(endX, endY, 3.8f * scale, fillPaint)
    }

    private fun computeStepTextSize(actions: List<PeekAction>, maxAvailW: Float, scale: Float): Float {
        var size = if (actions.size <= 2) 20f * scale else 18f * scale
        val minSize = 13.5f * scale
        while (size > minSize) {
            labelPaint.textSize = size
            val fitsAll = actions.all { labelPaint.measureText(it.label) <= maxAvailW }
            if (fitsAll) break
            size *= 0.92f
        }
        return size.coerceAtLeast(minSize)
    }

    private fun drawButtonStep(
        canvas: Canvas,
        cx: Float,
        peekCenterY: Float,
        r: Float,
        scale: Float,
        step: PeekStep,
        localMs: Float,
        isLast: Boolean,
        globalEnv: Float
    ) {
        val n = step.actions.size
        val rowH = if (n <= 2) 38f * scale else 33f * scale
        val contentLeft = cx - r * 0.78f
        val contentRight = cx + r * 0.42f
        val contentW = contentRight - contentLeft
        val totalH = n * rowH
        val contentTop = peekCenterY - totalH / 2f

        val exitTotalSpan = (n - 1) * ROW_EXIT_DELAY_MS + ROW_EXIT_DUR_MS
        val exitStartBase = if (isLast) Float.MAX_VALUE else max(180f, stepDurMs - exitTotalSpan)

        // Soft edge-free radial scrim behind text (no box, no border)
        val scrimAlpha = easeOutCubic((localMs / 150f).coerceIn(0f, 1f)) *
            (if (!isLast && localMs > exitStartBase) 1f - ((localMs - exitStartBase) / exitTotalSpan).coerceIn(0f, 1f) else 1f) *
            globalEnv
        if (scrimAlpha <= 0.01f) return
        val scrimR = max(contentW * 0.68f, totalH * 0.95f)
        fillPaint.shader = RadialGradient(
            cx - r * 0.14f, peekCenterY, scrimR,
            intArrayOf(
                withAlpha(Color.rgb(6, 8, 12), scrimAlpha * 0.70f),
                withAlpha(Color.rgb(6, 8, 12), scrimAlpha * 0.40f),
                withAlpha(Color.rgb(6, 8, 12), 0f)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx - r * 0.14f, peekCenterY, scrimR, fillPaint)
        fillPaint.shader = null

        // Staggered rows across full width with larger readable typography
        val iconSlotW = 30f * scale
        val textStartX = contentLeft + iconSlotW + 10f * scale
        val availTextW = (contentW - iconSlotW - 10f * scale).coerceAtLeast(48f)
        labelPaint.textSize = computeStepTextSize(step.actions, availTextW, scale)
        val fm = labelPaint.fontMetrics
        val textOffsetY = -(fm.ascent + fm.descent) / 2f

        for (j in 0 until n) {
            val enterStart = j * ROW_ENTER_DELAY_MS
            val enterU = ((localMs - enterStart) / ROW_ENTER_DUR_MS).coerceIn(0f, 1f)
            if (enterU <= 0f) continue
            val enterEased = easeOutCubic(enterU)

            val exitU = if (!isLast) {
                val rExitStart = max(enterStart + ROW_ENTER_DUR_MS + 30f, exitStartBase + j * ROW_EXIT_DELAY_MS)
                ((localMs - rExitStart) / ROW_EXIT_DUR_MS).coerceIn(0f, 1f)
            } else 0f
            val exitEased = easeInCubic(exitU)

            val rowAlpha = (enterEased * (1f - exitEased)) * globalEnv
            if (rowAlpha <= 0.01f) continue

            val slideY = (1f - enterEased) * (8f * scale) - exitEased * (6f * scale)
            val rowScale = (0.94f + 0.06f * enterEased) * (1f - 0.05f * exitEased)

            val rowCy = contentTop + rowH * (j + 0.5f) + slideY
            val iconCx = contentLeft + iconSlotW / 2f

            canvas.save()
            canvas.scale(rowScale, rowScale, contentLeft + contentW / 2f, rowCy)

            drawGestureIcon(
                canvas = canvas,
                iconType = step.actions[j].iconType,
                cx = iconCx,
                cy = rowCy,
                scale = scale,
                alpha = rowAlpha
            )

            labelPaint.color = withAlpha(Color.WHITE, rowAlpha)
            labelPaint.setShadowLayer(4f * scale, 0f, 1f * scale, withAlpha(Color.BLACK, rowAlpha * 0.85f))
            val ellipsized = TextUtils.ellipsize(
                step.actions[j].label,
                labelPaint,
                availTextW,
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(ellipsized, textStartX, rowCy + textOffsetY, labelPaint)
            labelPaint.clearShadowLayer()

            canvas.restore()
        }
    }

    private fun drawToctocStep(
        canvas: Canvas,
        cx: Float,
        peekCenterY: Float,
        r: Float,
        scale: Float,
        step: PeekStep,
        localMs: Float,
        isLast: Boolean,
        globalEnv: Float
    ) {
        val enterU = easeOutCubic((localMs / 170f).coerceIn(0f, 1f))
        val exitU = if (!isLast) {
            val exitStart = max(200f, stepDurMs - 150f)
            easeInCubic(((localMs - exitStart) / 150f).coerceIn(0f, 1f))
        } else 0f

        val env = (enterU * (1f - exitU)) * globalEnv
        if (env <= 0.01f) return

        val badgeScale = (0.90f + 0.10f * enterU) * (1f - 0.06f * exitU)
        val action = step.actions.firstOrNull() ?: return

        val iconSize = (28f * scale).roundToInt().coerceAtLeast(14)
        val textH = 18f * scale
        val gap = 8f * scale
        val totalH = iconSize + gap + textH
        val top = peekCenterY - totalH / 2f

        canvas.save()
        canvas.scale(badgeScale, badgeScale, cx, peekCenterY)

        // Soft radial scrim, no box or border
        val scrimR = r * 0.62f
        fillPaint.shader = RadialGradient(
            cx, peekCenterY, scrimR,
            intArrayOf(
                withAlpha(Color.rgb(6, 8, 12), env * 0.68f),
                withAlpha(Color.rgb(6, 8, 12), env * 0.35f),
                withAlpha(Color.rgb(6, 8, 12), 0f)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, peekCenterY, scrimR, fillPaint)
        fillPaint.shader = null

        val d = wristDrawable
        if (d != null) {
            val iLeft = (cx - iconSize / 2f).roundToInt()
            val iTop = top.roundToInt()
            d.setBounds(iLeft, iTop, iLeft + iconSize, iTop + iconSize)
            d.alpha = (env * 255f).roundToInt().coerceIn(0, 255)
            d.draw(canvas)
        }

        labelPaint.textSize = 13.8f * scale
        labelPaint.color = withAlpha(Color.WHITE, env)
        labelPaint.setShadowLayer(4f * scale, 0f, 1f * scale, withAlpha(Color.BLACK, env * 0.85f))
        val availW = (r * 1.48f).coerceAtLeast(48f)
        val ellipsized = TextUtils.ellipsize(
            action.label,
            labelPaint,
            availW,
            TextUtils.TruncateAt.END
        ).toString()
        val textW = labelPaint.measureText(ellipsized)
        val fm = labelPaint.fontMetrics
        val textCy = top + iconSize + gap + textH / 2f
        val baseline = textCy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(ellipsized, cx - textW / 2f, baseline, labelPaint)
        labelPaint.clearShadowLayer()

        canvas.restore()
    }

    private fun drawGestureIcon(
        canvas: Canvas,
        iconType: Int,
        cx: Float,
        cy: Float,
        scale: Float,
        alpha: Float
    ) {
        iconPaint.color = withAlpha(modeColor, alpha)
        val dotR = 3.6f * scale
        val spacing = 9.0f * scale
        when (iconType) {
            PeekIconType.SINGLE -> {
                canvas.drawCircle(cx, cy, dotR, iconPaint)
            }
            PeekIconType.DOUBLE -> {
                canvas.drawCircle(cx - spacing * 0.5f, cy, dotR, iconPaint)
                canvas.drawCircle(cx + spacing * 0.5f, cy, dotR, iconPaint)
            }
            PeekIconType.TRIPLE -> {
                canvas.drawCircle(cx - spacing, cy, dotR, iconPaint)
                canvas.drawCircle(cx, cy, dotR, iconPaint)
                canvas.drawCircle(cx + spacing, cy, dotR, iconPaint)
            }
            PeekIconType.LONG -> {
                val halfW = 9.8f * scale
                val halfH = 3.1f * scale
                barRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
                canvas.drawRoundRect(barRect, halfH, halfH, iconPaint)
            }
        }
    }

    private fun lerpColor(from: Int, to: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * f).roundToInt().coerceIn(0, 255)
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * f).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * f).roundToInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun easeOutCubic(t: Float): Float {
        val inv = 1f - t.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun easeInCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * x
    }

    private fun easeInOutCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
    }

    private fun drawBreathing(canvas: Canvas, cx: Float, cy: Float, r: Float, t: Float, thickPct: Float, a: Float) {
        val pulse = sin(t * PI.toFloat() * 2.2f) * 0.045f
        val innerR = (r * (1f - thickPct - pulse)).coerceIn(r * 0.15f, r * 0.96f)
        val startStop = (innerR / r).coerceIn(0.05f, 0.95f)
        val mid1 = startStop + (1f - startStop) * 0.45f
        val mid2 = startStop + (1f - startStop) * 0.85f

        fillPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                withAlpha(modeColor, 0f),
                withAlpha(modeColor, 0f),
                withAlpha(modeColor, a * 0.55f),
                withAlpha(modeColor, a),
                withAlpha(modeColor, a)
            ),
            floatArrayOf(0f, startStop, mid1, mid2, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null
    }

    private fun drawOrbital(canvas: Canvas, cx: Float, cy: Float, r: Float, t: Float, thickPct: Float, a: Float) {
        val sweepDeg = min(1f, t / 0.65f) * 360f
        val startDeg = -90f
        val ringW = r * thickPct

        val innerStop = ((r - ringW * 1.4f) / r).coerceIn(0.1f, 0.95f)
        fillPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(withAlpha(modeColor, 0f), withAlpha(modeColor, 0f), withAlpha(modeColor, a * 0.65f)),
            floatArrayOf(0f, innerStop, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null

        val arcR = r - ringW * 0.35f
        arcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        strokePaint.color = withAlpha(modeColor, a)
        strokePaint.strokeWidth = ringW * 0.55f
        canvas.drawArc(arcRect, startDeg, sweepDeg, false, strokePaint)

        val tipRad = Math.toRadians((startDeg + sweepDeg).toDouble())
        val tx = (cx + cos(tipRad) * arcR).toFloat()
        val ty = (cy + sin(tipRad) * arcR).toFloat()
        fillPaint.color = withAlpha(Color.WHITE, a)
        canvas.drawCircle(tx, ty, r * 0.025f, fillPaint)
    }

    private fun drawDualWave(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        t: Float,
        thickPct: Float,
        maxAlpha: Float,
        a: Float
    ) {
        val delays = floatArrayOf(0f, 0.22f)
        for (delay in delays) {
            val wt = (t - delay) / (1f - delay)
            if (wt <= 0f || wt >= 1f) continue
            val wa = sin(wt * PI.toFloat()) * maxAlpha
            val rad = r - wt * (r * thickPct * 1.6f)
            strokePaint.color = withAlpha(modeColor, wa)
            strokePaint.strokeWidth = max(2f, (1f - wt) * (r * 0.07f))
            canvas.drawCircle(cx, cy, rad, strokePaint)
        }
        val innerStop = (1f - thickPct).coerceIn(0.1f, 0.95f)
        fillPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(withAlpha(modeColor, 0f), withAlpha(modeColor, 0f), withAlpha(modeColor, a * 0.75f)),
            floatArrayOf(0f, innerStop, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null
    }

    private fun drawTwinArc(canvas: Canvas, cx: Float, cy: Float, r: Float, t: Float, thickPct: Float, a: Float) {
        val rotDeg = t * 450f
        val ringW = r * thickPct

        val baseStop = ((r - ringW * 1.3f) / r).coerceIn(0.1f, 0.95f)
        fillPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(withAlpha(modeColor, 0f), withAlpha(modeColor, 0f), withAlpha(modeColor, a * 0.65f)),
            floatArrayOf(0f, baseStop, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null

        val save = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        val sweep = SweepGradient(
            cx, cy,
            intArrayOf(
                withAlpha(modeColor, 0f),
                withAlpha(modeColor, a * 0.85f),
                withAlpha(modeColor, a),
                withAlpha(modeColor, a * 0.85f),
                withAlpha(modeColor, 0f),
                withAlpha(modeColor, a * 0.85f),
                withAlpha(modeColor, a),
                withAlpha(modeColor, a * 0.85f),
                withAlpha(modeColor, 0f)
            ),
            floatArrayOf(0f, 0.14f, 0.22f, 0.30f, 0.46f, 0.64f, 0.72f, 0.80f, 0.96f)
        )
        sweepMatrix.setRotate(rotDeg, cx, cy)
        sweep.setLocalMatrix(sweepMatrix)
        fillPaint.shader = sweep
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null

        val innerStop = (1f - thickPct * 1.25f).coerceIn(0.1f, 0.94f)
        maskPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(60, 0, 0, 0), Color.BLACK),
            floatArrayOf(0f, innerStop, innerStop + (1f - innerStop) * 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, maskPaint)
        maskPaint.shader = null
        canvas.restoreToCount(save)
    }
}
