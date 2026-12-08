package com.aaronhrndz.ultraremapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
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
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Compact borderless system overlay showing WhatsApp voice note picker,
 * loading, download progress, playback progress, or error state on the watch.
 */
object VoiceNoteOverlayManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeView: View? = null
    private var activeCardView: VoiceNoteCardView? = null
    private var activeWm: WindowManager? = null
    private var autoDismissRunnable: Runnable? = null
    private var onTapCallback: (() -> Unit)? = null

    fun setOnTapListener(listener: (() -> Unit)?) {
        onTapCallback = listener
    }

    fun showLoading(context: Context, text: String) {
        showOrUpdatePill(context, text, progress = 0f, indeterminate = true, isError = false)
    }

    fun updateProgress(context: Context, text: String, progress: Float, indeterminate: Boolean = false) {
        showOrUpdatePill(context, text, progress = progress.coerceIn(0f, 1f), indeterminate = indeterminate, isError = false)
    }

    fun showError(context: Context, text: String, autoDismissMs: Long = 2200L) {
        showOrUpdatePill(context, text, progress = 1f, indeterminate = false, isError = true)
        mainHandler.post {
            autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable { dismiss() }
            autoDismissRunnable = r
            mainHandler.postDelayed(r, autoDismissMs)
        }
    }

    fun showPicker(
        context: Context,
        items: List<VoiceNotePlayer.VoiceNoteItem>,
        onSelect: (VoiceNotePlayer.VoiceNoteItem) -> Unit,
        onDismiss: () -> Unit
    ) {
        val appCtx = context.applicationContext
        val a11ySvc = BottomButtonService.instance
        if (a11ySvc == null && !Settings.canDrawOverlays(appCtx)) return

        mainHandler.post {
            autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
            autoDismissRunnable = null
            dismissNow()

            try {
                val winCtx: Context = a11ySvc ?: appCtx
                val dm = winCtx.resources.displayMetrics
                val screenMinPx = min(dm.widthPixels, dm.heightPixels).toFloat()
                val maxWidthPx = (screenMinPx * 0.82f).roundToInt().coerceAtLeast(160)
                val maxHeightPx = (screenMinPx * 0.72f).roundToInt().coerceAtLeast(140)

                val picker = VoiceNotePickerView(
                    context = winCtx,
                    maxWidthPx = maxWidthPx,
                    maxHeightPx = maxHeightPx,
                    items = items,
                    onSelect = onSelect,
                    onClose = onDismiss
                )

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.CENTER
                    alpha = 1.0f
                    windowAnimations = 0
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }

                if (attachWindow(winCtx, appCtx, a11ySvc, picker, params)) {
                    activeView = picker
                }
            } catch (_: Throwable) {
                dismissNow()
            }
        }
    }

    fun dismiss() {
        mainHandler.post { dismissNow() }
    }

    private fun dismissNow() {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        autoDismissRunnable = null
        val view = activeView
        val wm = activeWm
        activeView = null
        activeCardView = null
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

    private fun showOrUpdatePill(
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

            val existing = activeCardView
            if (existing != null && existing.isAttachedToWindow) {
                existing.update(text, progress, indeterminate, isError)
                return@post
            }

            dismissNow()
            try {
                val winCtx: Context = a11ySvc ?: appCtx
                val dm = winCtx.resources.displayMetrics
                val screenMinPx = min(dm.widthPixels, dm.heightPixels).toFloat()
                val maxWidthPx = (screenMinPx * 0.80f).roundToInt().coerceAtLeast(120)

                val card = VoiceNoteCardView(winCtx, maxWidthPx).apply {
                    update(text, progress, indeterminate, isError)
                    setOnClickListener {
                        onTapCallback?.invoke() ?: dismiss()
                    }
                }

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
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

                if (attachWindow(winCtx, appCtx, a11ySvc, card, params)) {
                    activeView = card
                    activeCardView = card
                }
            } catch (_: Throwable) {
                dismissNow()
            }
        }
    }

    private fun attachWindow(
        winCtx: Context,
        appCtx: Context,
        a11ySvc: BottomButtonService?,
        view: View,
        params: WindowManager.LayoutParams
    ): Boolean {
        val primaryWm = winCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val fallbackWm = if (a11ySvc != null && Settings.canDrawOverlays(appCtx)) {
            appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        } else null

        if (a11ySvc != null) {
            try {
                params.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                primaryWm.addView(view, params)
                activeWm = primaryWm
                return true
            } catch (_: Throwable) {}
            if (fallbackWm != null) {
                params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                fallbackWm.addView(view, params)
                activeWm = fallbackWm
                return true
            }
            return false
        } else {
            params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            primaryWm.addView(view, params)
            activeWm = primaryWm
            return true
        }
    }

    private class VoiceNotePickerView(
        context: Context,
        private val maxWidthPx: Int,
        private val maxHeightPx: Int,
        items: List<VoiceNotePlayer.VoiceNoteItem>,
        onSelect: (VoiceNotePlayer.VoiceNoteItem) -> Unit,
        onClose: () -> Unit
    ) : LinearLayout(context) {
        private val density = context.resources.displayMetrics.density
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(242, 18, 22, 28)
            style = Paint.Style.FILL
        }
        private val bgRect = RectF()

        init {
            orientation = VERTICAL
            setWillNotDraw(false)
            val padH = (14f * density).roundToInt()
            val padV = (10f * density).roundToInt()
            setPadding(padH, padV, padH, padV)

            val header = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, (6f * density).roundToInt())
            }
            val title = TextView(context).apply {
                text = context.getString(R.string.voicenote_picker_title)
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            val closeBtn = TextView(context).apply {
                text = "✕"
                setTextColor(Color.argb(200, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding((8f * density).roundToInt(), (2f * density).roundToInt(), (4f * density).roundToInt(), (2f * density).roundToInt())
                setOnClickListener { onClose() }
            }
            header.addView(title)
            header.addView(closeBtn)
            addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

            val scroll = ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
            }
            val listCol = LinearLayout(context).apply {
                orientation = VERTICAL
            }

            for (item in items) {
                val row = TextView(context).apply {
                    text = "${item.time}  ·  ${item.sizeKb} KB"
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    maxLines = 1
                    val rowPadV = (7f * density).roundToInt()
                    val rowPadH = (6f * density).roundToInt()
                    setPadding(rowPadH, rowPadV, rowPadH, rowPadV)
                    setOnClickListener { onSelect(item) }
                }
                listCol.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }

            scroll.addView(listCol, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val wSpec = MeasureSpec.makeMeasureSpec(maxWidthPx, MeasureSpec.EXACTLY)
            val hSpec = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
            super.onMeasure(wSpec, hSpec)
        }

        override fun onDraw(canvas: Canvas) {
            bgRect.set(0f, 0f, width.toFloat(), height.toFloat())
            val radius = 20f * density
            canvas.drawRoundRect(bgRect, radius, radius, bgPaint)
            super.onDraw(canvas)
        }
    }

    private class VoiceNoteCardView(context: Context, private val maxWidthPx: Int) : LinearLayout(context) {
        private val density = context.resources.displayMetrics.density
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 18, 22, 28)
            style = Paint.Style.FILL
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
            barView.setState(progress, indeterminate, isError)
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val cappedSpec = MeasureSpec.makeMeasureSpec(maxWidthPx, MeasureSpec.AT_MOST)
            super.onMeasure(cappedSpec, heightMeasureSpec)
        }

        override fun onDraw(canvas: Canvas) {
            bgRect.set(0f, 0f, width.toFloat(), height.toFloat())
            val radius = 18f * density
            canvas.drawRoundRect(bgRect, radius, radius, bgPaint)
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
