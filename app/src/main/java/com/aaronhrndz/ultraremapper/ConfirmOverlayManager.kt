package com.aaronhrndz.ultraremapper

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Full-screen dimmed/blurred confirmation overlay for sensitive actions.
 * User repeats the gesture within 2.5 seconds to confirm; otherwise it fades out and cancels.
 */
object ConfirmOverlayManager {
    private const val CONFIRM_WINDOW_MS = 2500L
    private const val FADE_IN_MS = 550L
    private const val FADE_OUT_FAST_MS = 180L
    private const val FADE_OUT_SLOW_MS = 1800L

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var armedActionKey: String? = null
    @Volatile
    private var armedUntilMs: Long = 0L

    private var activeView: View? = null
    private var activeWm: WindowManager? = null
    private val expireRunnable = Runnable { dismissWithFade(FADE_OUT_SLOW_MS) }

    /**
     * Returns true if the action is already armed and should execute now (and dismisses overlay).
     * Otherwise arms it for 2.5s, shows the blurred confirmation overlay, and returns false.
     */
    fun armOrConfirm(context: Context, actionKey: String, actionLabel: String): Boolean {
        val now = System.currentTimeMillis()
        if (armedActionKey == actionKey && now <= armedUntilMs) {
            armedActionKey = null
            armedUntilMs = 0L
            mainHandler.removeCallbacks(expireRunnable)
            dismissWithFade(FADE_OUT_FAST_MS)
            return true
        }

        armedActionKey = actionKey
        armedUntilMs = now + CONFIRM_WINDOW_MS
        try {
            val vib = context.getSystemService(Vibrator::class.java)
            vib?.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
        show(context, actionLabel)
        mainHandler.removeCallbacks(expireRunnable)
        mainHandler.postDelayed(expireRunnable, CONFIRM_WINDOW_MS)
        return false
    }

    private fun show(context: Context, actionLabel: String) {
        val appCtx = context.applicationContext
        val a11ySvc = BottomButtonService.instance
        if (a11ySvc == null && !Settings.canDrawOverlays(appCtx)) return

        mainHandler.post {
            dismissNow()
            try {
                val winCtx: Context = a11ySvc ?: appCtx
                val wm = winCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
                val type = if (a11ySvc != null) {
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                } else {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                }

                val container = LinearLayout(winCtx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(36, 36, 36, 36)
                    setBackgroundColor(Color.argb(175, 8, 10, 14))
                    alpha = 0f
                }

                val pillBg = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.argb(60, 255, 255, 255))
                    cornerRadius = 999f
                }

                val actionTitle = TextView(winCtx).apply {
                    text = actionLabel
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    maxLines = 2
                    background = pillBg
                    setPadding(32, 14, 32, 14)
                }

                val hint = TextView(winCtx).apply {
                    text = winCtx.getString(R.string.overlay_repeat_to_confirm)
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                    gravity = Gravity.CENTER
                    setPadding(0, 34, 0, 0)
                }

                if (actionLabel.isNotBlank()) container.addView(actionTitle)
                container.addView(hint)

                var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                }

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    type,
                    flags,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    dimAmount = 0.50f
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        blurBehindRadius = 14
                    }
                    windowAnimations = 0
                }

                wm.addView(container, params)
                activeView = container
                activeWm = wm
                container.scaleX = 0.94f
                container.scaleY = 0.94f
                container.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(FADE_IN_MS).start()
                val interp = android.view.animation.AccelerateDecelerateInterpolator()
                val scaleX = android.animation.ObjectAnimator.ofFloat(hint, "scaleX", 1.0f, 1.08f).apply {
                    duration = 700L
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    repeatMode = android.animation.ValueAnimator.REVERSE
                    interpolator = interp
                }
                val scaleY = android.animation.ObjectAnimator.ofFloat(hint, "scaleY", 1.0f, 1.08f).apply {
                    duration = 700L
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    repeatMode = android.animation.ValueAnimator.REVERSE
                    interpolator = interp
                }
                scaleX.start()
                scaleY.start()
            } catch (_: Throwable) {}
        }
    }

    private fun dismissWithFade(durationMs: Long) {
        mainHandler.post {
            val view = activeView ?: return@post
            val wm = activeWm ?: return@post
            if (armedActionKey != null && System.currentTimeMillis() > armedUntilMs) {
                armedActionKey = null
                armedUntilMs = 0L
            }
            view.animate().cancel()
            view.animate().alpha(0f).setDuration(durationMs).withEndAction {
                try { wm.removeViewImmediate(view) } catch (_: Throwable) {}
                if (activeView === view) {
                    activeView = null
                    activeWm = null
                }
            }.start()
        }
    }

    private fun dismissNow() {
        val view = activeView ?: return
        val wm = activeWm ?: return
        try {
            view.animate().cancel()
            wm.removeViewImmediate(view)
        } catch (_: Throwable) {}
        activeView = null
        activeWm = null
    }
}
