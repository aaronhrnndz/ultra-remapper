package com.aaronhrndz.ultraremapper

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * Coordinates requesting recent WhatsApp Voice Notes from the phone companion,
 * receiving the selected file via Wear OS ChannelClient, and playing it on the watch
 * via Media3 ExoPlayer (with real 1x / 1.5x / 2x speed on .opus) and bezel volume control.
 */
object VoiceNotePlayer {
    data class VoiceNoteItem(
        val id: String,
        val time: String,
        val sizeKb: Long
    )

    enum class Screen { LOADING_LIST, LIST, DOWNLOADING, PLAYER, ERROR }

    data class UiState(
        val screen: Screen = Screen.LOADING_LIST,
        val items: List<VoiceNoteItem> = emptyList(),
        val selectedItem: VoiceNoteItem? = null,
        val downloadProgress: Float = 0f,
        val downloadPercent: Int = 0,
        val isPlaying: Boolean = false,
        val currentPosMs: Int = 0,
        val durationMs: Int = 0,
        val speed: Float = 1.0f,
        val volumeFraction: Float = 0.5f,
        val errorMessage: String? = null
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var expectedSize: Long = -1L
    @Volatile
    private var expectedExt: String = "opus"
    @Volatile
    private var cancelled: Boolean = false

    private var exoPlayer: ExoPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var timeoutRunnable: Runnable? = null
    private var progressRunnable: Runnable? = null

    fun openList(context: Context) {
        val appCtx = context.applicationContext
        stopMediaOnly()
        cancelTimeout()
        cancelled = false
        refreshVolume(appCtx)
        _uiState.update {
            it.copy(
                screen = Screen.LOADING_LIST,
                selectedItem = null,
                downloadProgress = 0f,
                downloadPercent = 0,
                isPlaying = false,
                currentPosMs = 0,
                durationMs = 0,
                errorMessage = null
            )
        }
        acquireWakeLock(appCtx, 15_000L)
        scheduleTimeout(appCtx, Screen.LOADING_LIST)
        CompanionSyncService.sendPhoneAction(appCtx, "phone_whatsapp_audio")
    }

    fun onListMessage(context: Context, jsonStr: String) {
        val appCtx = context.applicationContext
        if (cancelled) return
        cancelTimeout()
        releaseWakeLock()
        try {
            val obj = JSONObject(jsonStr)
            val arr = obj.optJSONArray("items")
            val items = mutableListOf<VoiceNoteItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    val id = it.optString("id")
                    if (id.isNotBlank()) {
                        items.add(
                            VoiceNoteItem(
                                id = id,
                                time = it.optString("time", ""),
                                sizeKb = it.optLong("sizeKb", 1L)
                            )
                        )
                    }
                }
            }
            if (items.isEmpty()) {
                releaseWakeLock()
                _uiState.update {
                    it.copy(
                        screen = Screen.ERROR,
                        errorMessage = appCtx.getString(R.string.voicenote_err_not_found)
                    )
                }
                return
            }
            _uiState.update {
                it.copy(
                    screen = Screen.LIST,
                    items = items,
                    errorMessage = null
                )
            }
        } catch (_: Exception) {
            releaseWakeLock()
            _uiState.update {
                it.copy(
                    screen = Screen.ERROR,
                    errorMessage = appCtx.getString(R.string.voicenote_err_playback)
                )
            }
        }
    }

    fun requestPlay(context: Context, item: VoiceNoteItem) {
        val appCtx = context.applicationContext
        stopMediaOnly()
        cancelled = false
        expectedSize = -1L
        expectedExt = item.id.substringAfterLast('.', "opus").ifBlank { "opus" }
        _uiState.update {
            it.copy(
                screen = Screen.DOWNLOADING,
                selectedItem = item,
                downloadProgress = 0f,
                downloadPercent = 0,
                isPlaying = false,
                currentPosMs = 0,
                durationMs = 0,
                errorMessage = null
            )
        }
        acquireWakeLock(appCtx, 20_000L)
        scheduleTimeout(appCtx, Screen.DOWNLOADING)
        CompanionSyncService.sendPhoneAction(appCtx, "phone_whatsapp_audio_play:${item.id}")
    }

    fun onStatusMessage(context: Context, jsonStr: String) {
        val appCtx = context.applicationContext
        try {
            val obj = JSONObject(jsonStr)
            when (obj.optString("status")) {
                "sending" -> {
                    if (cancelled) return
                    cancelTimeout()
                    expectedSize = obj.optLong("size", -1L)
                    val name = obj.optString("name", "last_voice.opus")
                    expectedExt = name.substringAfterLast('.', "opus").ifBlank { "opus" }
                    _uiState.update {
                        it.copy(
                            screen = Screen.DOWNLOADING,
                            downloadProgress = 0f,
                            downloadPercent = 0
                        )
                    }
                }
                "error" -> {
                    cancelTimeout()
                    releaseWakeLock()
                    val msgRes = when (obj.optString("error")) {
                        "permission" -> R.string.voicenote_err_permission
                        "not_found" -> R.string.voicenote_err_not_found
                        else -> R.string.voicenote_err_playback
                    }
                    _uiState.update {
                        it.copy(
                            screen = Screen.ERROR,
                            errorMessage = appCtx.getString(msgRes)
                        )
                    }
                }
            }
        } catch (_: Exception) {}
    }

    fun onChannelOpened(context: Context, channel: ChannelClient.Channel) {
        val appCtx = context.applicationContext
        if (cancelled) {
            ioExecutor.execute {
                try { Tasks.await(Wearable.getChannelClient(appCtx).close(channel)) } catch (_: Exception) {}
            }
            return
        }

        cancelTimeout()
        ioExecutor.execute {
            val outFile = File(appCtx.cacheDir, "last_wa_voice.$expectedExt")
            var totalRead = 0L
            var lastReportedPct = -1
            try {
                val input = Tasks.await(Wearable.getChannelClient(appCtx).getInputStream(channel))
                input.use { ins ->
                    FileOutputStream(outFile).use { fos ->
                        val buf = ByteArray(4096)
                        while (!cancelled) {
                            val n = ins.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                            totalRead += n
                            if (expectedSize > 0L) {
                                val pct = ((totalRead * 100L) / expectedSize).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    _uiState.update {
                                        it.copy(
                                            downloadProgress = pct / 100f,
                                            downloadPercent = pct
                                        )
                                    }
                                }
                            }
                        }
                        fos.flush()
                    }
                }
            } catch (_: Exception) {
                totalRead = 0L
            } finally {
                try { Tasks.await(Wearable.getChannelClient(appCtx).close(channel)) } catch (_: Exception) {}
            }

            if (cancelled) return@execute
            if (totalRead <= 0L || !outFile.exists()) {
                releaseWakeLock()
                _uiState.update {
                    it.copy(
                        screen = Screen.ERROR,
                        errorMessage = appCtx.getString(R.string.voicenote_err_playback)
                    )
                }
                return@execute
            }

            mainHandler.post { playFile(appCtx, outFile) }
        }
    }

    private fun playFile(context: Context, file: File) {
        if (cancelled) return
        stopMediaOnly()
        refreshVolume(context)

        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build()

            val player = ExoPlayer.Builder(context)
                .setAudioAttributes(attrs, true)
                .build()

            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            player.setPlaybackSpeed(_uiState.value.speed)
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (exoPlayer !== player) return
                    when (playbackState) {
                        Player.STATE_READY -> {
                            val dur = player.duration.coerceAtLeast(1L).toInt()
                            _uiState.update { it.copy(durationMs = dur) }
                        }
                        Player.STATE_ENDED -> {
                            progressRunnable?.let { mainHandler.removeCallbacks(it) }
                            releaseWakeLock()
                            _uiState.update {
                                it.copy(
                                    isPlaying = false,
                                    currentPosMs = it.durationMs
                                )
                            }
                        }
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (exoPlayer !== player) return
                    _uiState.update { it.copy(isPlaying = isPlaying) }
                    if (isPlaying) {
                        val rem = (player.duration - player.currentPosition + 5000L).coerceIn(10_000L, 120_000L)
                        acquireWakeLock(context.applicationContext, rem)
                        startPlaybackProgressLoop(player)
                    } else {
                        releaseWakeLock()
                        progressRunnable?.let { mainHandler.removeCallbacks(it) }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (exoPlayer !== player) return
                    stopMediaOnly()
                    releaseWakeLock()
                    _uiState.update {
                        it.copy(
                            screen = Screen.ERROR,
                            isPlaying = false,
                            errorMessage = context.getString(R.string.voicenote_err_playback)
                        )
                    }
                }
            })

            player.prepare()
            player.play()
            exoPlayer = player

            _uiState.update {
                it.copy(
                    screen = Screen.PLAYER,
                    isPlaying = true,
                    currentPosMs = 0,
                    durationMs = 1
                )
            }
        } catch (_: Exception) {
            stopMediaOnly()
            releaseWakeLock()
            _uiState.update {
                it.copy(
                    screen = Screen.ERROR,
                    isPlaying = false,
                    errorMessage = context.getString(R.string.voicenote_err_playback)
                )
            }
        }
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        try {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
                player.play()
            } else if (player.isPlaying) {
                player.pause()
            } else {
                player.play()
            }
        } catch (_: Exception) {}
    }

    fun cycleSpeed() {
        val next = when (_uiState.value.speed) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _uiState.update { it.copy(speed = next) }
        try {
            exoPlayer?.setPlaybackSpeed(next)
        } catch (_: Exception) {}
    }

    fun backToList(context: Context) {
        val appCtx = context.applicationContext
        cancelled = true
        cancelTimeout()
        stopMediaOnly()
        releaseWakeLock()
        if (_uiState.value.items.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    screen = Screen.LIST,
                    selectedItem = null,
                    isPlaying = false,
                    currentPosMs = 0,
                    durationMs = 0
                )
            }
        } else {
            openList(appCtx)
        }
    }

    fun refreshVolume(context: Context) {
        try {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            _uiState.update { it.copy(volumeFraction = (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)) }
        } catch (_: Exception) {}
    }

    fun adjustVolume(context: Context, direction: Int) {
        try {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                0
            )
            refreshVolume(context)
        } catch (_: Exception) {}
    }

    private fun startPlaybackProgressLoop(player: ExoPlayer) {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (exoPlayer !== player) return
                try {
                    if (player.isPlaying) {
                        val pos = player.currentPosition.coerceAtLeast(0L).toInt()
                        val dur = player.duration.coerceAtLeast(1L).toInt()
                        _uiState.update {
                            it.copy(
                                isPlaying = true,
                                currentPosMs = pos,
                                durationMs = dur
                            )
                        }
                        mainHandler.postDelayed(this, 200L)
                    }
                } catch (_: Exception) {}
            }
        }
        progressRunnable = r
        mainHandler.post(r)
    }

    fun stop(context: Context) {
        cancelled = true
        cancelTimeout()
        _uiState.value = UiState(volumeFraction = _uiState.value.volumeFraction)
        mainHandler.post {
            stopMediaOnly()
            releaseWakeLock()
        }
    }

    private fun stopMediaOnly() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
        try {
            exoPlayer?.release()
        } catch (_: Exception) {}
        exoPlayer = null
    }

    private fun scheduleTimeout(context: Context, expectedScreen: Screen) {
        cancelTimeout()
        val r = Runnable {
            if (_uiState.value.screen == expectedScreen) {
                cancelled = true
                releaseWakeLock()
                _uiState.update {
                    it.copy(
                        screen = Screen.ERROR,
                        errorMessage = context.getString(R.string.voicenote_err_timeout)
                    )
                }
            }
        }
        timeoutRunnable = r
        mainHandler.postDelayed(r, 15_000L)
    }

    private fun cancelTimeout() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    private fun acquireWakeLock(context: Context, timeoutMs: Long) {
        try {
            val pm = context.getSystemService(PowerManager::class.java) ?: return
            val wl = wakeLock ?: pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "UltraRemapper:VoiceNoteWakeLock"
            ).apply {
                setReferenceCounted(false)
                wakeLock = this
            }
            wl.acquire(timeoutMs)
        } catch (_: Exception) {}
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {}
    }

    fun formatMs(ms: Int): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val min = totalSec / 60
        val sec = totalSec % 60
        return "%d:%02d".format(min, sec)
    }
}
