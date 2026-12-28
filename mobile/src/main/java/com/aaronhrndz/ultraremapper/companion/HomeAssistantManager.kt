package com.aaronhrndz.ultraremapper.companion

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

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
    val haptic: String = "short",
    val requireConfirm: Boolean = false,
    val execMode: String = "watch_first",
)

data class HaEntityInfo(
    val entityId: String,
    val friendlyName: String,
    val domain: String,
)

object HomeAssistantManager {
    private const val PREFS_NAME = "ha_config"
    private const val KEY_JSON = "ha_config_json"

    fun saveConfig(context: Context, servers: List<HaServerConfig>, actions: List<HaActionConfig>): String {
        val root = JSONObject().apply {
            put("servers", JSONArray().apply {
                servers.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("url", s.url.trim().trimEnd('/'))
                        put("fallbackUrl", s.fallbackUrl.trim().trimEnd('/'))
                        put("token", s.token.trim())
                    })
                }
            })
            put("actions", JSONArray().apply {
                actions.forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id)
                        put("label", a.label)
                        put("serverId", a.serverId)
                        put("domain", a.domain.trim())
                        put("service", a.service.trim())
                        put("entityId", a.entityId.trim())
                        put("dataJson", a.dataJson.trim())
                        put("toastText", a.toastText)
                        put("haptic", a.haptic)
                        put("requireConfirm", a.requireConfirm)
                        put("execMode", a.execMode)
                    })
                }
            })
        }
        val json = root.toString()
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, json)
            .apply()
        return json
    }

    fun getConfigJson(context: Context): String =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_JSON, "") ?: ""

    fun saveConfigJson(context: Context, json: String) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, json)
            .apply()
    }

    fun getServers(context: Context): List<HaServerConfig> {
        val raw = getConfigJson(context)
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONObject(raw).optJSONArray("servers") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isNotEmpty()) {
                        add(
                            HaServerConfig(
                                id = id,
                                name = o.optString("name", id),
                                url = o.optString("url", ""),
                                fallbackUrl = o.optString("fallbackUrl", ""),
                                token = o.optString("token", ""),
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
                    if (id.isNotEmpty()) {
                        add(
                            HaActionConfig(
                                id = id,
                                label = o.optString("label", id),
                                serverId = o.optString("serverId", ""),
                                domain = o.optString("domain", ""),
                                service = o.optString("service", ""),
                                entityId = o.optString("entityId", ""),
                                dataJson = o.optString("dataJson", ""),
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

    fun testConnection(server: HaServerConfig): Pair<Boolean, String> {
        val urls = buildList {
            if (server.url.isNotBlank()) add(server.url.trim().trimEnd('/'))
            if (server.fallbackUrl.isNotBlank()) add(server.fallbackUrl.trim().trimEnd('/'))
        }
        var lastErr = "no URL"
        for (base in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$base/api/").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("Authorization", "Bearer ${server.token.trim()}")
                }
                val code = conn.responseCode
                if (code in 200..299) return true to "OK ($base)"
                lastErr = "HTTP $code ($base)"
            } catch (e: Exception) {
                lastErr = "${e.message ?: "error"} ($base)"
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
        return false to lastErr
    }

    fun fetchServices(server: HaServerConfig): Map<String, List<String>> {
        val raw = getWithFallback(server, "/api/services") ?: return emptyMap()
        return try {
            val arr = JSONArray(raw)
            val result = linkedMapOf<String, List<String>>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val domain = o.optString("domain")
                val servicesObj = o.optJSONObject("services") ?: continue
                val svcList = mutableListOf<String>()
                val keys = servicesObj.keys()
                while (keys.hasNext()) svcList.add(keys.next())
                if (domain.isNotBlank() && svcList.isNotEmpty()) {
                    result[domain] = svcList.sorted()
                }
            }
            result.toSortedMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun fetchStates(server: HaServerConfig): List<HaEntityInfo> {
        val raw = getWithFallback(server, "/api/states") ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val entityId = o.optString("entity_id")
                    if (entityId.isBlank()) continue
                    val domain = entityId.substringBefore('.')
                    val friendly = o.optJSONObject("attributes")?.optString("friendly_name").orEmpty()
                    add(HaEntityInfo(entityId, friendly.ifBlank { entityId }, domain))
                }
            }.sortedBy { it.entityId }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun executeAction(context: Context, actionId: String): Pair<Boolean, String> {
        val action = getActions(context).firstOrNull { it.id == actionId }
            ?: return false to "Action not found"
        val server = getServers(context).firstOrNull { it.id == action.serverId }
            ?: return false to "Server not found"
        return executeAction(server, action)
    }

    fun executeAction(server: HaServerConfig, action: HaActionConfig): Pair<Boolean, String> {
        val urls = buildList {
            if (server.url.isNotBlank()) add(server.url.trim().trimEnd('/'))
            if (server.fallbackUrl.isNotBlank()) add(server.fallbackUrl.trim().trimEnd('/'))
        }
        var lastErr = "no URL"
        for (base in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$base/api/services/${action.domain}/${action.service}").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5000
                    readTimeout = 5000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer ${server.token.trim()}")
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
                if (code in 200..299) return true to "OK"
                lastErr = "HTTP $code"
            } catch (e: Exception) {
                lastErr = e.message ?: "error"
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
        return false to lastErr
    }

    private fun getWithFallback(server: HaServerConfig, path: String): String? {
        val urls = buildList {
            if (server.url.isNotBlank()) add(server.url.trim().trimEnd('/'))
            if (server.fallbackUrl.isNotBlank()) add(server.fallbackUrl.trim().trimEnd('/'))
        }
        for (base in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$base$path").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 8000
                    setRequestProperty("Authorization", "Bearer ${server.token.trim()}")
                }
                if (conn.responseCode in 200..299) {
                    return BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                }
            } catch (_: Exception) {
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
        return null
    }
}
