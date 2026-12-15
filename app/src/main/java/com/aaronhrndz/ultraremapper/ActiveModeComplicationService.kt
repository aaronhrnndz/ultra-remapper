package com.aaronhrndz.ultraremapper

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService

class ActiveModeTapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        val state = ModeStore.getState(appCtx)
        if (state.modes.size > 1) {
            ModeStore.cycleMode(appCtx, delta = 1, showOverlay = true)
        } else {
            HapticFeedbackHelper.playUiTap(appCtx)
            val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appCtx.startActivity(launchIntent)
        }
    }
}

class ActiveModeComplicationService : SuspendingComplicationDataSourceService() {

    companion object {
        fun requestUpdate(context: Context) {
            val appCtx = context.applicationContext
            try {
                val requester = ComplicationDataSourceUpdateRequester.create(
                    appCtx,
                    ComponentName(appCtx, ActiveModeComplicationService::class.java)
                )
                requester.requestUpdateAll()
            } catch (_: Throwable) {}
        }
    }

    private fun buildTapPendingIntent(): PendingIntent {
        val intent = Intent(this, ActiveModeTapReceiver::class.java)
        return PendingIntent.getBroadcast(
            this,
            9012,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        return buildData(
            type = type,
            modeName = getString(R.string.mode_default_name),
            modeIndex = 0,
            modeTotal = 3,
            tapAction = null
        )
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val state = ModeStore.getState(this)
        val active = state.activeMode
        val idx = state.modes.indexOfFirst { it.id == active.id }.coerceAtLeast(0)
        val total = state.modes.size.coerceAtLeast(1)
        return buildData(
            type = request.complicationType,
            modeName = active.name,
            modeIndex = idx,
            modeTotal = total,
            tapAction = buildTapPendingIntent()
        )
    }

    private fun buildData(
        type: ComplicationType,
        modeName: String,
        modeIndex: Int,
        modeTotal: Int,
        tapAction: PendingIntent?
    ): ComplicationData? {
        val desc = PlainComplicationText.Builder(modeName).build()
        val monoIcon = Icon.createWithResource(this, R.drawable.ic_mode_complication)
        val monoImage = MonochromaticImage.Builder(monoIcon).build()
        val indexLabel = "${modeIndex + 1}/$modeTotal"

        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder(modeName).build(),
                contentDescription = desc
            ).apply {
                if (modeTotal > 1) {
                    setTitle(PlainComplicationText.Builder(indexLabel).build())
                }
            }
                .setMonochromaticImage(monoImage)
                .setTapAction(tapAction)
                .build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder(modeName).build(),
                contentDescription = desc
            )
                .setTitle(PlainComplicationText.Builder(getString(R.string.complication_active_mode_title)).build())
                .setMonochromaticImage(monoImage)
                .setTapAction(tapAction)
                .build()

            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(
                value = (modeIndex + 1).toFloat(),
                min = 0f,
                max = modeTotal.toFloat(),
                contentDescription = desc
            )
                .setText(PlainComplicationText.Builder(modeName).build())
                .setTitle(PlainComplicationText.Builder(indexLabel).build())
                .setMonochromaticImage(monoImage)
                .setTapAction(tapAction)
                .build()

            else -> null
        }
    }
}
