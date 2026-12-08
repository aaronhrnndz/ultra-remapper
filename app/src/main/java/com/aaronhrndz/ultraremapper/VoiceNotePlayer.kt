package com.aaronhrndz.ultraremapper

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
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
 * with pause/resume, playback speed (1x / 1.5x / 2x), and bezel volume control.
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

    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var timeoutRunnable: Runnable? = null
    private var progressRunnable: Runnable? = null

    fun openList(context: Context) {
        val appCtx = context.applicationContext
        stopMediaOnly(appCtx)
        cancelTimeout()
        cancelled = false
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
        acquireWakeLock(appCtx, 60_000L)
        scheduleTimeout(appCtx, Screen.LOADING_LIST)
        CompanionSyncService.sendPhoneAction(appCtx, "phone_whatsapp_audio")
    }

    fun onListMessage(context: Context, jsonStr: String) {
        val appCtx = context.applicationContext
        if (cancelled) return
        cancelTimeout()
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
        stopMediaOnly(appCtx)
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
        acquireWakeLock(appCtx, 60_000L)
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
        stopMediaOnly(context)

        try {
            val audio = context.getSystemService(AudioManager::class.java)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            if (audio != null) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS ||
                            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                        ) {
                            pauseInternal()
                        }
                    }
                    .build()
                audioFocusRequest = req
                audio.requestAudioFocus(req)
            }

            val currentSpeed = _uiState.value.speed
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    progressRunnable?.let { mainHandler.removeCallbacks(it) }
                    _uiState.update {
                        it.copy(
                            isPlaying = false,
                            currentPosMs = it.durationMs
                        )
                    }
                }
                setOnErrorListener { _, _, _ ->
                    stopMediaOnly(context)
                    releaseWakeLock()
                    _uiState.update {
                        it.copy(
                            screen = Screen.ERROR,
                            isPlaying = false,
                            errorMessage = context.getString(R.string.voicenote_err_playback)
                        )
                    }
                    true
                }
                prepare()
                try {
                    playbackParams = playbackParams.setSpeed(currentSpeed)
                } catch (_: Exception) {}
                start()
            }
            mediaPlayer = mp
            _uiState.update {
                it.copy(
                    screen = Screen.PLAYER,
                    isPlaying = true,
                    currentPosMs = 0,
                    durationMs = mp.duration.coerceAtLeast(1)
                )
            }
            startPlaybackProgressLoop(mp)
        } catch (_: Exception) {
            stopMediaOnly(context)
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
        val mp = mediaPlayer ?: return
        try {
            if (mp.isPlaying) {
                pauseInternal()
            } else {
                try {
                    mp.playbackParams = mp.playbackParams.setSpeed(_uiState.value.speed)
                } catch (_: Exception) {}
                mp.start()
                _uiState.update { it.copy(isPlaying = true) }
                startPlaybackProgressLoop(mp)
            }
        } catch (_: Exception) {}
    }

    private fun pauseInternal() {
        try {
            mediaPlayer?.let { if (it.isPlaying) it.pause() }
        } catch (_: Exception) {}
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        _uiState.update { it.copy(isPlaying = false) }
    }

    fun cycleSpeed() {
        val next = when (_uiState.value.speed) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _uiState.update { it.copy(speed = next) }
        val mp = mediaPlayer ?: return
        try {
            val wasPlaying = mp.isPlaying
            mp.playbackParams = mp.playbackParams.setSpeed(next)
            if (!wasPlaying && mp.isPlaying) {
                mp.pause()
            }
        } catch (_: Exception) {}
    }

    fun backToList(context: Context) {
        val appCtx = context.applicationContext
        cancelled = true
        cancelTimeout()
        stopMediaOnly(appCtx)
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

    fun adjustVolume(context: Context, direction: Int) {
        try {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
        } catch (_: Exception) {}
    }

    private fun startPlaybackProgressLoop(mp: MediaPlayer) {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (mediaPlayer !== mp) return
                try {
                    if (mp.isPlaying) {
                        val pos = mp.currentPosition.coerceAtLeast(0)
                        val dur = mp.duration.coerceAtLeast(1)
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
        mainHandler.post {
            stopMediaOnly(context.applicationContext)
            releaseWakeLock()
        }
    }

    private fun stopMediaOnly(context: Context) {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
        try {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {}
        mediaPlayer = null

        audioFocusRequest?.let { req ->
            try {
                context.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(req)
            } catch (_: Exception) {}
        }
        audioFocusRequest = null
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
