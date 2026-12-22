package com.aaronhrndz.ultraremapper.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun HomeAssistantSettingsScreen(
    onSyncToWatch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var servers by remember { mutableStateOf(HomeAssistantManager.getServers(context)) }
    var actions by remember { mutableStateOf(HomeAssistantManager.getActions(context)) }

    var editingServer by remember { mutableStateOf<HaServerConfig?>(null) }
    var editingAction by remember { mutableStateOf<HaActionConfig?>(null) }

    var serverBusyMap by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var serverResultMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var actionBusyMap by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var actionResultMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var saveBusy by remember { mutableStateOf(false) }
    var saveDone by remember { mutableStateOf(false) }

    fun persistAndSync() {
        val json = HomeAssistantManager.saveConfig(context, servers, actions)
        onSyncToWatch(json)
        scope.launch {
            saveBusy = true
            saveDone = false
            kotlinx.coroutines.delay(450L)
            saveBusy = false
            saveDone = true
            kotlinx.coroutines.delay(2500L)
            saveDone = false
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Text(
            text = stringResource(R.string.ha_section_title),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )
        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.ha_servers_title), fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
                    Button(
                        onClick = {
                            editingServer = HaServerConfig(
                                id = UUID.randomUUID().toString().take(8),
                                name = "Home Assistant",
                                url = "http://192.168.1.2:8123",
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFF6B00),
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text("+ " + stringResource(R.string.ha_add_server), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            items(servers, key = { "srv_${it.id}" }) { srv ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.cardBg,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(srv.name, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text(srv.url, fontSize = 12.sp, color = palette.textSecondary)
                        if (srv.fallbackUrl.isNotBlank()) {
                            Text("Fallback: ${srv.fallbackUrl}", fontSize = 11.sp, color = palette.textSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val btnBlue = Color(0xFF29B6F6)
                            val btnRed = Color(0xFFFF1744)
                            TextButton(onClick = { editingServer = srv }) { Text("Edit", color = btnBlue, fontWeight = FontWeight.SemiBold) }
                            val srvBusy = serverBusyMap[srv.id] == true
                            val srvRes = serverResultMap[srv.id]
                            TextButton(
                                enabled = !srvBusy,
                                onClick = {
                                    scope.launch {
                                        serverBusyMap = serverBusyMap + (srv.id to true)
                                        val res = withContext(Dispatchers.IO) { HomeAssistantManager.testConnection(srv) }
                                        serverBusyMap = serverBusyMap + (srv.id to false)
                                        serverResultMap = serverResultMap + (srv.id to if (res.first) "Conectado" else "Error")
                                        kotlinx.coroutines.delay(2500L)
                                        serverResultMap = serverResultMap - srv.id
                                    }
                                }
                            ) {
                                if (srvBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = btnBlue)
                                } else {
                                    Text(srvRes ?: stringResource(R.string.ha_test_connection), color = btnBlue, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            TextButton(onClick = {
                                servers = servers.filterNot { it.id == srv.id }
                                persistAndSync()
                            }) { Text("Delete", color = btnRed, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.ha_actions_title), fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
                    Button(
                        onClick = {
                            editingAction = HaActionConfig(
                                id = UUID.randomUUID().toString().take(8),
                                label = "New Action",
                                serverId = servers.firstOrNull()?.id.orEmpty(),
                                domain = "light",
                                service = "toggle",
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFF6B00),
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text("+ " + stringResource(R.string.ha_add_action), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            items(actions, key = { "act_${it.id}" }) { act ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.cardBg,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(act.label, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text("${act.domain}.${act.service} ${act.entityId}", fontSize = 12.sp, color = palette.textSecondary)
                        if (act.requireConfirm) {
                            Text(stringResource(R.string.ha_reconfirm_title), fontSize = 11.sp, color = palette.textSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val btnBlue = Color(0xFF29B6F6)
                            val btnRed = Color(0xFFFF1744)
                            TextButton(onClick = { editingAction = act }) { Text("Edit", color = btnBlue, fontWeight = FontWeight.SemiBold) }
                            TextButton(onClick = {
                                val copy = act.copy(id = UUID.randomUUID().toString().take(8), label = "${act.label} (copy)")
                                actions = actions + copy
                                persistAndSync()
                            }) { Text("Clone", color = btnBlue, fontWeight = FontWeight.SemiBold) }
                            val actBusy = actionBusyMap[act.id] == true
                            val actRes = actionResultMap[act.id]
                            TextButton(
                                enabled = !actBusy,
                                onClick = {
                                    val srv = servers.firstOrNull { it.id == act.serverId }
                                    if (srv == null) {
                                        scope.launch {
                                            actionResultMap = actionResultMap + (act.id to "Sin servidor")
                                            kotlinx.coroutines.delay(2500L)
                                            actionResultMap = actionResultMap - act.id
                                        }
                                    } else {
                                        scope.launch {
                                            actionBusyMap = actionBusyMap + (act.id to true)
                                            val res = withContext(Dispatchers.IO) { HomeAssistantManager.executeAction(srv, act) }
                                            actionBusyMap = actionBusyMap + (act.id to false)
                                            actionResultMap = actionResultMap + (act.id to if (res.first) "Acción ejecutada" else "Error")
                                            kotlinx.coroutines.delay(2500L)
                                            actionResultMap = actionResultMap - act.id
                                        }
                                    }
                                }
                            ) {
                                if (actBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = btnBlue)
                                } else {
                                    Text(actRes ?: stringResource(R.string.ha_test_action), color = btnBlue, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            TextButton(onClick = {
                                actions = actions.filterNot { it.id == act.id }
                                persistAndSync()
                            }) { Text("Delete", color = btnRed, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { persistAndSync() },
            enabled = !saveBusy,
            colors = ButtonDefaults.buttonColors(contentColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (saveBusy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
            } else {
                Text(
                    if (saveDone) stringResource(R.string.ha_sent_to_watch) else stringResource(R.string.ha_save_sync),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    editingServer?.let { initial ->
        var name by remember(initial.id) { mutableStateOf(initial.name) }
        var url by remember(initial.id) { mutableStateOf(initial.url) }
        var fallbackUrl by remember(initial.id) { mutableStateOf(initial.fallbackUrl) }
        var token by remember(initial.id) { mutableStateOf(initial.token) }

        AlertDialog(
            onDismissRequest = { editingServer = null },
            title = { Text(stringResource(R.string.ha_servers_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("URL") }, singleLine = true)
                    OutlinedTextField(value = fallbackUrl, onValueChange = { fallbackUrl = it }, label = { Text("Fallback URL") }, singleLine = true)
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Long-Lived Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val updated = initial.copy(name = name.trim(), url = url.trim(), fallbackUrl = fallbackUrl.trim(), token = token.trim())
                    servers = if (servers.any { it.id == updated.id }) servers.map { if (it.id == updated.id) updated else it } else servers + updated
                    editingServer = null
                    persistAndSync()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingServer = null }) { Text("Cancel") } },
        )
    }

    editingAction?.let { initial ->
        var label by remember(initial.id) { mutableStateOf(initial.label) }
        var serverId by remember(initial.id) { mutableStateOf(initial.serverId.ifBlank { servers.firstOrNull()?.id.orEmpty() }) }
        var domain by remember(initial.id) { mutableStateOf(initial.domain) }
        var service by remember(initial.id) { mutableStateOf(initial.service) }
        var entityId by remember(initial.id) { mutableStateOf(initial.entityId) }
        var dataJson by remember(initial.id) { mutableStateOf(initial.dataJson) }
        var toastText by remember(initial.id) { mutableStateOf(initial.toastText) }
        var haptic by remember(initial.id) { mutableStateOf(initial.haptic) }
        var requireConfirm by remember(initial.id) { mutableStateOf(initial.requireConfirm) }
        var execMode by remember(initial.id) { mutableStateOf(initial.execMode) }

        var servicesMap by remember(serverId) { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
        var entitiesList by remember(serverId) { mutableStateOf<List<HaEntityInfo>>(emptyList()) }
        var loadingHa by remember(serverId) { mutableStateOf(false) }

        var serverExpanded by remember { mutableStateOf(false) }
        var domainExpanded by remember { mutableStateOf(false) }
        var serviceExpanded by remember { mutableStateOf(false) }
        var entityExpanded by remember { mutableStateOf(false) }

        LaunchedEffect(serverId) {
            val srv = servers.firstOrNull { it.id == serverId } ?: return@LaunchedEffect
            loadingHa = true
            val svc = withContext(Dispatchers.IO) { HomeAssistantManager.fetchServices(srv) }
            val ent = withContext(Dispatchers.IO) { HomeAssistantManager.fetchStates(srv) }
            servicesMap = svc
            entitiesList = ent
            loadingHa = false
        }

        val domainOptions = remember(servicesMap, entitiesList) {
            (servicesMap.keys + entitiesList.map { it.domain }).distinct().sorted()
        }
        val serviceOptions = remember(servicesMap, domain) {
            servicesMap[domain] ?: listOf("toggle", "turn_on", "turn_off")
        }
        val entityOptions = remember(entitiesList, domain) {
            if (domain.isBlank()) entitiesList else entitiesList.filter { it.domain == domain }
        }

        AlertDialog(
            onDismissRequest = { editingAction = null },
            title = { Text(stringResource(R.string.ha_actions_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (loadingHa) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    if (servers.size > 1) {
                        Box {
                            OutlinedButton(onClick = { serverExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                val srvName = servers.firstOrNull { it.id == serverId }?.name ?: "Server"
                                Text("Server: $srvName")
                            }
                            DropdownMenu(expanded = serverExpanded, onDismissRequest = { serverExpanded = false }) {
                                servers.forEach { srv ->
                                    DropdownMenuItem(
                                        text = { Text(srv.name) },
                                        onClick = {
                                            serverId = srv.id
                                            serverExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { domainExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Domain: ${domain.ifBlank { "select..." }}")
                        }
                        DropdownMenu(expanded = domainExpanded, onDismissRequest = { domainExpanded = false }) {
                            domainOptions.forEach { d ->
                                DropdownMenuItem(
                                    text = { Text(d) },
                                    onClick = {
                                        domain = d
                                        val svcs = servicesMap[d]
                                        if (!svcs.isNullOrEmpty() && service !in svcs) service = svcs.first()
                                        if (entityId.isNotBlank() && !entityId.startsWith("$d.")) entityId = ""
                                        domainExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { serviceExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Service: ${service.ifBlank { "select..." }}")
                        }
                        DropdownMenu(expanded = serviceExpanded, onDismissRequest = { serviceExpanded = false }) {
                            serviceOptions.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s) },
                                    onClick = {
                                        service = s
                                        serviceExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { entityExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Entity: ${entityId.ifBlank { "select..." }}")
                        }
                        DropdownMenu(expanded = entityExpanded, onDismissRequest = { entityExpanded = false }) {
                            entityOptions.forEach { e ->
                                DropdownMenuItem(
                                    text = { Text("${e.friendlyName} (${e.entityId})") },
                                    onClick = {
                                        entityId = e.entityId
                                        if (label.isBlank() || label == "New Action") label = e.friendlyName
                                        entityExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label") }, singleLine = true)
                    OutlinedTextField(value = toastText, onValueChange = { toastText = it }, label = { Text("Toast (empty = none)") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = requireConfirm, onCheckedChange = { requireConfirm = it })
                        Column {
                            Text(stringResource(R.string.ha_reconfirm_title), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.ha_reconfirm_desc), fontSize = 11.sp, color = palette.textSecondary)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = execMode == "phone_only", onCheckedChange = { execMode = if (it) "phone_only" else "watch_first" })
                        Column {
                            Text(stringResource(R.string.ha_phone_only_title), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.ha_phone_only_desc), fontSize = 11.sp, color = palette.textSecondary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val updated = initial.copy(
                        label = label.trim().ifBlank { "$domain.$service" },
                        serverId = serverId.ifBlank { servers.firstOrNull()?.id.orEmpty() },
                        domain = domain.trim(),
                        service = service.trim(),
                        entityId = entityId.trim(),
                        dataJson = dataJson.trim(),
                        toastText = toastText,
                        haptic = haptic,
                        requireConfirm = requireConfirm,
                        execMode = execMode,
                    )
                    actions = if (actions.any { it.id == updated.id }) actions.map { if (it.id == updated.id) updated else it } else actions + updated
                    editingAction = null
                    persistAndSync()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingAction = null }) { Text("Cancel") } },
        )
    }
}
