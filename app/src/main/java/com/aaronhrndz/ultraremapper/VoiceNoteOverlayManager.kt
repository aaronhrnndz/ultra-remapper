package com.aaronhrndz.ultraremapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Compact system overlay showing WhatsApp voice note loading, download progress,
 * playback progress, or error state on the watch. Tapping dismisses/stops.
 */
object VoiceNoteOverlayManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeContainer: VoiceNoteCardView? = null
    private var activeWm: WindowManager? = null
    private var autoDismissRunnable: Runnable? = null
    private var onTapCallback: (() -> Unit)? = null

    fun setOnTapListener(listener: (() -> Unit)?) {
        onTapCallback = listener
    }

    fun showLoading(context: Context, text: String) {
        showOrUpdate(context, text, progress = 0f, indeterminate = true, isError = false)
    }

    fun updateProgress(context: Context, text: String, progress: Float, indeterminate: Boolean = false) {
        showOrUpdate(context, text, progress = progress.coerceIn(0f, 1f), indeterminate = indeterminate, isError = false)
    }

    fun showError(context: Context, text: String, autoDismissMs: Long = 2200L) {
        showOrUpdate(context, text, progress = 1f, indeterminate = false, isError = true)
        mainHandler.post {
            autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable { dismiss() }
            autoDismissRunnable = r
            mainHandler.postDelayed(r, autoDismissMs)
        }
    }

    fun dismiss() {
        mainHandler.post { dismissNow() }
    }

    private fun dismissNow() {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        autoDismissRunnable = null
        val view = activeContainer
        val wm = activeWm
        activeContainer = null
        activeWm = null
        if (view != null && wm != null) {
            try {
                wm.removeViewImmediate(view)
            } catch (_: Throwable) {
                try {
                    wm.removeView(view)
                } catch (_: Throwable) {}
            }
        }
    }

    private fun showOrUpdate(
        context: Context,
        text: String,
        progress: Float,
        indeterminate: Boolean,
        isError: Boolean
    ) {
        val appCtx = context.applicationContext
        val a11ySvc = BottomButtonService.instance
        if (a11ySvc == null && !Settings.canDrawOverlays(appCtx)) return

        mainHandler.post {
            autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
            autoDismissRunnable = null

            val existing = activeContainer
            if (existing != null && existing.isAttachedToWindow) {
                existing.update(text, progress, indeterminate, isError)
                return@post
            }

            dismissNow()
            try {
                val winCtx: Context = a11ySvc ?: appCtx
                val primaryWm = winCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
                val fallbackWm = if (a11ySvc != null && Settings.canDrawOverlays(appCtx)) {
                    appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                } else null

                val dm = winCtx.resources.displayMetrics
                val screenMinPx = min(dm.widthPixels, dm.heightPixels).toFloat()
                val maxWidthPx = (screenMinPx * 0.80f).roundToInt().coerceAtLeast(120)

                val card = VoiceNoteCardView(winCtx, maxWidthPx).apply {
                    update(text, progress, indeterminate, isError)
                    setOnClickListener {
                        onTapCallback?.invoke() ?: dismiss()
                    }
                }

                val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

                fun makeParams(windowType: Int) = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    windowType,
                    flags,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                    y = (screenMinPx * 0.16f).roundToInt()
                    alpha = 1.0f
                    windowAnimations = 0
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }

                val usedWm: WindowManager
                if (a11ySvc != null) {
                    var addedTrusted = false
                    try {
                        primaryWm.addView(card, makeParams(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY))
                        addedTrusted = true
                    } catch (_: Throwable) {
                        addedTrusted = false
                    }
                    if (addedTrusted) {
                        usedWm = primaryWm
                    } else if (fallbackWm != null) {
                        usedWm = fallbackWm
                        usedWm.addView(card, makeParams(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY))
                    } else {
                        return@post
                    }
                } else {
                    usedWm = primaryWm
                    usedWm.addView(card, makeParams(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY))
                }

                activeContainer = card
                activeWm = usedWm
            } catch (_: Throwable) {
                dismissNow()
            }
        }
    }

    private class VoiceNoteCardView(context: Context, private val maxWidthPx: Int) : LinearLayout(context) {
        private val density = context.resources.displayMetrics.density
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 18, 22, 28)
            style = Paint.Style.FILL
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 37, 211, 102)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * density
        }
        private val bgRect = RectF()
        private val labelView: TextView
        private val barView: ProgressBarCanvas

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setWillNotDraw(false)
            val padH = (16f * density).roundToInt()
            val padV = (10f * density).roundToInt()
            setPadding(padH, padV, padH, padV)

            labelView = TextView(context).apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                maxLines = 1
                gravity = Gravity.CENTER
            }
            addView(labelView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

            barView = ProgressBarCanvas(context).apply {
                val barW = (maxWidthPx - padH * 2).coerceAtLeast((100f * density).roundToInt())
                val barH = (6f * density).roundToInt().coerceAtLeast(4)
                val lp = LayoutParams(barW, barH)
                lp.topMargin = (7f * density).roundToInt()
                layoutParams = lp
            }
            addView(barView)
        }

        fun update(text: String, progress: Float, indeterminate: Boolean, isError: Boolean) {
            labelView.text = text
            borderPaint.color = if (isError) {
                Color.argb(140, 255, 82, 82)
            } else {
                Color.argb(110, 37, 211, 102)
            }
            barView.setState(progress, indeterminate, isError)
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val cappedSpec = MeasureSpec.makeMeasureSpec(maxWidthPx, MeasureSpec.AT_MOST)
            super.onMeasure(cappedSpec, heightMeasureSpec)
        }

        override fun onDraw(canvas: Canvas) {
            val inset = borderPaint.strokeWidth / 2f
            bgRect.set(inset, inset, width - inset, height - inset)
            val radius = 18f * density
            canvas.drawRoundRect(bgRect, radius, radius, bgPaint)
            canvas.drawRoundRect(bgRect, radius, radius, borderPaint)
            super.onDraw(canvas)
        }
    }

    private class ProgressBarCanvas(context: Context) : View(context) {
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(60, 255, 255, 255)
            style = Paint.Style.FILL
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(37, 211, 102)
            style = Paint.Style.FILL
        }
        private val rect = RectF()
        private var progress = 0f
        private var indeterminate = true

        fun setState(progress: Float, indeterminate: Boolean, isError: Boolean) {
            this.progress = progress.coerceIn(0f, 1f)
            this.indeterminate = indeterminate
            fillPaint.color = if (isError) Color.rgb(255, 82, 82) else Color.rgb(37, 211, 102)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val r = h / 2f

            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, r, r, trackPaint)

            if (indeterminate) {
                val segW = w * 0.35f
                val t = ((SystemClock.uptimeMillis() % 1100L) / 1100f)
                val left = -segW + (w + segW) * t
                rect.set(left.coerceAtLeast(0f), 0f, (left + segW).coerceAtMost(w), h)
                if (rect.right > rect.left) {
                    canvas.drawRoundRect(rect, r, r, fillPaint)
                }
                postInvalidateOnAnimation()
            } else if (progress > 0f) {
                rect.set(0f, 0f, (w * progress).coerceAtLeast(h.coerceAtMost(w)), h)
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
        }
    }
}
