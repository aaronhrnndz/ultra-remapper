package com.aaronhrndz.ultraremapper

import android.content.Intent
import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.aaronhrndz.ultraremapper.ui.MatMicIcon
import com.aaronhrndz.ultraremapper.ui.MatPauseIcon
import com.aaronhrndz.ultraremapper.ui.MatPlayIcon
import com.aaronhrndz.ultraremapper.ui.MatRefreshIcon
import com.aaronhrndz.ultraremapper.ui.MatVolumeIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VoiceNoteActivity : ComponentActivity() {

    private var listStateRef: LazyListState? = null
    private val uiScope = CoroutineScope(Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VoiceNotePlayer.openList(this)
        setContent {
            MaterialTheme {
                val state by VoiceNotePlayer.uiState.collectAsState()
                val listState = rememberLazyListState()
                listStateRef = listState
                VoiceNoteScreen(
                    state = state,
                    listState = listState,
                    onSelectItem = { VoiceNotePlayer.requestPlay(this, it) },
                    onTogglePlayPause = { VoiceNotePlayer.togglePlayPause() },
                    onCycleSpeed = { VoiceNotePlayer.cycleSpeed() },
                    onBackToList = { VoiceNotePlayer.backToList(this) },
                    onRetry = { VoiceNotePlayer.openList(this) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        VoiceNotePlayer.openList(this)
    }

    override fun onResume() {
        super.onResume()
        VoiceNotePlayer.refreshVolume(this)
    }

    override fun onStop() {
        VoiceNotePlayer.stop(this)
        if (!isFinishing) {
            finish()
        }
        super.onStop()
    }

    override fun onGenericMotionEvent(event: MotionEvent?): Boolean {
        if (event != null &&
            event.action == MotionEvent.ACTION_SCROLL &&
            event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)
        ) {
            val delta = -event.getAxisValue(MotionEvent.AXIS_SCROLL)
            if (delta != 0f) {
                when (VoiceNotePlayer.uiState.value.screen) {
                    VoiceNotePlayer.Screen.PLAYER -> {
                        VoiceNotePlayer.adjustVolume(this, if (delta > 0f) +1 else -1)
                        return true
                    }
                    VoiceNotePlayer.Screen.LIST -> {
                        val ls = listStateRef
                        if (ls != null) {
                            uiScope.launch { ls.scrollBy(delta * 96f) }
                            return true
                        }
                    }
                    else -> {}
                }
            }
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onDestroy() {
        if (isFinishing) {
            VoiceNotePlayer.stop(this)
        }
        super.onDestroy()
    }
}

private val WaGreen = Color(0xFF25D366)
private val CardDark = Color(0xFF1C2026)

@Composable
private fun VoiceNoteScreen(
    state: VoiceNotePlayer.UiState,
    listState: LazyListState,
    onSelectItem: (VoiceNotePlayer.VoiceNoteItem) -> Unit,
    onTogglePlayPause: () -> Unit,
    onCycleSpeed: () -> Unit,
    onBackToList: () -> Unit,
    onRetry: () -> Unit
) {
    BackHandler(
        enabled = state.screen == VoiceNotePlayer.Screen.PLAYER || state.screen == VoiceNotePlayer.Screen.DOWNLOADING
    ) {
        onBackToList()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        when (state.screen) {
            VoiceNotePlayer.Screen.LOADING_LIST -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(20.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.voicenote_connecting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
            }

            VoiceNotePlayer.Screen.LIST -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Text(
                            text = stringResource(R.string.voicenote_picker_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = WaGreen,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                        )
                    }
                    items(state.items, key = { it.id }) { item ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(CardDark)
                                .clickable { onSelectItem(item) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    MatMicIcon(tint = WaGreen, size = 16.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = item.time,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${item.sizeKb} KB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF9AA3AE),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            VoiceNotePlayer.Screen.DOWNLOADING -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                ) {
                    Text(
                        text = stringResource(R.string.voicenote_downloading, state.downloadPercent),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White
                    )
                    Spacer(Modifier.height(10.dp))
                    ProgressBar(progress = state.downloadProgress, widthFraction = 0.86f)
                }
            }

            VoiceNotePlayer.Screen.PLAYER -> {
                val dur = state.durationMs.coerceAtLeast(1)
                val progress = (state.currentPosMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                val speedLabel = when (state.speed) {
                    1.5f -> "1.5x"
                    2.0f -> "2x"
                    else -> "1x"
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    VolumeArcIndicator(volumeFraction = state.volumeFraction)

                    Text(
                        text = state.selectedItem?.time ?: "",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 20.dp)
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(WaGreen)
                            .clickable { onTogglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isPlaying) {
                            MatPauseIcon(tint = Color.Black, size = 30.dp)
                        } else {
                            MatPlayIcon(tint = Color.Black, size = 30.dp)
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        ProgressBar(progress = progress, widthFraction = 0.56f)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${VoiceNotePlayer.formatMs(state.currentPosMs)} / ${VoiceNotePlayer.formatMs(state.durationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB8C0CC)
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardDark)
                                .clickable { onCycleSpeed() }
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = speedLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            VoiceNotePlayer.Screen.ERROR -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(22.dp)
                ) {
                    Text(
                        text = state.errorMessage ?: stringResource(R.string.voicenote_err_playback),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFFF6B6B),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(CardDark)
                            .clickable { onRetry() }
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        MatRefreshIcon(tint = Color.White, size = 20.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeArcIndicator(volumeFraction: Float) {
    val clamped = volumeFraction.coerceIn(0f, 1f)
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 7.dp.toPx()
            val inset = strokePx / 2f + 5.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            // Samsung One UI Watch-style thick short left volume arc (158..202 deg)
            drawArc(
                color = Color(0x38FFFFFF),
                startAngle = 158f,
                sweepAngle = 44f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (clamped > 0f) {
                val activeSweep = 44f * clamped
                drawArc(
                    color = WaGreen,
                    startAngle = 158f,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 18.dp)
        ) {
            MatVolumeIcon(tint = Color(0xCCB8C0CC), size = 14.dp)
        }
    }
}

@Composable
private fun ProgressBar(progress: Float, widthFraction: Float = 0.88f) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0x3DFFFFFF))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(WaGreen)
        )
    }
}
