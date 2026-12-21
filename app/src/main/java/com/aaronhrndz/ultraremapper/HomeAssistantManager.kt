package com.aaronhrndz.ultraremapper

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class HaServerConfig(
    val id: String,
    val name: String,
    val url: String,
    val fallbackUrl: String = "",
    val token: String = "",
)

data class HaActionConfig(
    val id: String,
    val label: String,
    val serverId: String,
    val domain: String,
    val service: String,
    val entityId: String = "",
    val dataJson: String = "",
    val toastText: String = "",
    val haptic: String = "short", // none, short, double, confirm
    val requireConfirm: Boolean = false,
    val execMode: String = "watch_first", // watch_first, phone_only
)

object HomeAssistantManager {
    private const val PREFS_NAME = "ha_config"
    private const val KEY_JSON = "ha_config_json"

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun saveConfigJson(context: Context, json: String) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, json)
            .apply()
    }

    fun getConfigJson(context: Context): String =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_JSON, "") ?: ""

    fun getServers(context: Context): List<HaServerConfig> {
        val raw = getConfigJson(context)
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONObject(raw).optJSONArray("servers") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val url = o.optString("url").trim()
                    if (id.isNotEmpty() && url.isNotEmpty()) {
                        add(
                            HaServerConfig(
                                id = id,
                                name = o.optString("name", id),
                                url = url,
                                fallbackUrl = o.optString("fallbackUrl", "").trim(),
                                token = o.optString("token", "").trim(),
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getActions(context: Context): List<HaActionConfig> {
        val raw = getConfigJson(context)
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONObject(raw).optJSONArray("actions") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val domain = o.optString("domain").trim()
                    val service = o.optString("service").trim()
                    if (id.isNotEmpty() && domain.isNotEmpty() && service.isNotEmpty()) {
                        add(
                            HaActionConfig(
                                id = id,
                                label = o.optString("label", "$domain.$service"),
                                serverId = o.optString("serverId", ""),
                                domain = domain,
                                service = service,
                                entityId = o.optString("entityId", "").trim(),
                                dataJson = o.optString("dataJson", "").trim(),
                                toastText = o.optString("toastText", ""),
                                haptic = o.optString("haptic", "short"),
                                requireConfirm = o.optBoolean("requireConfirm", false),
                                execMode = o.optString("execMode", "watch_first"),
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getActionById(context: Context, actionId: String): HaActionConfig? =
        getActions(context).firstOrNull { it.id == actionId }

    fun getActionLabel(context: Context, actionId: String): String {
        val found = getActionById(context, actionId)
        return found?.label?.ifBlank { "${found.domain}.${found.service}" } ?: actionId
    }

    fun triggerAction(context: Context, actionId: String) {
        val appCtx = context.applicationContext
        val action = getActionById(appCtx, actionId)
        if (action == null) {
            mainHandler.post {
                Toast.makeText(appCtx, appCtx.getString(R.string.toast_ha_configure_on_phone), Toast.LENGTH_LONG).show()
            }
            return
        }

        if (action.execMode == "phone_only") {
            playHaptic(appCtx, action.haptic)
            CompanionSyncService.sendPhoneAction(appCtx, "ha:${action.id}")
            if (action.toastText.isNotBlank()) {
                mainHandler.post {
                    Toast.makeText(appCtx, action.toastText, Toast.LENGTH_SHORT).show()
                }
            }
            return
        }

        val server = getServers(appCtx).firstOrNull { it.id == action.serverId }
        if (server == null || server.token.isBlank()) {
            // Try phone fallback in case phone has the server configured
            CompanionSyncService.sendPhoneAction(appCtx, "ha:${action.id}")
            mainHandler.post {
                Toast.makeText(appCtx, appCtx.getString(R.string.toast_ha_configure_on_phone), Toast.LENGTH_LONG).show()
            }
            return
        }

        executor.execute {
            val urls = buildList {
                add(server.url.trimEnd('/'))
                if (server.fallbackUrl.isNotBlank()) add(server.fallbackUrl.trimEnd('/'))
            }
            var ok = false
            var lastErr = ""
            for (baseUrl in urls) {
                val res = callService(baseUrl, server.token, action)
                if (res.first) {
                    ok = true
                    break
                } else {
                    lastErr = res.second
                }
            }
            if (ok) {
                playHaptic(appCtx, action.haptic)
                if (action.toastText.isNotBlank()) {
                    mainHandler.post {
                        Toast.makeText(appCtx, action.toastText, Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                // Fallback to phone companion
                CompanionSyncService.sendPhoneAction(appCtx, "ha:${action.id}")
                mainHandler.post {
                    Toast.makeText(
                        appCtx,
                        appCtx.getString(R.string.toast_ha_error, lastErr.ifBlank { "network" }),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun callService(baseUrl: String, token: String, action: HaActionConfig): Pair<Boolean, String> {
        var conn: HttpURLConnection? = null
        return try {
            val endpoint = "$baseUrl/api/services/${action.domain}/${action.service}"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4500
                readTimeout = 4500
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
            }
            val body = try {
                if (action.dataJson.isNotBlank()) JSONObject(action.dataJson) else JSONObject()
            } catch (_: Exception) {
                JSONObject()
            }
            if (action.entityId.isNotBlank() && !body.has("entity_id")) {
                body.put("entity_id", action.entityId)
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val code = conn.responseCode
            if (code in 200..299) {
                true to ""
            } else {
                false to "HTTP $code"
            }
        } catch (e: Exception) {
            false to (e.message ?: "error")
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun playHaptic(context: Context, haptic: String) {
        if (haptic == "none") return
        try {
            val vib = context.getSystemService(Vibrator::class.java) ?: return
            when (haptic) {
                "short" -> vib.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
                "double" -> vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 45, 50, 45), -1))
                "confirm" -> vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 35, 40, 80), -1))
            }
        } catch (_: Exception) {}
    }
}
