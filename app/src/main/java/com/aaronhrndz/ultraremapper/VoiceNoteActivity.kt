package com.aaronhrndz.ultraremapper

import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.aaronhrndz.ultraremapper.ui.MatArrowBackIcon
import com.aaronhrndz.ultraremapper.ui.MatMicIcon
import com.aaronhrndz.ultraremapper.ui.MatPauseIcon
import com.aaronhrndz.ultraremapper.ui.MatPlayIcon
import com.aaronhrndz.ultraremapper.ui.MatRefreshIcon
import com.aaronhrndz.ultraremapper.ui.MatVolumeIcon

class VoiceNoteActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cur = VoiceNotePlayer.uiState.value
        if (cur.screen != VoiceNotePlayer.Screen.PLAYER && cur.screen != VoiceNotePlayer.Screen.DOWNLOADING) {
            VoiceNotePlayer.openList(this)
        } else {
            VoiceNotePlayer.refreshVolume(this)
        }
        setContent {
            MaterialTheme {
                val state by VoiceNotePlayer.uiState.collectAsState()
                VoiceNoteScreen(
                    state = state,
                    onSelectItem = { VoiceNotePlayer.requestPlay(this, it) },
                    onTogglePlayPause = { VoiceNotePlayer.togglePlayPause() },
                    onCycleSpeed = { VoiceNotePlayer.cycleSpeed() },
                    onBackToList = { VoiceNotePlayer.backToList(this) },
                    onRetry = { VoiceNotePlayer.openList(this) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        VoiceNotePlayer.refreshVolume(this)
    }

    override fun onGenericMotionEvent(event: MotionEvent?): Boolean {
        if (event != null &&
            event.action == MotionEvent.ACTION_SCROLL &&
            event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER) &&
            VoiceNotePlayer.uiState.value.screen == VoiceNotePlayer.Screen.PLAYER
        ) {
            val delta = -event.getAxisValue(MotionEvent.AXIS_SCROLL)
            if (delta != 0f) {
                VoiceNotePlayer.adjustVolume(this, if (delta > 0f) +1 else -1)
            }
            return true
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
    onSelectItem: (VoiceNotePlayer.VoiceNoteItem) -> Unit,
    onTogglePlayPause: () -> Unit,
    onCycleSpeed: () -> Unit,
    onBackToList: () -> Unit,
    onRetry: () -> Unit
) {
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
                        color = Color.White,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            VoiceNotePlayer.Screen.LIST -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Text(
                            text = stringResource(R.string.voicenote_picker_title),
                            color = WaGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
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
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${item.sizeKb} KB",
                                    color = Color(0xFF9AA3AE),
                                    fontSize = 11.5.sp,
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
                        color = Color.White,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    ProgressBar(progress = state.downloadProgress)
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(CardDark)
                            .clickable { onBackToList() }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        MatArrowBackIcon(tint = Color.White, size = 18.dp)
                    }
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

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 26.dp, vertical = 18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(CardDark)
                                    .clickable { onBackToList() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                MatArrowBackIcon(tint = Color.White, size = 16.dp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = state.selectedItem?.time ?: "",
                                color = Color(0xFFB8C0CC),
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(WaGreen)
                                    .clickable { onTogglePlayPause() },
                                contentAlignment = Alignment.Center
                            ) {
                                if (state.isPlaying) {
                                    MatPauseIcon(tint = Color.Black, size = 24.dp)
                                } else {
                                    MatPlayIcon(tint = Color.Black, size = 24.dp)
                                }
                            }

                            Spacer(Modifier.width(12.dp))

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CardDark)
                                    .clickable { onCycleSpeed() }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = speedLabel,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        ProgressBar(progress = progress)

                        Spacer(Modifier.height(6.dp))

                        Text(
                            text = "${VoiceNotePlayer.formatMs(state.currentPosMs)} / ${VoiceNotePlayer.formatMs(state.durationMs)}",
                            color = Color(0xFFB8C0CC),
                            fontSize = 11.5.sp
                        )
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
                        color = Color(0xFFFF6B6B),
                        fontSize = 13.sp,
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
            val strokePx = 4.dp.toPx()
            val inset = strokePx / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            // Right-edge bezel volume arc: bottom (+35 deg) to top (-35 deg)
            drawArc(
                color = Color(0x38FFFFFF),
                startAngle = -35f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (clamped > 0f) {
                val activeSweep = 70f * clamped
                drawArc(
                    color = WaGreen,
                    startAngle = 35f - activeSweep,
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
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp)
        ) {
            MatVolumeIcon(tint = Color(0xCCB8C0CC), size = 14.dp)
        }
    }
}

@Composable
private fun ProgressBar(progress: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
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
