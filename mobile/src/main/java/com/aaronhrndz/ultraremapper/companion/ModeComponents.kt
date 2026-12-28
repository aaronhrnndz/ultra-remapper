package com.aaronhrndz.ultraremapper.companion

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import kotlin.math.*

private val UltraOrange = Color(0xFFFF5500)

/**
 * Interactive circular watch preview + full animation editor for Mobile Companion.
 */
@Composable
fun MobileAnimationEditorScreen(
    initialConfig: WatchOverlayConfig,
    modes: List<WatchButtonMode>,
    onSaveAndPreviewOnWatch: (WatchOverlayConfig, Boolean) -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalPalette.current
    var cfg by remember { mutableStateOf(initialConfig) }
    var previewIdx by remember { mutableIntStateOf(0) }
    var previewTrigger by remember { mutableIntStateOf(1) }

    val previewModes = remember(modes) {
        if (modes.isNotEmpty()) modes else listOf(
            WatchButtonMode(
                "m1",
                "Mode 1",
                0xFFFF5500.toInt(),
                mapOf(
                    "top_double" to "flashlight",
                    "single" to "play_pause",
                    "double" to "next",
                    "bottom_single" to "recents"
                )
            ),
            WatchButtonMode(
                "m2",
                "Music",
                0xFF00E676.toInt(),
                mapOf(
                    "single" to "play_pause",
                    "double" to "next",
                    "long" to "vol_up",
                    "toctoc" to "dnd_toggle"
                )
            )
        )
    }
    val activePreviewMode = previewModes[previewIdx % previewModes.size]

    fun updateCfg(next: WatchOverlayConfig, sendToWatch: Boolean = true, previewOnWatch: Boolean = false) {
        cfg = next
        previewTrigger++
        if (sendToWatch) {
            onSaveAndPreviewOnWatch(next, previewOnWatch)
        }
    }

    val styles = listOf(
        "breathing" to stringResource(R.string.anim_style_breathing),
        "orbital" to stringResource(R.string.anim_style_orbital),
        "dualwave" to stringResource(R.string.anim_style_dualwave),
        "twinarc" to stringResource(R.string.anim_style_twinarc)
    )
    val positions = listOf(
        "top" to stringResource(R.string.anim_pill_pos_top),
        "center" to stringResource(R.string.anim_pill_pos_center),
        "bottom" to stringResource(R.string.anim_pill_pos_bottom)
    )

    Scaffold(
        containerColor = palette.bg,
        topBar = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "←",
                    color = UltraOrange,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.anim_editor_title),
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Live Watch Circular Preview
            item(key = "live_preview") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(220.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF141821))
                            .border(4.dp, Color(0xFF2B3242), CircleShape)
                            .clickable {
                                previewIdx = (previewIdx + 1) % previewModes.size
                                previewTrigger++
                            }
                    ) {
                        AndroidView(
                            factory = { ctx -> MobileWatchPreviewCanvasView(ctx) },
                            update = { view ->
                                view.play(
                                    modeName = activePreviewMode.name,
                                    modeColor = activePreviewMode.colorArgb,
                                    config = cfg,
                                    mappings = activePreviewMode.mappings,
                                    trigger = previewTrigger
                                )
                            },
                            modifier = Modifier
                                .size(204.dp)
                                .clip(CircleShape)
                        )
                    }
                }
            }

            // Test on Watch button
            item(key = "test_btn") {
                Button(
                    onClick = {
                        previewIdx = (previewIdx + 1) % previewModes.size
                        previewTrigger++
                        onSaveAndPreviewOnWatch(cfg, true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UltraOrange),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.anim_preview_on_watch),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Style Selector
            item(key = "style_selector") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.cardBg)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.anim_style_label),
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        styles.chunked(2).forEach { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                row.forEach { (key, label) ->
                                    val sel = cfg.style == key
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (sel) UltraOrange.copy(alpha = 0.18f) else palette.bg)
                                            .border(
                                                1.5.dp,
                                                if (sel) UltraOrange else palette.border,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable { updateCfg(cfg.copy(style = key)) }
                                            .padding(vertical = 10.dp, horizontal = 8.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (sel) UltraOrange else palette.textPrimary,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sliders: Thickness, Duration, Intensity
            item(key = "ring_sliders") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.cardBg)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SliderParamRow(
                        label = stringResource(R.string.anim_thickness_label),
                        valueText = "${cfg.thicknessPct}%",
                        value = cfg.thicknessPct.toFloat(),
                        valueRange = 6f..26f,
                        onValueChange = { cfg = cfg.copy(thicknessPct = it.roundToInt()) },
                        onValueChangeFinished = { updateCfg(cfg) }
                    )
                    SliderParamRow(
                        label = stringResource(R.string.anim_duration_label),
                        valueText = "${cfg.durationMs} ms",
                        value = cfg.durationMs.toFloat(),
                        valueRange = 400f..2500f,
                        onValueChange = { cfg = cfg.copy(durationMs = (it / 50f).roundToInt() * 50) },
                        onValueChangeFinished = { updateCfg(cfg) }
                    )
                    SliderParamRow(
                        label = stringResource(R.string.anim_speed_label),
                        valueText = "${cfg.speedPct}%",
                        value = cfg.speedPct.toFloat(),
                        valueRange = 30f..200f,
                        onValueChange = { cfg = cfg.copy(speedPct = (it / 10f).roundToInt() * 10) },
                        onValueChangeFinished = { updateCfg(cfg) }
                    )
                    SliderParamRow(
                        label = stringResource(R.string.anim_intensity_label),
                        valueText = "${cfg.intensityPct}%",
                        value = cfg.intensityPct.toFloat(),
                        valueRange = 40f..100f,
                        onValueChange = { cfg = cfg.copy(intensityPct = it.roundToInt()) },
                        onValueChangeFinished = { updateCfg(cfg) }
                    )
                }
            }

            // Glass Pill Controls
            item(key = "pill_controls") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.cardBg)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.anim_pill_toggle),
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Switch(
                            checked = cfg.showPill,
                            onCheckedChange = { updateCfg(cfg.copy(showPill = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = UltraOrange)
                        )
                    }

                    if (cfg.showPill) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            positions.forEach { (key, label) ->
                                val sel = cfg.pillPosition == key
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (sel) UltraOrange else palette.bg)
                                        .border(1.dp, if (sel) UltraOrange else palette.border, RoundedCornerShape(10.dp))
                                        .clickable { updateCfg(cfg.copy(pillPosition = key)) }
                                        .padding(vertical = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (sel) Color.White else palette.textSecondary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }

                        SliderParamRow(
                            label = stringResource(R.string.anim_pill_size),
                            valueText = "${cfg.pillSizePct}%",
                            value = cfg.pillSizePct.toFloat(),
                            valueRange = 50f..300f,
                            onValueChange = { cfg = cfg.copy(pillSizePct = (it / 10f).roundToInt() * 10) },
                            onValueChangeFinished = { updateCfg(cfg) }
                        )
                        SliderParamRow(
                            label = stringResource(R.string.anim_pill_opacity),
                            valueText = "${cfg.pillAlphaPct}%",
                            value = cfg.pillAlphaPct.toFloat(),
                            valueRange = 20f..100f,
                            onValueChange = { cfg = cfg.copy(pillAlphaPct = (it / 5f).roundToInt() * 5) },
                            onValueChangeFinished = { updateCfg(cfg) }
                        )
                    }
                }
            }

            // Action Peek Controls
            item(key = "peek_controls") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.cardBg)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.anim_action_peek_toggle),
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Switch(
                            checked = cfg.showActionPeek,
                            onCheckedChange = { updateCfg(cfg.copy(showActionPeek = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = UltraOrange)
                        )
                    }

                    if (cfg.showActionPeek) {
                        SliderParamRow(
                            label = stringResource(R.string.anim_peek_per_button_label),
                            valueText = "${cfg.peekPerButtonMs} ms",
                            value = cfg.peekPerButtonMs.toFloat(),
                            valueRange = 500f..2000f,
                            onValueChange = {
                                val snapped = ((it / 100f).roundToInt() * 100).coerceIn(500, 2000)
                                cfg = cfg.copy(peekPerButtonMs = snapped)
                            },
                            onValueChangeFinished = { updateCfg(cfg) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderParamRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    val palette = LocalPalette.current
    Column {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(label, color = palette.textSecondary, fontSize = 13.sp)
            Text(valueText, color = UltraOrange, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = UltraOrange,
                activeTrackColor = UltraOrange
            )
        )
    }
}

/**
 * Mobile RGB Color Picker Dialog matching the watch's touch-and-hold preview workflow.
 */
@Composable
fun MobileRgbColorPickerDialog(
    initialColorArgb: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    var pickedColor by remember { mutableIntStateOf(initialColorArgb) }
    var awaitingConfirm by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(palette.cardBg)
                .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Text(
                text = stringResource(R.string.color_picker_title),
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF080A0F))
            ) {
                AndroidView(
                    factory = { ctx ->
                        MobileRgbWheelView(
                            context = ctx,
                            initialColor = initialColorArgb,
                            onDragging = { c ->
                                pickedColor = c
                                awaitingConfirm = false
                            },
                            onReleased = { c ->
                                pickedColor = c
                                awaitingConfirm = true
                            }
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            Text(
                text = if (awaitingConfirm) stringResource(R.string.color_picker_confirm_prompt)
                else stringResource(R.string.color_picker_drag_hint),
                color = palette.textSecondary,
                fontSize = 12.sp
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.btn_cancel), color = palette.textPrimary)
                }
                Button(
                    onClick = { onConfirm(pickedColor) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(pickedColor)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.btn_confirm), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private class MobileRgbWheelView(
    context: Context,
    initialColor: Int,
    private val onDragging: (Int) -> Unit,
    private val onReleased: (Int) -> Unit
) : View(context) {
    private var currentHue = 20f
    private var currentSat = 1f
    private var currentColor = initialColor
    private var isDragging = false
    private var cx = 0f
    private var cy = 0f
    private var wheelRadius = 0f
    private var wheelBitmap: Bitmap? = null

    private val wheelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.White.hashCode()
    }

    init {
        strokePaint.color = android.graphics.Color.WHITE
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(initialColor, hsv)
        currentHue = hsv[0]
        currentSat = hsv[1].coerceAtLeast(0.15f)
        currentColor = android.graphics.Color.HSVToColor(floatArrayOf(currentHue, currentSat, 1f))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        cy = h / 2f
        wheelRadius = min(w, h) * 0.40f
        val size = (wheelRadius * 2f).toInt()
        if (size > 0) {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val r = size / 2f
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = SweepGradient(
                r, r,
                intArrayOf(
                    android.graphics.Color.RED, android.graphics.Color.MAGENTA, android.graphics.Color.BLUE,
                    android.graphics.Color.CYAN, android.graphics.Color.GREEN, android.graphics.Color.YELLOW,
                    android.graphics.Color.RED
                ),
                null
            )
            c.drawCircle(r, r, r, p)
            val rad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(r, r, r, android.graphics.Color.WHITE, android.graphics.Color.TRANSPARENT, Shader.TileMode.CLAMP)
            }
            c.drawCircle(r, r, r, rad)
            wheelBitmap = bmp
        }
    }

    private fun updateTouch(x: Float, y: Float) {
        val dx = x - cx
        val dy = y - cy
        val dist = min(wheelRadius, hypot(dx, dy))
        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (angle < 0f) angle += 360f
        currentHue = (360f - angle) % 360f
        currentSat = (dist / max(1f, wheelRadius)).coerceIn(0f, 1f)
        currentColor = android.graphics.Color.HSVToColor(floatArrayOf(currentHue, currentSat, 1f))
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isDragging = true
                updateTouch(event.x, event.y)
                onDragging(currentColor)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (isDragging) {
                updateTouch(event.x, event.y)
                onDragging(currentColor)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (isDragging) {
                isDragging = false
                invalidate()
                onReleased(currentColor)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = min(width, height) / 2f
        val ringAlpha = if (isDragging) 255 else 130
        val red = android.graphics.Color.red(currentColor)
        val grn = android.graphics.Color.green(currentColor)
        val blu = android.graphics.Color.blue(currentColor)
        ringPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.argb(ringAlpha, red, grn, blu)
            ),
            floatArrayOf(0f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, ringPaint)
        ringPaint.shader = null

        wheelBitmap?.let { bmp ->
            wheelPaint.alpha = if (isDragging) 65 else 245
            canvas.drawBitmap(bmp, cx - wheelRadius, cy - wheelRadius, wheelPaint)
        }
        if (isDragging) {
            dotPaint.color = currentColor
            canvas.drawCircle(cx, cy, r * 0.17f, dotPaint)
        } else {
            val angleRad = Math.toRadians((360.0 - currentHue))
            val dist = currentSat * wheelRadius
            val tx = (cx + dist * cos(angleRad)).toFloat()
            val ty = (cy + dist * sin(angleRad)).toFloat()
            dotPaint.color = currentColor
            canvas.drawCircle(tx, ty, 13f, dotPaint)
            canvas.drawCircle(tx, ty, 13f, strokePaint)
        }
    }
}

/**
 * Canvas renderer mirroring Watch's ModeOverlayCanvasView inside Mobile's live circular preview.
 */
private class MobileWatchPreviewCanvasView(context: Context) : View(context) {
    private data class PeekActionItem(val gestureType: String, val label: String)
    private data class PeekStep(val angleDeg: Float?, val isTocToc: Boolean, val actions: List<PeekActionItem>)

    private var modeName = ""
    private var modeColor = 0xFFFF5500.toInt()
    private var cfg = WatchOverlayConfig()
    private var peekSteps: List<PeekStep> = emptyList()
    private var totalDurationMs = 1000L
    private var lastTrigger = -1
    private var progress = 1f
    private var animator: ValueAnimator? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val peekCardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val peekBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val peekIconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val peekTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    private val pointerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val pointerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wristDrawable = ContextCompat.getDrawable(context, R.drawable.ic_wrist_gesture)?.mutate()
    private val arcRect = RectF()
    private val pillRect = RectF()
    private val cardRect = RectF()
    private val barRect = RectF()
    private val sweepMatrix = Matrix()

    private fun buildPeekSteps(mappings: Map<String, String>): List<PeekStep> {
        fun collect(keys: List<Pair<String, String>>): List<PeekActionItem> =
            keys.mapNotNull { (key, gestureType) ->
                val act = mappings[key]
                if (act.isNullOrBlank() || act == "none") null
                else PeekActionItem(gestureType, WatchActionCatalog.getActionLabel(context, act, emptyList()))
            }

        val steps = mutableListOf<PeekStep>()
        collect(listOf("top_double" to "double", "top_long" to "long")).takeIf { it.isNotEmpty() }?.let {
            steps.add(PeekStep(angleDeg = -30f, isTocToc = false, actions = it))
        }
        collect(listOf("single" to "single", "double" to "double", "long" to "long")).takeIf { it.isNotEmpty() }?.let {
            steps.add(PeekStep(angleDeg = 0f, isTocToc = false, actions = it))
        }
        collect(
            listOf(
                "bottom_single" to "single",
                "bottom_double_tap" to "double",
                "bottom_triple_tap" to "triple",
                "bottom_long" to "long"
            )
        ).takeIf { it.isNotEmpty() }?.let {
            steps.add(PeekStep(angleDeg = 30f, isTocToc = false, actions = it))
        }
        collect(listOf("toctoc" to "toctoc")).takeIf { it.isNotEmpty() }?.let {
            steps.add(PeekStep(angleDeg = null, isTocToc = true, actions = it))
        }
        return steps
    }

    fun play(
        modeName: String,
        modeColor: Int,
        config: WatchOverlayConfig,
        mappings: Map<String, String>,
        trigger: Int
    ) {
        if (trigger == lastTrigger) return
        lastTrigger = trigger
        this.modeName = modeName
        this.modeColor = modeColor
        this.cfg = config
        this.peekSteps = if (config.showActionPeek) buildPeekSteps(mappings) else emptyList()

        val hasPeek = config.showActionPeek && peekSteps.isNotEmpty()
        totalDurationMs = if (hasPeek) {
            val stepMs = config.peekPerButtonMs.toLong().coerceIn(500L, 2000L)
            (220L + peekSteps.size * stepMs + 220L).coerceIn(600L, 12000L)
        } else {
            config.durationMs.toLong().coerceIn(350L, 2500L)
        }

        animator?.cancel()
        progress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = totalDurationMs
            interpolator = LinearInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun withAlpha(c: Int, a: Float): Int =
        android.graphics.Color.argb(
            (a.coerceIn(0f, 1f) * 255f).roundToInt(),
            android.graphics.Color.red(c),
            android.graphics.Color.green(c),
            android.graphics.Color.blue(c)
        )

    private fun easeOutCubic(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return 1f - (1f - c).pow(3)
    }

    private fun easeInOutCubic(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return if (c < 0.5f) 4f * c * c * c else 1f - (-2f * c + 2f).pow(3) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f

        // Simulated dark watchface
        bgPaint.color = android.graphics.Color.parseColor("#0B0F18")
        canvas.drawCircle(cx, cy, r, bgPaint)
        clockPaint.textSize = r * 0.34f
        canvas.drawText("10:09", cx, cy + clockPaint.textSize * 0.32f, clockPaint)

        val t = progress
        if (t >= 1f) return

        val hasPeek = cfg.showActionPeek && peekSteps.isNotEmpty()
        val elapsedMs = t * totalDurationMs
        val enterMs = 220f
        val exitMs = 220f
        val stepMs = cfg.peekPerButtonMs.toFloat().coerceIn(500f, 2000f)
        val exitStartMs = (totalDurationMs - exitMs).coerceAtLeast(enterMs)

        val thickPct = cfg.thicknessPct / 100f
        val maxAlpha = cfg.intensityPct / 100f
        val env = if (hasPeek) {
            when {
                elapsedMs < 140f -> (elapsedMs / 140f).coerceIn(0f, 1f)
                elapsedMs > exitStartMs -> ((totalDurationMs - elapsedMs) / exitMs).coerceIn(0f, 1f)
                else -> 1f
            }
        } else {
            if (t < 0.18f) t / 0.18f else ((1f - (t - 0.18f) / 0.82f).coerceIn(0f, 1f)).pow(1.35f)
        }
        val a = env * maxAlpha

        when (cfg.style) {
            "orbital" -> {
                val sweepDeg = min(1f, t / 0.65f) * 360f
                val ringW = r * thickPct
                val innerStop = ((r - ringW * 1.4f) / r).coerceIn(0.1f, 0.95f)
                fillPaint.shader = RadialGradient(
                    cx, cy, r,
                    intArrayOf(withAlpha(modeColor, 0f), withAlpha(modeColor, 0f), withAlpha(modeColor, a * 0.55f)),
                    floatArrayOf(0f, innerStop, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, r, fillPaint)
                fillPaint.shader = null
                val arcR = r - ringW * 0.35f
                arcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
                strokePaint.color = withAlpha(modeColor, a)
                strokePaint.strokeWidth = ringW * 0.55f
                canvas.drawArc(arcRect, -90f, sweepDeg, false, strokePaint)
            }
            "dualwave" -> {
                floatArrayOf(0f, 0.22f).forEach { delay ->
                    val wt = (t - delay) / (1f - delay)
                    if (wt in 0.001f..0.999f) {
                        val wa = sin(wt * PI.toFloat()) * maxAlpha
                        val rad = r - wt * (r * thickPct * 1.6f)
                        strokePaint.color = withAlpha(modeColor, wa)
                        strokePaint.strokeWidth = max(2f, (1f - wt) * (r * 0.07f))
                        canvas.drawCircle(cx, cy, rad, strokePaint)
                    }
                }
                val innerStop = (1f - thickPct).coerceIn(0.1f, 0.95f)
                fillPaint.shader = RadialGradient(
                    cx, cy, r,
                    intArrayOf(withAlpha(modeColor, 0f), withAlpha(modeColor, 0f), withAlpha(modeColor, a * 0.65f)),
                    floatArrayOf(0f, innerStop, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, r, fillPaint)
                fillPaint.shader = null
            }
            "twinarc" -> {
                val rotDeg = t * 450f
                val save = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
                val sweep = SweepGradient(
                    cx, cy,
                    intArrayOf(
                        withAlpha(modeColor, 0f), withAlpha(modeColor, a * 0.85f), withAlpha(modeColor, a),
                        withAlpha(modeColor, a * 0.85f), withAlpha(modeColor, 0f), withAlpha(modeColor, a * 0.85f),
                        withAlpha(modeColor, a), withAlpha(modeColor, a * 0.85f), withAlpha(modeColor, 0f)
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
                    intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, android.graphics.Color.BLACK),
                    floatArrayOf(0f, innerStop, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, r, maskPaint)
                maskPaint.shader = null
                canvas.restoreToCount(save)
            }
            else -> {
                val pulse = sin(t * PI.toFloat() * 2.2f) * 0.045f
                val innerStop = (1f - thickPct - pulse).coerceIn(0.15f, 0.95f)
                fillPaint.shader = RadialGradient(
                    cx, cy, r,
                    intArrayOf(
                        withAlpha(modeColor, 0f), withAlpha(modeColor, 0f),
                        withAlpha(modeColor, a * 0.45f), withAlpha(modeColor, a * 0.95f),
                        withAlpha(android.graphics.Color.WHITE, a * 0.85f)
                    ),
                    floatArrayOf(0f, innerStop, innerStop + (1f - innerStop) * 0.55f, innerStop + (1f - innerStop) * 0.88f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, r, fillPaint)
                fillPaint.shader = null
            }
        }

        val sBase = r / 200f

        if (cfg.showPill && modeName.isNotBlank()) {
            val pillAlpha: Float
            val pillScale: Float
            val pillCy: Float
            val s = (cfg.pillSizePct / 100f) * sBase
            pillTextPaint.textSize = 15f * s
            val padV = 8f * s
            val basePillH = padV * 2f + pillTextPaint.textSize * 1.15f

            if (hasPeek) {
                val enterFrac = easeInOutCubic((elapsedMs / enterMs).coerceIn(0f, 1f))
                pillAlpha = when {
                    elapsedMs < 110f -> (elapsedMs / 110f).coerceIn(0f, 1f)
                    elapsedMs > exitStartMs -> ((totalDurationMs - elapsedMs) / exitMs).coerceIn(0f, 1f)
                    else -> 1f
                }
                pillScale = if (elapsedMs < enterMs) {
                    val pop = easeOutCubic((elapsedMs / 100f).coerceIn(0f, 1f))
                    val startS = 0.85f + 0.15f * pop
                    startS + (0.78f - startS) * enterFrac
                } else {
                    0.78f
                }
                val topCy = (26f * sBase) + (basePillH * 0.78f) / 2f
                pillCy = cy + (topCy - cy) * enterFrac
            } else {
                pillAlpha = when {
                    t < 0.08f -> t / 0.08f
                    t > 0.86f -> ((1f - (t - 0.86f) / 0.08f)).coerceIn(0f, 1f)
                    else -> 1f
                }
                pillScale = 1f
                pillCy = when (cfg.pillPosition) {
                    "center" -> cy
                    "bottom" -> height - (38f * sBase) - basePillH / 2f
                    else -> (38f * sBase) + basePillH / 2f
                }
            }

            if (pillAlpha > 0.01f) {
                val effS = s * pillScale
                pillTextPaint.textSize = 15f * effS
                val lum = (0.299f * android.graphics.Color.red(modeColor) + 0.587f * android.graphics.Color.green(modeColor) + 0.114f * android.graphics.Color.blue(modeColor)) / 255f
                val contrast = if (lum > 0.58f) android.graphics.Color.rgb(10, 13, 18) else android.graphics.Color.WHITE
                pillTextPaint.color = withAlpha(contrast, pillAlpha)
                val textW = pillTextPaint.measureText(modeName)
                val padH = 18f * effS
                val effPadV = 8f * effS
                val pillW = padH * 2f + textW
                val pillH = effPadV * 2f + pillTextPaint.textSize * 1.15f
                pillRect.set(cx - pillW / 2f, pillCy - pillH / 2f, cx + pillW / 2f, pillCy + pillH / 2f)
                val bgAlpha = pillAlpha * (cfg.pillAlphaPct / 100f)
                pillBgPaint.color = withAlpha(modeColor, bgAlpha)
                pillBgPaint.setShadowLayer(18f * effS, 0f, 0f, withAlpha(modeColor, bgAlpha * 0.85f))
                canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillBgPaint)
                pillBgPaint.clearShadowLayer()
                val fm = pillTextPaint.fontMetrics
                canvas.drawText(modeName, pillRect.left + padH, pillCy - (fm.ascent + fm.descent) / 2f, pillTextPaint)
            }
        }

        if (hasPeek && elapsedMs >= enterMs) {
            val peekElapsed = elapsedMs - enterMs
            val stepsTotalMs = peekSteps.size * stepMs
            val stepIdx = (peekElapsed / stepMs).toInt().coerceIn(0, peekSteps.size - 1)
            val step = peekSteps[stepIdx]
            val localMs = (peekElapsed - stepIdx * stepMs).coerceIn(0f, stepMs)
            val globalFade = if (elapsedMs > exitStartMs) ((totalDurationMs - elapsedMs) / exitMs).coerceIn(0f, 1f) else 1f

            // Card / rows geometry
            val rowH = 26f * sBase
            val rowGap = 6f * sBase
            val count = step.actions.size
            val totalRowsH = count * rowH + (count - 1).coerceAtLeast(0) * rowGap
            val cardW = r * 1.16f
            val cardLeft = if (step.isTocToc) cx - cardW / 2f else cx - cardW * 0.62f
            val cardRight = cardLeft + cardW
            val centerOffsetY = cy + r * 0.10f
            val startTopY = centerOffsetY - totalRowsH / 2f

            // Pointer line & glowing tip dot for physical buttons
            if (!step.isTocToc && step.angleDeg != null) {
                val sweepWindow = min(180f, stepMs * 0.3f)
                val prevAngle = if (stepIdx > 0) peekSteps[stepIdx - 1].angleDeg else null
                val angleDeg = if (prevAngle != null && localMs < sweepWindow) {
                    val f = easeInOutCubic(localMs / sweepWindow)
                    prevAngle + (step.angleDeg - prevAngle) * f
                } else {
                    step.angleDeg
                }
                val lineFrac = if (stepIdx == 0 || prevAngle == null) {
                    easeOutCubic((localMs / min(160f, stepMs * 0.25f)).coerceIn(0f, 1f))
                } else {
                    1f
                }
                val ptrAlpha = globalFade * if (stepIdx == peekSteps.size - 1 && peekElapsed > stepsTotalMs) 0f else 1f
                if (ptrAlpha > 0.01f && lineFrac > 0.01f) {
                    val rad = Math.toRadians(angleDeg.toDouble())
                    val edgeR = r - 10f * sBase
                    val endX = (cx + edgeR * cos(rad)).toFloat()
                    val endY = (cy + edgeR * sin(rad)).toFloat()
                    val startX = cardRight + 6f * sBase
                    val startY = centerOffsetY
                    val curX = startX + (endX - startX) * lineFrac
                    val curY = startY + (endY - startY) * lineFrac

                    pointerLinePaint.color = withAlpha(modeColor, ptrAlpha * 0.85f)
                    pointerLinePaint.strokeWidth = 2.4f * sBase
                    canvas.drawLine(startX, startY, curX, curY, pointerLinePaint)

                    pointerDotPaint.color = withAlpha(modeColor, ptrAlpha)
                    pointerDotPaint.setShadowLayer(10f * sBase, 0f, 0f, withAlpha(modeColor, ptrAlpha))
                    canvas.drawCircle(curX, curY, 4.5f * sBase, pointerDotPaint)
                    pointerDotPaint.clearShadowLayer()
                    pointerDotPaint.color = withAlpha(android.graphics.Color.WHITE, ptrAlpha * 0.95f)
                    canvas.drawCircle(curX, curY, 2.2f * sBase, pointerDotPaint)
                }
            }

            // Staggered per-action rows
            peekTextPaint.textSize = 12.5f * sBase
            val fm = peekTextPaint.fontMetrics
            val iconAreaW = 28f * sBase
            val maxTextW = (cardW - iconAreaW - 22f * sBase).coerceAtLeast(20f)

            step.actions.forEachIndexed { i, item ->
                val enterDelay = i * 50f
                val enterDur = 120f
                val enterAlpha = ((localMs - enterDelay) / enterDur).coerceIn(0f, 1f)
                val enterSlide = (1f - easeOutCubic(enterAlpha)) * (8f * sBase)

                val exitDelay = (count - 1 - i) * 40f
                val exitStart = (stepMs - 140f - exitDelay).coerceAtLeast(enterDelay + enterDur)
                val exitAlpha = if (localMs > exitStart) {
                    1f - ((localMs - exitStart) / 110f).coerceIn(0f, 1f)
                } else 1f
                val exitSlide = if (localMs > exitStart) {
                    -((localMs - exitStart) / 110f).coerceIn(0f, 1f) * (5f * sBase)
                } else 0f

                val rowAlpha = enterAlpha * exitAlpha * globalFade
                if (rowAlpha > 0.01f) {
                    val rowTop = startTopY + i * (rowH + rowGap) + enterSlide + exitSlide
                    val rowCy = rowTop + rowH / 2f
                    cardRect.set(cardLeft, rowTop, cardRight, rowTop + rowH)

                    peekCardPaint.color = withAlpha(android.graphics.Color.parseColor("#161B26"), rowAlpha * 0.88f)
                    canvas.drawRoundRect(cardRect, rowH / 2f, rowH / 2f, peekCardPaint)
                    peekBorderPaint.color = withAlpha(modeColor, rowAlpha * 0.45f)
                    peekBorderPaint.strokeWidth = 1.2f * sBase
                    canvas.drawRoundRect(cardRect, rowH / 2f, rowH / 2f, peekBorderPaint)

                    // Gesture icon
                    val iconCx = cardLeft + 18f * sBase
                    peekIconPaint.color = withAlpha(modeColor, rowAlpha)
                    when (item.gestureType) {
                        "single" -> {
                            canvas.drawCircle(iconCx, rowCy, 3.2f * sBase, peekIconPaint)
                        }
                        "double" -> {
                            val d = 4.2f * sBase
                            canvas.drawCircle(iconCx - d, rowCy, 2.7f * sBase, peekIconPaint)
                            canvas.drawCircle(iconCx + d, rowCy, 2.7f * sBase, peekIconPaint)
                        }
                        "triple" -> {
                            val d = 6.2f * sBase
                            canvas.drawCircle(iconCx - d, rowCy, 2.3f * sBase, peekIconPaint)
                            canvas.drawCircle(iconCx, rowCy, 2.3f * sBase, peekIconPaint)
                            canvas.drawCircle(iconCx + d, rowCy, 2.3f * sBase, peekIconPaint)
                        }
                        "long" -> {
                            val bw = 11f * sBase
                            val bh = 4.2f * sBase
                            barRect.set(iconCx - bw / 2f, rowCy - bh / 2f, iconCx + bw / 2f, rowCy + bh / 2f)
                            canvas.drawRoundRect(barRect, bh / 2f, bh / 2f, peekIconPaint)
                        }
                        "toctoc" -> {
                            wristDrawable?.let { d ->
                                val half = (8.5f * sBase).roundToInt()
                                d.setBounds(
                                    (iconCx - half).roundToInt(),
                                    (rowCy - half).roundToInt(),
                                    (iconCx + half).roundToInt(),
                                    (rowCy + half).roundToInt()
                                )
                                d.setTint(withAlpha(modeColor, rowAlpha))
                                d.alpha = (rowAlpha * 255f).roundToInt().coerceIn(0, 255)
                                d.draw(canvas)
                            }
                        }
                    }

                    // Ellipsized action label
                    peekTextPaint.color = withAlpha(android.graphics.Color.WHITE, rowAlpha)
                    val ellipsized = TextUtils.ellipsize(item.label, peekTextPaint, maxTextW, TextUtils.TruncateAt.END)
                    canvas.drawText(
                        ellipsized,
                        0,
                        ellipsized.length,
                        cardLeft + iconAreaW + 6f * sBase,
                        rowCy - (fm.ascent + fm.descent) / 2f,
                        peekTextPaint
                    )
                }
            }
        }
    }
}

/**
 * Horizontal mode selector strip + smart mode header (large clickable color ball + clickable mode name)
 * mirroring the watch UI.
 */
@Composable
fun MobileModesHeaderCard(
    modes: List<WatchButtonMode>,
    selectedMode: WatchButtonMode,
    activeModeId: String,
    enabled: Boolean,
    onSelectMode: (String) -> Unit,
    onCreateMode: () -> Unit,
    onActivateMode: (String) -> Unit,
    onRenameClick: () -> Unit,
    onColorClick: () -> Unit,
    modeBody: @Composable (WatchButtonMode) -> Unit = {}
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val totalPages = modes.size + 1 // modes + "+ New" card
    val selectedIdx = modes.indexOfFirst { it.id == selectedMode.id }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = selectedIdx, pageCount = { totalPages })

    LaunchedEffect(selectedIdx) {
        if (pagerState.currentPage != selectedIdx && selectedIdx < modes.size) {
            pagerState.animateScrollToPage(selectedIdx)
        }
    }

    LaunchedEffect(pagerState.currentPage, modes) {
        val page = pagerState.currentPage
        if (page in modes.indices) {
            val targetId = modes[page].id
            if (targetId != selectedMode.id) {
                onSelectMode(targetId)
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 24.dp),
            pageSpacing = 12.dp,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            if (page < modes.size) {
                val m = modes[page]
                val modeColor = Color(m.colorArgb)
                val isActive = m.id == activeModeId

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.cardBg)
                        .drawWithContent {
                            drawContent()
                            val glowAlpha = if (isActive) 0.42f else 0.18f
                            val strokePx = 14.dp.toPx()
                            val blurPx = 22.dp.toPx()
                            val crPx = 20.dp.toPx()
                            drawIntoCanvas { canvas ->
                                val paint = android.graphics.Paint().apply {
                                    isAntiAlias = true
                                    style = android.graphics.Paint.Style.STROKE
                                    strokeWidth = strokePx
                                    color = modeColor.copy(alpha = glowAlpha).toArgb()
                                    maskFilter = android.graphics.BlurMaskFilter(blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
                                }
                                canvas.nativeCanvas.drawRoundRect(
                                    0f, 0f, size.width, size.height,
                                    crPx, crPx, paint
                                )
                            }
                        }
                        .border(
                            width = if (isActive) 2.dp else 1.2.dp,
                            color = if (isActive) modeColor else modeColor.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(20.dp)
                        )
                        .padding(14.dp)
                ) {
                    // Mode Header Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(modeColor)
                                .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                .clickable(enabled = enabled) {
                                    if (m.id != selectedMode.id) onSelectMode(m.id)
                                    onColorClick()
                                }
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled) {
                                    if (m.id != selectedMode.id) onSelectMode(m.id)
                                    onRenameClick()
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = m.name,
                                    color = palette.textPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = "${page + 1}/${modes.size} · ${stringResource(R.string.mode_tap_to_edit_hint)}",
                                color = palette.textSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isActive) modeColor.copy(alpha = 0.22f) else palette.bg)
                                .border(1.dp, if (isActive) modeColor else palette.border, RoundedCornerShape(999.dp))
                                .clickable(enabled = enabled && !isActive) { onActivateMode(m.id) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            if (isActive) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = modeColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = if (isActive) stringResource(R.string.mode_badge_active) else stringResource(R.string.mode_btn_activate),
                                color = if (isActive) modeColor else palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }

                    HorizontalDivider(color = palette.border.copy(alpha = 0.6f))

                    // Mode buttons & gestures body inside the carousel card
                    modeBody(m)
                }
            } else {
                // "+ New mode" card
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF00E676).copy(alpha = 0.12f))
                        .border(1.5.dp, Color(0xFF00E676).copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                        .clickable(enabled = enabled) { onCreateMode() }
                        .padding(horizontal = 14.dp, vertical = 22.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = Color(0xFF00E676),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.mode_add_short),
                        color = Color(0xFF00E676),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }

        // Clickable dot indicator row
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            modes.forEachIndexed { idx, m ->
                val isPage = pagerState.currentPage == idx
                val mc = Color(m.colorArgb)
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(if (isPage) 10.dp else 7.dp)
                        .clip(CircleShape)
                        .background(if (isPage) mc else mc.copy(alpha = 0.35f))
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        }
                )
            }
            val isAddPage = pagerState.currentPage == modes.size
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = if (isAddPage) Color(0xFF00E676) else Color(0xFF00E676).copy(alpha = 0.45f),
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(if (isAddPage) 15.dp else 12.dp)
                    .clip(CircleShape)
                    .clickable {
                        scope.launch { pagerState.animateScrollToPage(modes.size) }
                    }
            )
        }
    }
}
