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
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * Coordinates requesting the latest WhatsApp Voice Note from the phone companion,
 * receiving it via Wear OS ChannelClient with live progress overlay, and playing it on the watch.
 */
object VoiceNotePlayer {
    data class VoiceNoteItem(
        val id: String,
        val time: String,
        val sizeKb: Long
    )

    private enum class State { IDLE, CONNECTING, PICKING, DOWNLOADING, PLAYING }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var state: State = State.IDLE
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

    fun trigger(context: Context) {
        val appCtx = context.applicationContext
        if (state != State.IDLE) {
            stop(appCtx)
            return
        }

        cancelled = false
        expectedSize = -1L
        expectedExt = "opus"
        state = State.CONNECTING

        acquireWakeLock(appCtx, 60_000L)
        VoiceNoteOverlayManager.setOnTapListener { stop(appCtx) }
        VoiceNoteOverlayManager.showLoading(appCtx, appCtx.getString(R.string.voicenote_connecting))

        scheduleTimeout(appCtx)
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
                state = State.IDLE
                releaseWakeLock()
                VoiceNoteOverlayManager.showError(appCtx, appCtx.getString(R.string.voicenote_err_not_found))
                return
            }
            state = State.PICKING
            VoiceNoteOverlayManager.showPicker(
                appCtx,
                items,
                onSelect = { item -> requestPlay(appCtx, item) },
                onDismiss = { stop(appCtx) }
            )
        } catch (_: Exception) {
            state = State.IDLE
            releaseWakeLock()
            VoiceNoteOverlayManager.showError(appCtx, appCtx.getString(R.string.voicenote_err_playback))
        }
    }

    private fun requestPlay(context: Context, item: VoiceNoteItem) {
        val appCtx = context.applicationContext
        cancelled = false
        expectedSize = -1L
        expectedExt = item.id.substringAfterLast('.', "opus").ifBlank { "opus" }
        state = State.CONNECTING
        acquireWakeLock(appCtx, 60_000L)
        VoiceNoteOverlayManager.setOnTapListener { stop(appCtx) }
        VoiceNoteOverlayManager.showLoading(appCtx, appCtx.getString(R.string.voicenote_connecting))
        scheduleTimeout(appCtx)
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
                    state = State.DOWNLOADING
                    VoiceNoteOverlayManager.updateProgress(
                        appCtx,
                        appCtx.getString(R.string.voicenote_downloading, 0),
                        progress = 0f,
                        indeterminate = expectedSize <= 0L
                    )
                }
                "error" -> {
                    cancelTimeout()
                    state = State.IDLE
                    releaseWakeLock()
                    val msgRes = when (obj.optString("error")) {
                        "permission" -> R.string.voicenote_err_permission
                        "not_found" -> R.string.voicenote_err_not_found
                        else -> R.string.voicenote_err_playback
                    }
                    VoiceNoteOverlayManager.showError(appCtx, appCtx.getString(msgRes))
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
        state = State.DOWNLOADING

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
                                    VoiceNoteOverlayManager.updateProgress(
                                        appCtx,
                                        appCtx.getString(R.string.voicenote_downloading, pct),
                                        progress = pct / 100f,
                                        indeterminate = false
                                    )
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
                state = State.IDLE
                releaseWakeLock()
                VoiceNoteOverlayManager.showError(appCtx, appCtx.getString(R.string.voicenote_err_playback))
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
                            stop(context)
                        }
                    }
                    .build()
                audioFocusRequest = req
                audio.requestAudioFocus(req)
            }

            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(file.absolutePath)
                setOnCompletionListener { stop(context) }
                setOnErrorListener { _, _, _ ->
                    state = State.IDLE
                    stopMediaOnly(context)
                    releaseWakeLock()
                    VoiceNoteOverlayManager.showError(context, context.getString(R.string.voicenote_err_playback))
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            state = State.PLAYING
            startPlaybackProgressLoop(context, mp)
        } catch (_: Exception) {
            state = State.IDLE
            stopMediaOnly(context)
            releaseWakeLock()
            VoiceNoteOverlayManager.showError(context, context.getString(R.string.voicenote_err_playback))
        }
    }

    private fun startPlaybackProgressLoop(context: Context, mp: MediaPlayer) {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (state != State.PLAYING || mediaPlayer !== mp) return
                try {
                    if (mp.isPlaying) {
                        val pos = mp.currentPosition.coerceAtLeast(0)
                        val dur = mp.duration.coerceAtLeast(1)
                        val timeLabel = "${formatMs(pos)} / ${formatMs(dur)}"
                        VoiceNoteOverlayManager.updateProgress(
                            context,
                            context.getString(R.string.voicenote_playing, timeLabel),
                            progress = pos.toFloat() / dur.toFloat(),
                            indeterminate = false
                        )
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
        state = State.IDLE
        cancelTimeout()
        mainHandler.post {
            stopMediaOnly(context)
            releaseWakeLock()
            VoiceNoteOverlayManager.dismiss()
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

    private fun scheduleTimeout(context: Context) {
        cancelTimeout()
        val r = Runnable {
            if (state == State.CONNECTING) {
                cancelled = true
                state = State.IDLE
                releaseWakeLock()
                VoiceNoteOverlayManager.showError(context, context.getString(R.string.voicenote_err_timeout))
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

    private fun formatMs(ms: Int): String {
        val totalSec = ms / 1000
        val min = totalSec / 60
        val sec = totalSec % 60
        return "%d:%02d".format(min, sec)
    }
}
