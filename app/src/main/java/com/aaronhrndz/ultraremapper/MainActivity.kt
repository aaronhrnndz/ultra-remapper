package com.aaronhrndz.ultraremapper

import com.aaronhrndz.ultraremapper.R
import com.aaronhrndz.ultraremapper.adb.AdbLocalManager
import com.aaronhrndz.ultraremapper.adb.LocalAdbClient
import com.aaronhrndz.ultraremapper.ui.AdbWizardScreen
import com.aaronhrndz.ultraremapper.ui.AnimationEditorScreen
import com.aaronhrndz.ultraremapper.ui.CurvedModePageIndicator
import com.aaronhrndz.ultraremapper.ui.DeleteModeConfirmScreen
import com.aaronhrndz.ultraremapper.ui.ModePerimeterRing
import com.aaronhrndz.ultraremapper.ui.ModeRenameScreen
import com.aaronhrndz.ultraremapper.ui.PermissionsScreen
import com.aaronhrndz.ultraremapper.ui.ReservedGestureInfoScreen
import com.aaronhrndz.ultraremapper.ui.RgbColorPickerScreen
import com.aaronhrndz.ultraremapper.ui.SettingsScreen
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.wear.compose.foundation.hierarchicalFocusGroup

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.RadioButtonDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val UltraOrange = Color(0xFFFF5500)
private val SlateCard = Color(0xFF1F232A)
private val SlateHighlight = Color(0xFF2B313B)
private val WarnAmber = Color(0xFFFF9800)
private val RedAlert = Color(0xFFF44336)
private val RedBannerBg = Color(0xFFB71C1C)



private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val a11yGlobal = Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
    if (!a11yGlobal) return false
    val expected = ComponentName(context, BottomButtonService::class.java)
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    return enabledServices.split(':')
        .mapNotNull { ComponentName.unflattenFromString(it) }
        .any { it == expected }
}

private fun hasHardwareActionButton(context: Context): Boolean = true

private const val SAMSUNG_HEALTH_ACTION_SERVICE = "com.samsung.android.wear.shealth/com.samsung.android.wear.shealth.service.ActionButtonService"

private const val DEFAULT_RECENT_APPS_ALIAS = "com.samsung.android.apps.wearable.recent/com.samsung.android.apps.wearable.recent.RecentActivityAlias"

private fun syncSamsungRoutes(context: Context) = SystemRouteHelper.syncSamsungRoutes(context)

private fun syncTopButtonRoute(context: Context) = SystemRouteHelper.syncTopButtonRoute(context)

private fun isActionButtonRouted(context: Context, autoFix: Boolean = true): Boolean {
    if (!hasHardwareActionButton(context)) return true

    // Do NOT fight with Samsung Health if workout is currently active
    if (BottomButtonService.instance?.isSamsungHealthWorkoutActive() == true) {
        return true
    }

    val remapperTarget = "${context.packageName}/${ActionButtonService::class.java.name}"
    val isMasterOn = Mapping.isEnabled(context)
    val expected = if (!isMasterOn) {
        SAMSUNG_HEALTH_ACTION_SERVICE
    } else {
        remapperTarget
    }

    val current = try {
        Settings.Global.getString(context.contentResolver, "setting_action_button_press")
    } catch (_: Throwable) {
        null
    }
    if (current == expected) return true

    // Only auto-route if explicitly requested (e.g. user toggled setting or onResume)
    // NEVER mutate Settings.Global silently inside periodic background polling!
    if (autoFix && hasSecureSettingsPermission(context)) {
        try {
            Settings.Global.putString(context.contentResolver, "setting_action_button_press", expected)
            return true
        } catch (_: Throwable) {}
    }
    return false
}

private fun isTocTocConfigured(context: Context): Boolean {
    return try {
        val launchApp = Settings.Global.getString(context.contentResolver, "setting_gesture_launch_app")
        val selectedApp = Settings.Global.getString(context.contentResolver, "setting_gesture_launch_selected_app")
        val launchOn = Settings.Global.getInt(context.contentResolver, "setting_gesture_launch_on", 0)
        val expected = "${context.packageName}/${TocTocTrampolineActivity::class.java.name}"
        launchOn == 1 && (launchApp == expected || selectedApp == expected || launchApp?.contains(context.packageName) == true)
    } catch (_: Throwable) {
        false
    }
}

private fun openTocTocSettings(context: Context) {
    try {
        val intent = Intent("android.settings.BUTTONS_GESTURES_SETTINGS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        Toast.makeText(context, context.getString(R.string.toast_select_toctoc), Toast.LENGTH_LONG).show()
    } catch (_: Throwable) {
        try {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            Toast.makeText(context, context.getString(R.string.toast_select_toctoc), Toast.LENGTH_LONG).show()
        } catch (_: Throwable) {}
    }
}

private fun isNotificationListenerEnabled(context: Context): Boolean {
    val expected = ComponentName(context, MediaControlService::class.java)
    val enabledListeners = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    ) ?: return false
    return enabledListeners.split(':')
        .mapNotNull { ComponentName.unflattenFromString(it) }
        .any { it == expected }
}

private fun drawableToImageBitmap(drawable: Drawable, sizePx: Int = 56): ImageBitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap.asImageBitmap()
    }
    val bmp = Bitmap.createBitmap(
        drawable.intrinsicWidth.coerceAtLeast(1).coerceAtMost(sizePx),
        drawable.intrinsicHeight.coerceAtLeast(1).coerceAtMost(sizePx),
        Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(bmp)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bmp.asImageBitmap()
}

private fun hasSecureSettingsPermission(context: Context): Boolean =
    context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == android.content.pm.PackageManager.PERMISSION_GRANTED

private fun isDefaultAssistant(context: Context): Boolean {
    return try {
        val cur = Settings.Secure.getString(context.contentResolver, "voice_interaction_service")
            ?: Settings.Secure.getString(context.contentResolver, "assistant")
        cur?.contains(context.packageName) == true
    } catch (_: Throwable) {
        false
    }
}

private fun openAssistantSettings(context: Context) {
    try {
        val intent = Intent("android.settings.VOICE_INPUT_SETTINGS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        Toast.makeText(context, context.getString(R.string.toast_select_assistant), Toast.LENGTH_LONG).show()
    } catch (_: Throwable) {
        try {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            Toast.makeText(context, context.getString(R.string.toast_select_assistant), Toast.LENGTH_LONG).show()
        } catch (_: Throwable) {}
    }
}

private fun isPackageInstalled(context: Context, pkg: String): Boolean =
    try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }

private data class SetupState(
    val hasActionButton: Boolean,
    val actionRouted: Boolean,
    val overlayAllowed: Boolean,
    val a11yEnabled: Boolean,
    val mediaListenerEnabled: Boolean,
    val secureSettingsGranted: Boolean,
    val haInstalled: Boolean,
    val isAssistant: Boolean,
    val isTocTocConfigured: Boolean,
) {
    val allReady: Boolean
        get() = (!hasActionButton || actionRouted) && overlayAllowed && a11yEnabled && mediaListenerEnabled && secureSettingsGranted
}

private fun readSetupState(context: Context): SetupState = SetupState(
    hasActionButton = hasHardwareActionButton(context),
    actionRouted = isActionButtonRouted(context, autoFix = false),
    overlayAllowed = Settings.canDrawOverlays(context),
    a11yEnabled = isAccessibilityServiceEnabled(context),
    mediaListenerEnabled = isNotificationListenerEnabled(context),
    secureSettingsGranted = hasSecureSettingsPermission(context),
    haInstalled = isPackageInstalled(context, "io.homeassistant.companion.android"),
    isAssistant = isDefaultAssistant(context),
    isTocTocConfigured = isTocTocConfigured(context),
)

private data class AppEntry(
    val action: String,
    val label: String,
    val icon: ImageBitmap?,
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UpdateChecker.scheduleDailyCheck(this)
        // Clean any leftover APKs in cache asynchronously to keep watch storage minimal
        java.util.concurrent.Executors.newSingleThreadExecutor().execute {
            try {
                java.io.File(cacheDir, "updates").listFiles()?.forEach { file -> file.delete() }
            } catch (_: Exception) {}
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
        val targetDestination = intent?.getStringExtra("open_destination") ?: "home"
        val autoInstallUpdate = intent?.getBooleanExtra("auto_install", false) ?: false
        if (intent?.getBooleanExtra("from_toctoc", false) == true) {
            val toctocAct = Mapping.get(this, "toctoc")
            if (Mapping.isEnabled(this) && toctocAct != "none") {
                Mapping.perform(this, "toctoc", backToHome = true)
                finish()
                return
            }
        }

        setContent {
            MaterialTheme {
                AppScaffold(timeText = {}) {
                    val context = LocalContext.current
                    val lifecycleOwner = LocalLifecycleOwner.current
                    var setup by remember { mutableStateOf(readSetupState(context)) }
                    var updateInfo by remember { mutableStateOf<ReleaseUpdate?>(null) }
                    var installedApps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
                    var mappingVersion by remember { mutableStateOf(0) }

                    LaunchedEffect(Unit) {
                        UpdateChecker.check(context) { info ->
                            if (info != null) updateInfo = info
                        }
                        installedApps = withContext(Dispatchers.IO) {
                            val pm = context.packageManager
                            pm.queryIntentActivities(
                                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                                0
                            )
                                .map { it.activityInfo.packageName }
                                .filter { it != context.packageName }
                                .distinct()
                                .map { pkg ->
                                    val iconBmp = try {
                                        drawableToImageBitmap(pm.getApplicationIcon(pkg))
                                    } catch (_: Throwable) {
                                        null
                                    }
                                    AppEntry(
                                        action = "app:$pkg",
                                        label = Mapping.label(context, "app:$pkg"),
                                        icon = iconBmp
                                    )
                                }
                                .sortedBy { it.label.lowercase() }
                        }
                    }

                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                isActionButtonRouted(context)
                                syncTopButtonRoute(context)
                                setup = readSetupState(context)
                                CompanionSyncService.syncStateToDataLayer(context, includeApps = false)
                                UpdateChecker.check(context) { info ->
                                    if (info != null) updateInfo = info
                                }
                            }
                        }
                        val receiver = object : android.content.BroadcastReceiver() {
                            override fun onReceive(ctx: Context?, intent: Intent?) {
                                setup = readSetupState(context)
                                mappingVersion++
                                UpdateChecker.check(context) { info ->
                                    if (info != null) updateInfo = info
                                }
                            }
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            context.registerReceiver(
                                receiver,
                                android.content.IntentFilter(CompanionSyncService.ACTION_STATE_UPDATED),
                                Context.RECEIVER_NOT_EXPORTED
                            )
                        } else {
                            context.registerReceiver(
                                receiver,
                                android.content.IntentFilter(CompanionSyncService.ACTION_STATE_UPDATED)
                            )
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose {
                            lifecycleOwner.lifecycle.removeObserver(observer)
                            try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
                        }
                    }

                    val nav = rememberSwipeDismissableNavController()
                    var splashVisible by remember { mutableStateOf(targetDestination == "home") }
                    var localAdbClient by remember { mutableStateOf<LocalAdbClient?>(null) }

                    LaunchedEffect(targetDestination, updateInfo) {
                        if (targetDestination == "update_details" && updateInfo != null) {
                            nav.navigate("update_details")
                        }
                    }

                    var hasPlayedIntroZoom by remember { mutableStateOf(false) }

                    SwipeDismissableNavHost(navController = nav, startDestination = "home") {
                        composable("home") {
                            Home(
                                setup = setup,
                                updateInfo = updateInfo,
                                mappingVersion = mappingVersion,
                                playIntroZoom = !hasPlayedIntroZoom,
                                onIntroZoomFinished = { hasPlayedIntroZoom = true },
                                localAdbClient = localAdbClient,
                                onClientConnected = { client ->
                                    localAdbClient = client
                                    setup = readSetupState(context)
                                },
                                onRefreshPermissions = {
                                    setup = readSetupState(context)
                                },
                                onOpenPermissions = { nav.navigate("permissions") },
                                onOpenWizard = { nav.navigate("adb_wizard") },
                                onOpenAnimationEditor = { nav.navigate("animation_editor") },
                                onOpenUpdateDetails = {
                                    nav.navigate("update_details")
                                },
                                onOpenA11ySettings = {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                    } catch (_: Throwable) {}
                                },
                                onOpenAppInfo = {
                                    try {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            }
                                        )
                                    } catch (_: Throwable) {}
                                },
                                onOpenNotifListeners = {
                                    try {
                                        context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                                    } catch (_: Throwable) {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                        } catch (_: Throwable) {}
                                    }
                                },
                                onShowAdbHelp = { helpText, targetKey ->
                                    nav.navigate("help/${Uri.encode(helpText)}?target=${Uri.encode(targetKey ?: "")}")
                                },
                                onPick = { modeId, gesture -> nav.navigate("pick/$modeId/$gesture") },
                                onReservedGesture = { ownerName ->
                                    nav.navigate("reserved_gesture/${Uri.encode(ownerName)}")
                                },
                                onOpenColorPicker = { modeId -> nav.navigate("mode_color/$modeId") },
                                onOpenRenameMode = { modeId -> nav.navigate("mode_rename/$modeId") },
                                onOpenDeleteMode = { modeId -> nav.navigate("mode_delete/$modeId") },
                                onModesMutated = { mappingVersion++ },
                                onOpenSettings = { nav.navigate("settings") },
                                onOpenDevOptions = { nav.navigate("dev_options") }
                            )
                        }
                        composable("animation_editor") {
                            AnimationEditorScreen(onDone = { nav.popBackStack() })
                        }
                        composable("mode_color/{modeId}") { entry ->
                            val modeId = entry.arguments?.getString("modeId") ?: ""
                            val curMode = remember(modeId, mappingVersion) {
                                ModeStore.getState(context).modes.firstOrNull { it.id == modeId }
                            }
                            RgbColorPickerScreen(
                                initialColorArgb = curMode?.colorArgb ?: 0xFFFF5500.toInt(),
                                onConfirm = { newColor ->
                                    ModeStore.updateMode(context, modeId, colorArgb = newColor)
                                    mappingVersion++
                                    nav.popBackStack()
                                },
                                onCancel = { nav.popBackStack() }
                            )
                        }
                        composable("mode_rename/{modeId}") { entry ->
                            val modeId = entry.arguments?.getString("modeId") ?: ""
                            val curMode = remember(modeId, mappingVersion) {
                                ModeStore.getState(context).modes.firstOrNull { it.id == modeId }
                            }
                            ModeRenameScreen(
                                currentName = curMode?.name ?: "",
                                onSave = { newName ->
                                    ModeStore.updateMode(context, modeId, name = newName)
                                    mappingVersion++
                                    nav.popBackStack()
                                },
                                onCancel = { nav.popBackStack() }
                            )
                        }
                        composable("mode_delete/{modeId}") { entry ->
                            val modeId = entry.arguments?.getString("modeId") ?: ""
                            val curMode = remember(modeId, mappingVersion) {
                                ModeStore.getState(context).modes.firstOrNull { it.id == modeId }
                            }
                            DeleteModeConfirmScreen(
                                modeName = curMode?.name ?: "",
                                onConfirm = {
                                    ModeStore.deleteMode(context, modeId)
                                    mappingVersion++
                                    nav.popBackStack()
                                },
                                onCancel = { nav.popBackStack() }
                            )
                        }
                        composable("reserved_gesture/{ownerName}") { entry ->
                            val ownerName = Uri.decode(entry.arguments?.getString("ownerName") ?: "")
                            ReservedGestureInfoScreen(
                                ownerModeName = ownerName,
                                onDone = { nav.popBackStack() }
                            )
                        }
                        composable("settings") { entry ->
                            val targetHighlight = entry.arguments?.getString("target")?.takeIf { it.isNotBlank() }
                            SettingsScreen(
                                client = localAdbClient,
                                targetHighlight = targetHighlight,
                                onClientConnected = { client ->
                                    localAdbClient = client
                                    setup = readSetupState(context)
                                },
                                onOpenPermissions = { nav.navigate("permissions") },
                                onOpenWizard = { nav.navigate("adb_wizard") },
                                onRefreshPermissions = {
                                    setup = readSetupState(context)
                                },
                                onOpenAnimationEditor = { nav.navigate("animation_editor") },
                                onOpenDevOptions = { nav.navigate("dev_options") },
                                onDone = { nav.popBackStack() }
                            )
                        }
                        composable("settings?target={target}") { entry ->
                            val targetHighlight = entry.arguments?.getString("target")?.takeIf { it.isNotBlank() }
                            SettingsScreen(
                                client = localAdbClient,
                                targetHighlight = targetHighlight,
                                onClientConnected = { client ->
                                    localAdbClient = client
                                    setup = readSetupState(context)
                                },
                                onOpenPermissions = { nav.navigate("permissions") },
                                onOpenWizard = { nav.navigate("adb_wizard") },
                                onRefreshPermissions = {
                                    setup = readSetupState(context)
                                },
                                onOpenAnimationEditor = { nav.navigate("animation_editor") },
                                onOpenDevOptions = { nav.navigate("dev_options") },
                                onDone = { nav.popBackStack() }
                            )
                        }
                        composable("permissions") { entry ->
                            val targetHighlight = entry.arguments?.getString("target")?.takeIf { it.isNotBlank() }
                            PermissionsScreen(
                                client = localAdbClient,
                                targetHighlight = targetHighlight,
                                onClientConnected = { client ->
                                    localAdbClient = client
                                    setup = readSetupState(context)
                                },
                                onOpenWizard = { nav.navigate("adb_wizard") },
                                onRefreshPermissions = {
                                    setup = readSetupState(context)
                                },
                                onDone = { nav.popBackStack() }
                            )
                        }
                        composable("permissions?target={target}") { entry ->
                            val targetHighlight = entry.arguments?.getString("target")?.takeIf { it.isNotBlank() }
                            PermissionsScreen(
                                client = localAdbClient,
                                targetHighlight = targetHighlight,
                                onClientConnected = { client ->
                                    localAdbClient = client
                                    setup = readSetupState(context)
                                },
                                onOpenWizard = { nav.navigate("adb_wizard") },
                                onRefreshPermissions = {
                                    setup = readSetupState(context)
                                },
                                onDone = { nav.popBackStack() }
                            )
                        }
                        composable("adb_wizard") {
                            AdbWizardScreen(
                                onPairingSuccess = { client ->
                                    localAdbClient = client
                                    setup = readSetupState(context)
                                    nav.popBackStack()
                                },
                                onCancel = { nav.popBackStack() }
                            )
                        }
                        composable("help/{text}?target={target}") { entry ->
                            val text = Uri.decode(entry.arguments?.getString("text") ?: "")
                            val target = Uri.decode(entry.arguments?.getString("target") ?: "")
                            AdbHelpScreen(
                                text = text,
                                targetHighlight = target.takeIf { it.isNotBlank() },
                                onOpenSettings = { targetKey ->
                                    nav.popBackStack()
                                    if (targetKey != null && targetKey.isNotBlank()) {
                                        if (targetKey == "SAMSUNG_PAY") {
                                            nav.navigate("settings?target=${Uri.encode(targetKey)}")
                                        } else {
                                            nav.navigate("permissions?target=${Uri.encode(targetKey)}")
                                        }
                                    } else {
                                        nav.navigate("settings")
                                    }
                                },
                                onDone = { nav.popBackStack() }
                            )
                        }
                        composable("help/{text}") { entry ->
                            val text = Uri.decode(entry.arguments?.getString("text") ?: "")
                            AdbHelpScreen(
                                text = text,
                                targetHighlight = null,
                                onOpenSettings = { targetKey ->
                                    nav.popBackStack()
                                    if (targetKey != null && targetKey.isNotBlank()) {
                                        if (targetKey == "SAMSUNG_PAY") {
                                            nav.navigate("settings?target=${Uri.encode(targetKey)}")
                                        } else {
                                            nav.navigate("permissions?target=${Uri.encode(targetKey)}")
                                        }
                                    } else {
                                        nav.navigate("settings")
                                    }
                                },
                                onDone = { nav.popBackStack() }
                            )
                        }
                        composable("dev_options") {
                            DevOptionsScreen(
                                onDone = {
                                    UpdateChecker.check(context, force = true) { info ->
                                        if (info != null) updateInfo = info
                                    }
                                    nav.popBackStack()
                                },
                                onBetaChanged = {
                                    UpdateChecker.check(context, force = true) { info ->
                                        if (info != null) updateInfo = info
                                    }
                                }
                            )
                        }
                        composable("update_details") {
                            val info = updateInfo
                            if (info != null) {
                                UpdateDetailsScreen(
                                    update = info,
                                    autoStartInstall = autoInstallUpdate,
                                    onOpenOnPhone = { UpdateChecker.openReleaseOnPhone(context, info) }
                                )
                            }
                        }
                        composable("pick/{modeId}/{gesture}") { entry ->
                            val modeId = entry.arguments?.getString("modeId")!!
                            val gesture = entry.arguments?.getString("gesture")!!
                            ActionPicker(
                                modeId = modeId,
                                gesture = gesture,
                                appsCount = installedApps.size,
                                haInstalled = setup.haInstalled,
                                onOpenAppList = { nav.navigate("pick_app/$modeId/$gesture") },
                                onSelect = { action ->
                                    ModeStore.setMappingForMode(context, modeId, gesture, action)
                                    isActionButtonRouted(context)
                                    syncTopButtonRoute(context)
                                    mappingVersion++
                                    if (gesture == "top_long") {
                                        val msg = if (action != "none" && action != "assistant") {
                                            context.getString(R.string.toast_assistant_routed)
                                        } else {
                                            context.getString(R.string.toast_assistant_restored)
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                    nav.popBackStack()
                                }
                            )
                        }
                        composable("pick_app/{modeId}/{gesture}") { entry ->
                            val modeId = entry.arguments?.getString("modeId")!!
                            val gesture = entry.arguments?.getString("gesture")!!
                            AppListPicker(
                                gesture = gesture,
                                apps = installedApps,
                                onSelect = { action ->
                                    ModeStore.setMappingForMode(context, modeId, gesture, action)
                                    isActionButtonRouted(context)
                                    syncTopButtonRoute(context)
                                    mappingVersion++
                                    if (gesture == "top_long") {
                                        val msg = if (action != "none" && action != "assistant") {
                                            context.getString(R.string.toast_assistant_routed)
                                        } else {
                                            context.getString(R.string.toast_assistant_restored)
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                    nav.popBackStack("home", inclusive = false)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Home(
    setup: SetupState,
    updateInfo: ReleaseUpdate?,
    mappingVersion: Int,
    playIntroZoom: Boolean,
    onIntroZoomFinished: () -> Unit,
    localAdbClient: LocalAdbClient?,
    onClientConnected: (LocalAdbClient) -> Unit,
    onRefreshPermissions: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenWizard: () -> Unit,
    onOpenAnimationEditor: () -> Unit,
    onOpenUpdateDetails: () -> Unit,
    onOpenA11ySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenNotifListeners: () -> Unit,
    onShowAdbHelp: (String, String?) -> Unit,
    onPick: (String, String) -> Unit,
    onReservedGesture: (String) -> Unit,
    onOpenColorPicker: (String) -> Unit,
    onOpenRenameMode: (String) -> Unit,
    onOpenDeleteMode: (String) -> Unit,
    onModesMutated: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenDevOptions: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val modesState = remember(mappingVersion) { ModeStore.getState(context) }
    val modes = modesState.modes
    val activeModeId = modesState.activeModeId
    val totalPages = modes.size + 2 // [0]=Settings, [1..N]=Modes, [N+1]=Add Mode
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { totalPages })
    val introStartScale = (0.92f / totalPages.coerceAtLeast(3)).coerceIn(0.14f, 0.30f)
    val zoomScale = remember { Animatable(if (playIntroZoom) introStartScale else 1f) }
    var hasSwiped by remember { mutableStateOf(false) }
    val versionLabel = remember {
        try {
            val ver = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "3.0"
            if (UpdateChecker.isBetaChannel(context)) "v$ver BETA" else "v$ver"
        } catch (_: Exception) {
            "v3.0"
        }
    }

    LaunchedEffect(playIntroZoom) {
        if (playIntroZoom) {
            delay(1400L)
            zoomScale.animateTo(
                1f,
                tween(
                    durationMillis = 1250,
                    easing = androidx.compose.animation.core.EaseInOutCubic
                )
            )
            onIntroZoomFinished()
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != 1) hasSwiped = true
    }

    // Keep pager within bounds if a mode is deleted
    LaunchedEffect(totalPages) {
        if (pagerState.currentPage >= totalPages) {
            pagerState.scrollToPage((totalPages - 2).coerceAtLeast(1))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val screenW = maxWidth
        val screenH = maxHeight
        val pageScale = zoomScale.value
        val sidePad = screenW * ((1f - pageScale) / 2f)
        val introAlpha = if (introStartScale < 0.99f) {
            ((1f - pageScale) / (1f - introStartScale)).coerceIn(0f, 1f)
        } else 0f
        // Center the entire carousel row edge-to-edge during zoom-out, then smoothly zoom into page 1
        val centerPageIdx = (totalPages - 1) / 2f
        val pageSlotDp = screenW * pageScale + (4f * pageScale).dp
        val introOffsetX = pageSlotDp * (1f - centerPageIdx) * introAlpha

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = sidePad + screenW),
            pageSpacing = (4f * pageScale).dp,
            beyondViewportPageCount = totalPages.coerceAtLeast(3),
            modifier = Modifier
                .requiredSize(screenW * 3f, screenH)
                .graphicsLayer { translationX = introOffsetX.toPx() }
        ) { page ->
            val isCurrentPage = pagerState.currentPage == page
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .requiredSize(screenW, screenH)
                        .graphicsLayer {
                            scaleX = pageScale
                            scaleY = pageScale
                        }
                        .clip(CircleShape)
                        .background(Color.Black)
                        .hierarchicalFocusGroup(active = isCurrentPage)
                ) {
                    when {
                        page == 0 -> {
                            SettingsScreen(
                                client = localAdbClient,
                                targetHighlight = null,
                                onClientConnected = onClientConnected,
                                onOpenPermissions = onOpenPermissions,
                                onOpenWizard = onOpenWizard,
                                onRefreshPermissions = onRefreshPermissions,
                                onOpenAnimationEditor = onOpenAnimationEditor,
                                onOpenDevOptions = onOpenDevOptions,
                                onDone = {
                                    scope.launch { pagerState.animateScrollToPage(1) }
                                }
                            )
                        }
                        page == totalPages - 1 -> {
                            // Add New Mode Page
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black)
                                    .padding(horizontal = 20.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF00E676))
                                            .clickable {
                                                HapticFeedbackHelper.playButtonHaptic(context)
                                                ModeStore.createMode(context)
                                                onModesMutated()
                                                val targetPage = modes.size + 1
                                                scope.launch {
                                                    delay(80)
                                                    pagerState.animateScrollToPage(targetPage)
                                                }
                                            }
                                    ) {
                                        Text("+", color = Color(0xFF06150C), fontSize = 36.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = context.getString(R.string.mode_add_title),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = context.getString(R.string.mode_add_subtitle),
                                        color = Color(0xFF9EA7B8),
                                        fontSize = 11.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                        else -> {
                            val mode = modes.getOrNull(page - 1) ?: modes.first()
                            ModeHomePage(
                                mode = mode,
                                isActiveMode = mode.id == activeModeId,
                                canDelete = modes.size > 1,
                                setup = setup,
                                updateInfo = updateInfo,
                                mappingVersion = mappingVersion,
                                onOpenUpdateDetails = onOpenUpdateDetails,
                                onOpenA11ySettings = onOpenA11ySettings,
                                onShowAdbHelp = onShowAdbHelp,
                                onPick = { gesture -> onPick(mode.id, gesture) },
                                onReservedGesture = onReservedGesture,
                                onOpenColorPicker = { onOpenColorPicker(mode.id) },
                                onOpenRenameMode = { onOpenRenameMode(mode.id) },
                                onActivateMode = {
                                    HapticFeedbackHelper.playButtonHaptic(context)
                                    ModeStore.setActiveMode(context, mode.id, showOverlay = true)
                                    onModesMutated()
                                },
                                onOpenDeleteMode = { onOpenDeleteMode(mode.id) }
                            )
                        }
                    }
                }
            }
        }

        // Intro zoom-out overlay texts: top swipe hint, bottom modes pill, and curved orange bottom version
        if (introAlpha > 0.02f) {
            val topGapH = (screenH * ((1f - introStartScale) / 2f) - 26.dp).coerceAtLeast(28.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 26.dp, start = 22.dp, end = 22.dp)
                    .height(topGapH)
                    .fillMaxWidth()
            ) {
                Text(
                    text = context.getString(R.string.intro_swipe_hint),
                    color = Color.White.copy(alpha = 0.95f * introAlpha),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 38.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF222834).copy(alpha = 0.92f * introAlpha))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = context.getString(R.string.intro_modes_count, modes.size),
                    color = Color.White.copy(alpha = 0.95f * introAlpha),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }
            // Curved orange version string along bottom bezel
            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                val r = kotlin.math.min(size.width, size.height) / 2f - 10.dp.toPx()
                val cx = size.width / 2f
                val cy = size.height / 2f
                val path = android.graphics.Path().apply {
                    addArc(
                        android.graphics.RectF(cx - r, cy - r, cx + r, cy + r),
                        160f,
                        -140f
                    )
                }
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb((introAlpha * 255f).toInt(), 255, 85, 0)
                    textSize = 13.sp.toPx()
                    letterSpacing = 0.08f
                    textAlign = android.graphics.Paint.Align.CENTER
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
                drawContext.canvas.nativeCanvas.drawTextOnPath(versionLabel, path, 0f, 0f, paint)
            }
        }

        // Samsung-style curved top indicator across all pages
        CurvedModePageIndicator(
            modes = modes,
            currentPage = pagerState.currentPage
        )

        // Subtle side chevrons hinting horizontal swipe until first swipe
        if (!hasSwiped) {
            if (pagerState.currentPage > 0) {
                Text(
                    text = "‹",
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 5.dp)
                )
            }
            if (pagerState.currentPage < totalPages - 1) {
                Text(
                    text = "›",
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun ModeHomePage(
    mode: ButtonMode,
    isActiveMode: Boolean,
    canDelete: Boolean,
    setup: SetupState,
    updateInfo: ReleaseUpdate?,
    mappingVersion: Int,
    onOpenUpdateDetails: () -> Unit,
    onOpenA11ySettings: () -> Unit,
    onShowAdbHelp: (String, String?) -> Unit,
    onPick: (String) -> Unit,
    onReservedGesture: (String) -> Unit,
    onOpenColorPicker: () -> Unit,
    onOpenRenameMode: () -> Unit,
    onActivateMode: () -> Unit,
    onOpenDeleteMode: () -> Unit,
) {
    val context = LocalContext.current
    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val modeAccent = Color(mode.colorArgb)

    val orangeColors = ButtonDefaults.buttonColors(
        containerColor = UltraOrange,
        contentColor = Color.White,
        secondaryContentColor = Color.White.copy(alpha = 0.9f)
    )
    val redDiagColors = ButtonDefaults.buttonColors(
        containerColor = RedBannerBg,
        contentColor = Color.White,
        secondaryContentColor = Color.White.copy(alpha = 0.85f)
    )
    val cardConfiguredColors = ButtonDefaults.buttonColors(
        containerColor = Color(0xFF282E38),
        contentColor = Color.White,
        secondaryContentColor = UltraOrange
    )
    val cardUnconfiguredColors = ButtonDefaults.buttonColors(
        containerColor = Color(0xFF282E38),
        contentColor = Color.White,
        secondaryContentColor = Color(0xFF9EA7B8)
    )
    val cardLockedColors = ButtonDefaults.buttonColors(
        containerColor = Color(0xFF1D212A),
        contentColor = Color(0xFF9AA5B8),
        secondaryContentColor = WarnAmber
    )

    val reservedMap = remember(mappingVersion) { ModeStore.getReservedSwitchGestures(context) }

    val actionRows = remember(mappingVersion, mode.id) {
        Mapping.actionGestures.map { (gesture, nameRes) ->
            val act = ModeStore.getActionForMode(context, mode.id, gesture)
            Triple(gesture, context.getString(nameRes), act to Mapping.label(context, act))
        }
    }
    val topRows = remember(mappingVersion, mode.id) {
        Mapping.topGestures.map { (gesture, nameRes) ->
            val act = ModeStore.getActionForMode(context, mode.id, gesture)
            Triple(gesture, context.getString(nameRes), act to Mapping.label(context, act))
        }
    }
    val bottomRows = remember(mappingVersion, mode.id) {
        Mapping.bottomGestures.map { (gesture, nameRes) ->
            val act = ModeStore.getActionForMode(context, mode.id, gesture)
            Triple(gesture, context.getString(nameRes), act to Mapping.label(context, act))
        }
    }

    val gestureRows = remember(mappingVersion, mode.id) {
        Mapping.gestureList.map { (gesture, nameRes) ->
            val act = ModeStore.getActionForMode(context, mode.id, gesture)
            Triple(gesture, context.getString(nameRes), act to Mapping.label(context, act))
        }
    }

    val allConfiguredActions = remember(actionRows, bottomRows, topRows, gestureRows) {
        (actionRows.map { it.third.first } + bottomRows.map { it.third.first } + topRows.map { it.third.first } + gestureRows.map { it.third.first }).toSet()
    }

    var isMasterEnabled by remember(mappingVersion) { mutableStateOf(Mapping.isEnabled(context)) }

    val needsA11y = remember(allConfiguredActions, bottomRows) {
        bottomRows.any { it.third.first != "none" } || allConfiguredActions.contains("flashlight")
    }
    val needsSecureSettings = remember(allConfiguredActions, gestureRows, topRows) {
        allConfiguredActions.any { it in setOf("lte_toggle", "adb_mode") } ||
                gestureRows.any { it.third.first != "none" } ||
                ModeStore.getActionForMode(context, mode.id, "top_double") != "none" ||
                ModeStore.getActionForMode(context, mode.id, "top_long") != "none"
    }
    val needsMediaBridge = remember(allConfiguredActions, setup.a11yEnabled) {
        setup.a11yEnabled || allConfiguredActions.any { act -> act == "flashlight" || Mapping.mediaActions.any { it.first == act } }
    }

    val needsOverlay = remember(allConfiguredActions) {
        allConfiguredActions.contains("red_flashlight") ||
                allConfiguredActions.contains("flashlight") ||
                allConfiguredActions.contains("mode_next") ||
                allConfiguredActions.contains("mode_prev")
    }
    val needsAssistant = remember(allConfiguredActions, isMasterEnabled) {
        val topLong = ModeStore.getActionForMode(context, mode.id, "top_long")
        isMasterEnabled && topLong != "none" && topLong != "assistant"
    }

    val needsTocToc = remember(allConfiguredActions, isMasterEnabled) {
        isMasterEnabled && ModeStore.getActionForMode(context, mode.id, "toctoc") != "none"
    }

    val needsSamsungPayFreeze = remember(allConfiguredActions, isMasterEnabled, mappingVersion) {
        isMasterEnabled && ModeStore.getActionForMode(context, mode.id, "bottom_long") != "none" && AdbLocalManager.isSamsungPayEnabled(context)
    }

    val hasPendingRequiredAction = (!setup.a11yEnabled && needsA11y) ||
            (setup.hasActionButton && !setup.actionRouted) ||
            (!setup.overlayAllowed && needsOverlay) ||
            (!setup.mediaListenerEnabled && needsMediaBridge) ||
            (!setup.secureSettingsGranted && needsSecureSettings) ||
            (!setup.isAssistant && needsAssistant) ||
            (!setup.isTocTocConfigured && needsTocToc) ||
            needsSamsungPayFreeze

    Box(modifier = Modifier.fillMaxSize()) {
        ScreenScaffold(scrollState = columnState) { _ ->
            var isTopExpanded by remember { mutableStateOf(false) }
            var isActionExpanded by remember { mutableStateOf(false) }
            var isBottomExpanded by remember { mutableStateOf(false) }
            var isGesturesExpanded by remember { mutableStateOf(false) }

            TransformingLazyColumn(
                state = columnState,
                contentPadding = PaddingValues(top = 44.dp, bottom = 76.dp, start = 10.dp, end = 10.dp)
            ) {
                // Smart Mode Header: Large clickable color ball + clickable mode name + Active chip
                item(key = "mode_header_${mode.id}") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Large clickable color ball -> RGB Color Picker
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(modeAccent)
                                    .clickable {
                                        HapticFeedbackHelper.playUiTap(context)
                                        onOpenColorPicker()
                                    }
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            // Clickable mode name -> Rename editor
                            Text(
                                text = mode.name,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        HapticFeedbackHelper.playUiTap(context)
                                        onOpenRenameMode()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .basicMarquee()
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isActiveMode) modeAccent.copy(alpha = 0.22f) else Color(0xFF232833))
                                .clickable(enabled = !isActiveMode) { onActivateMode() }
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (isActiveMode) context.getString(R.string.mode_badge_active) else context.getString(R.string.mode_btn_activate),
                                color = if (isActiveMode) Color(0xFF00E676) else Color(0xFFC5CDD9),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }





            if (updateInfo != null) {
                item(key = "update_banner") {
                    Button(
                        onClick = onOpenUpdateDetails,
                        label = {
                            val bannerTitleRes = if (updateInfo.isPrerelease) {
                                R.string.update_banner_title_beta
                            } else {
                                R.string.update_banner_title
                            }
                            Text(
                                context.getString(bannerTitleRes, updateInfo.versionName),
                                maxLines = 1,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.basicMarquee()
                            )
                        },
                        secondaryLabel = {
                            Text(
                                context.getString(R.string.update_banner_sub),
                                maxLines = 1,
                                modifier = Modifier.basicMarquee()
                            )
                        },
                        colors = orangeColors,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                    )
                }
            }

            if (hasPendingRequiredAction) {
                item(key = "diag_header") {
                    ListHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec)
                    ) {
                        Text(context.getString(R.string.diag_header_status), color = RedAlert, fontWeight = FontWeight.Bold)
                    }
                }
                if (!setup.isAssistant && needsAssistant) {
                    item(key = "diag_assistant") {
                        Button(
                            onClick = {
                                openAssistantSettings(context)
                            },
                            label = {
                                Text(
                                    context.getString(R.string.diag_assistant_title),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            secondaryLabel = {
                                Text(
                                    context.getString(R.string.diag_assistant_sub),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            colors = redDiagColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                        )
                    }
                }
                if (!setup.isTocTocConfigured && needsTocToc) {
                    item(key = "diag_toctoc") {
                        Button(
                            onClick = {
                                openTocTocSettings(context)
                            },
                            label = {
                                Text(
                                    context.getString(R.string.diag_toctoc_title),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            secondaryLabel = {
                                Text(
                                    context.getString(R.string.diag_toctoc_sub),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            colors = redDiagColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                        )
                    }
                }
                if (setup.hasActionButton && !setup.actionRouted) {
                    item(key = "diag_route") {
                        Button(
                            onClick = {
                                onShowAdbHelp(context.getString(R.string.diag_dialog_route_body), "ACTION_ROUTE")
                            },
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        context.getString(R.string.diag_route_title),
                                        maxLines = 1,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .basicMarquee()
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF2E323A))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "ADB",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            },
                            secondaryLabel = {
                                Text(
                                    context.getString(R.string.diag_route_sub),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            colors = redDiagColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                        )
                    }
                }
                if (!setup.overlayAllowed && needsOverlay) {
                    item(key = "diag_overlay") {
                        Button(
                            onClick = {
                                onShowAdbHelp(context.getString(R.string.diag_dialog_overlay_body), "OVERLAY")
                            },
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        context.getString(R.string.diag_overlay_title),
                                        maxLines = 1,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .basicMarquee()
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF2E323A))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "ADB",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            },
                            secondaryLabel = {
                                Text(
                                    context.getString(R.string.diag_overlay_sub),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            colors = redDiagColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                        )
                    }
                }
                if (!setup.a11yEnabled && needsA11y) {
                    item(key = "diag_a11y") {
                        Button(
                            onClick = onOpenA11ySettings,
                            label = {
                                Text(
                                    context.getString(R.string.diag_a11y_title),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            secondaryLabel = {
                                Text(
                                    context.getString(R.string.diag_a11y_sub),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            colors = redDiagColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                        )
                    }
                }
                if (!setup.mediaListenerEnabled && needsMediaBridge) {
                    item(key = "diag_media") {
                        Button(
                            onClick = {
                                onShowAdbHelp(context.getString(R.string.diag_dialog_media_body), "NOTIFICATION_LISTENER")
                            },
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        context.getString(R.string.diag_media_title),
                                        maxLines = 1,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .basicMarquee()
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF2E323A))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "ADB",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            },
                            secondaryLabel = {
                                Text(
                                    context.getString(R.string.diag_media_sub),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            colors = redDiagColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                        )
                    }
                }
                if (!setup.secureSettingsGranted && needsSecureSettings) {
                    item(key = "diag_secure") {
                        Button(
                            onClick = {
                                onShowAdbHelp(context.getString(R.string.diag_dialog_secure_body), "SECURE_SETTINGS")
                            },
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        context.getString(R.string.diag_secure_settings),
                                        maxLines = 1,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .basicMarquee()
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF2E323A))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "ADB",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            },
                            secondaryLabel = {
                                Text(
                                    context.getString(R.string.diag_secure_settings_sub),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            colors = redDiagColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                        )
                    }
                }
                if (needsSamsungPayFreeze) {
                    item(key = "diag_samsung_pay") {
                        Button(
                            onClick = {
                                onShowAdbHelp(context.getString(R.string.diag_dialog_samsung_pay_conflict_body), "SAMSUNG_PAY")
                            },
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        context.getString(R.string.diag_samsung_pay_conflict_title),
                                        maxLines = 1,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .basicMarquee()
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF2E323A))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "ADB",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            },
                            secondaryLabel = {
                                Text(
                                    context.getString(R.string.diag_samsung_pay_conflict_sub),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            },
                            colors = redDiagColors,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                        )
                    }
                }
                item(key = "diag_bottom_spacer") {
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            // Top Button Collapsible Section Card
            item(key = "master_bottom_spacer") {
                Spacer(modifier = Modifier.height(14.dp))
            }

            item(key = "card_top_section") {
                val topCount = topRows.count { it.third.first != "none" }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF181B22))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                isTopExpanded = !isTopExpanded
                                HapticFeedbackHelper.playUiTap(context)
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_watch_top_button),
                                contentDescription = null,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = context.getString(R.string.hdr_top_button),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (topCount > 0) context.getString(R.string.count_configured, topCount) else context.getString(R.string.status_unassigned),
                                    color = if (topCount > 0) UltraOrange else Color(0xFF9EA7B8),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (topCount > 0) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                        CollapseChevron(isExpanded = isTopExpanded)
                    }

                    if (isTopExpanded) {
                        Spacer(modifier = Modifier.height(6.dp))
                        topRows.forEachIndexed { idx, (gesture, name, actPair) ->
                            if (idx > 0) Spacer(modifier = Modifier.height(4.dp))
                            val (currentAction, currentLabel) = actPair
                            val reserved = reservedMap[gesture]?.takeIf { it.ownerModeId != mode.id }
                            val isConfigured = currentAction != "none"
                            val subtitleText = when {
                                reserved != null -> context.getString(R.string.mode_reserved_subtitle)
                                gesture == "top_long" && isConfigured -> {
                                    if (currentAction == "assistant") context.getString(R.string.sub_native_google, currentLabel)
                                    else context.getString(R.string.sub_auto_routed_adb, currentLabel)
                                }
                                else -> currentLabel
                            }
                            Button(
                                onClick = {
                                    if (reserved != null) onReservedGesture(reserved.ownerModeName)
                                    else onPick(gesture)
                                },
                                icon = { GestureGlyphIcon(gesture, Color.White) },
                                label = {
                                    Text(
                                        if (reserved != null) "🔒 $name" else name,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee()
                                    )
                                },
                                secondaryLabel = {
                                    Text(subtitleText, maxLines = 1, modifier = Modifier.basicMarquee())
                                },
                                colors = when {
                                    reserved != null -> cardLockedColors
                                    isConfigured -> cardConfiguredColors
                                    else -> cardUnconfiguredColors
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            item(key = "top_section_spacer") {
                Spacer(modifier = Modifier.height(14.dp))
            }

            if (setup.hasActionButton) {
                // Action Button Collapsible Section Card
                item(key = "card_action_section") {
                    val actionCount = actionRows.count { it.third.first != "none" }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF181B22))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    isActionExpanded = !isActionExpanded
                                    HapticFeedbackHelper.playUiTap(context)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_watch_quick_button),
                                    contentDescription = null,
                                    modifier = Modifier.size(38.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = context.getString(R.string.hdr_center_button),
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (actionCount > 0) context.getString(R.string.count_configured, actionCount) else context.getString(R.string.status_unassigned),
                                        color = if (actionCount > 0) UltraOrange else Color(0xFF9EA7B8),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (actionCount > 0) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                            CollapseChevron(isExpanded = isActionExpanded)
                        }

                        if (isActionExpanded) {
                            Text(
                                text = context.getString(R.string.hdr_center_button_note),
                                color = Color(0xFF9EA7B8),
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }

                        if (isActionExpanded) {
                            Spacer(modifier = Modifier.height(6.dp))
                            actionRows.forEachIndexed { idx, (gesture, name, actPair) ->
                                if (idx > 0) Spacer(modifier = Modifier.height(4.dp))
                                val (currentAction, currentLabel) = actPair
                                val reserved = reservedMap[gesture]?.takeIf { it.ownerModeId != mode.id }
                                val isConfigured = currentAction != "none"
                                Button(
                                    onClick = {
                                        if (reserved != null) onReservedGesture(reserved.ownerModeName)
                                        else onPick(gesture)
                                    },
                                    icon = { GestureGlyphIcon(gesture, Color.White) },
                                    label = {
                                        Text(
                                            if (reserved != null) "🔒 $name" else name,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            modifier = Modifier.basicMarquee()
                                        )
                                    },
                                    secondaryLabel = {
                                        Text(
                                            if (reserved != null) context.getString(R.string.mode_reserved_subtitle) else currentLabel,
                                            maxLines = 1,
                                            modifier = Modifier.basicMarquee()
                                        )
                                    },
                                    colors = when {
                                        reserved != null -> cardLockedColors
                                        isConfigured -> cardConfiguredColors
                                        else -> cardUnconfiguredColors
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                item(key = "section_spacer") {
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            // Bottom Button Collapsible Section Card
            item(key = "card_bottom_section") {
                val bottomCount = bottomRows.count { it.third.first != "none" }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF181B22))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                isBottomExpanded = !isBottomExpanded
                                HapticFeedbackHelper.playUiTap(context)
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_watch_bottom_button),
                                contentDescription = null,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = context.getString(R.string.hdr_bottom_button),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (bottomCount > 0) context.getString(R.string.count_configured, bottomCount) else context.getString(R.string.status_unassigned),
                                    color = if (bottomCount > 0) UltraOrange else Color(0xFF9EA7B8),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (bottomCount > 0) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                        CollapseChevron(isExpanded = isBottomExpanded)
                    }

                    if (isBottomExpanded) {
                        Text(
                            text = context.getString(R.string.hdr_center_button_note),
                            color = Color(0xFF9EA7B8),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        bottomRows.forEachIndexed { idx, (gesture, name, actPair) ->
                            if (idx > 0) Spacer(modifier = Modifier.height(4.dp))
                            val (currentAction, currentLabel) = actPair
                            val reserved = reservedMap[gesture]?.takeIf { it.ownerModeId != mode.id }
                            val isConfigured = currentAction != "none"
                            Button(
                                onClick = {
                                    if (reserved != null) onReservedGesture(reserved.ownerModeName)
                                    else onPick(gesture)
                                },
                                icon = { GestureGlyphIcon(gesture, Color.White) },
                                label = {
                                    Text(
                                        if (reserved != null) "🔒 $name" else name,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee()
                                    )
                                },
                                secondaryLabel = {
                                    Text(
                                        if (reserved != null) context.getString(R.string.mode_reserved_subtitle) else currentLabel,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee()
                                    )
                                },
                                colors = when {
                                    reserved != null -> cardLockedColors
                                    isConfigured -> cardConfiguredColors
                                    else -> cardUnconfiguredColors
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Samsung Gestures Collapsible Section Card
            item(key = "card_gestures_spacer") {
                Spacer(modifier = Modifier.height(14.dp))
            }

            item(key = "card_gestures_section") {
                val gestureCount = gestureRows.count { it.third.first != "none" }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF181B22))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                isGesturesExpanded = !isGesturesExpanded
                                HapticFeedbackHelper.playUiTap(context)
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_wrist_gesture),
                                contentDescription = null,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = context.getString(R.string.hdr_gestures),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (gestureCount > 0) context.getString(R.string.status_toctoc_active) else context.getString(R.string.status_unassigned),
                                    color = if (gestureCount > 0) UltraOrange else Color(0xFF9EA7B8),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (gestureCount > 0) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                        CollapseChevron(isExpanded = isGesturesExpanded)
                    }

                    if (isGesturesExpanded) {
                        Spacer(modifier = Modifier.height(6.dp))
                        gestureRows.forEachIndexed { idx, (gesture, name, actPair) ->
                            if (idx > 0) Spacer(modifier = Modifier.height(4.dp))
                            val (currentAction, currentLabel) = actPair
                            val reserved = reservedMap[gesture]?.takeIf { it.ownerModeId != mode.id }
                            val isConfigured = currentAction != "none"
                            Button(
                                onClick = {
                                    if (reserved != null) onReservedGesture(reserved.ownerModeName)
                                    else onPick(gesture)
                                },
                                icon = { GestureGlyphIcon(gesture, Color.White) },
                                label = {
                                    Text(
                                        if (reserved != null) "🔒 $name" else name,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee()
                                    )
                                },
                                secondaryLabel = {
                                    Text(
                                        if (reserved != null) context.getString(R.string.mode_reserved_subtitle) else currentLabel,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee()
                                    )
                                },
                                colors = when {
                                    reserved != null -> cardLockedColors
                                    isConfigured -> cardConfiguredColors
                                    else -> cardUnconfiguredColors
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (canDelete) {
                item(key = "delete_mode_spacer") {
                    Spacer(modifier = Modifier.height(14.dp))
                }
                item(key = "delete_mode_btn") {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFC62828))
                                .clickable {
                                    HapticFeedbackHelper.playUiTap(context)
                                    onOpenDeleteMode()
                                }
                        ) {
                            com.aaronhrndz.ultraremapper.ui.MatTrashIcon(
                                tint = Color.White,
                                size = 22.dp
                            )
                        }
                    }
                }
            }
        }
        }
        // Colored perimeter ring drawn above cards so it never gets covered
        ModePerimeterRing(colorArgb = mode.colorArgb)
    }
}

@Composable
private fun GestureGlyphIcon(gesture: String, tint: Color = Color.White) {
    Canvas(modifier = Modifier.size(width = 24.dp, height = 16.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val dotR = 2.6.dp.toPx()
        val spacing = 6.6.dp.toPx()
        when (gesture) {
            "single", "bottom_single" -> {
                drawCircle(color = tint, radius = dotR, center = Offset(cx, cy))
            }
            "double", "top_double", "bottom_double_tap" -> {
                drawCircle(color = tint, radius = dotR, center = Offset(cx - spacing * 0.5f, cy))
                drawCircle(color = tint, radius = dotR, center = Offset(cx + spacing * 0.5f, cy))
            }
            "bottom_triple_tap" -> {
                drawCircle(color = tint, radius = dotR, center = Offset(cx - spacing, cy))
                drawCircle(color = tint, radius = dotR, center = Offset(cx, cy))
                drawCircle(color = tint, radius = dotR, center = Offset(cx + spacing, cy))
            }
            "long", "top_long", "bottom_long" -> {
                val w = 16.dp.toPx()
                val h = 4.6.dp.toPx()
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(cx - w / 2f, cy - h / 2f),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(h / 2f, h / 2f)
                )
            }
            else -> {
                drawCircle(color = tint, radius = dotR, center = Offset(cx, cy))
            }
        }
    }
}

@Composable
private fun ActionPicker(
    modeId: String,
    gesture: String,
    appsCount: Int,
    haInstalled: Boolean,
    onOpenAppList: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    val current = remember(modeId, gesture) { ModeStore.getActionForMode(context, modeId, gesture) }
    val currentLabel = remember(current) { Mapping.label(context, current) }
    val titleRes = remember(gesture) { Mapping.gestures.toMap()[gesture] }
    val title = remember(titleRes, gesture) { if (titleRes != null) context.getString(titleRes) else gesture }
    val isApp = remember(current) { current.startsWith("app:") }

    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    val radioColors = RadioButtonDefaults.radioButtonColors(
        selectedContainerColor = SlateCard,
        selectedContentColor = Color.White,
        selectedSecondaryContentColor = UltraOrange,
        selectedControlColor = UltraOrange,
        unselectedContainerColor = SlateCard,
        unselectedContentColor = Color.White,
        unselectedSecondaryContentColor = Color(0xFF9EA7B8),
        unselectedControlColor = Color(0xFF8A93A2)
    )

    val disabledRadioColors = RadioButtonDefaults.radioButtonColors(
        selectedContainerColor = SlateCard.copy(alpha = 0.5f),
        selectedContentColor = Color(0xFF6A717E),
        selectedSecondaryContentColor = Color(0xFF5A606C),
        selectedControlColor = Color(0xFF5A606C),
        unselectedContainerColor = SlateCard.copy(alpha = 0.5f),
        unselectedContentColor = Color(0xFF6A717E),
        unselectedSecondaryContentColor = Color(0xFF5A606C),
        unselectedControlColor = Color(0xFF4A505C)
    )

    ScreenScaffold(scrollState = columnState) { _ ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = PaddingValues(top = 22.dp, bottom = 80.dp, start = 8.dp, end = 8.dp)
        ) {
            item(key = "picker_title") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        title,
                        color = UltraOrange,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Open App row at the top (navigates to app list with real icons)
            item(key = "open_app_entry") {
                RadioButton(
                    selected = isApp,
                    onSelect = onOpenAppList,
                    label = {
                        Text(
                            context.getString(R.string.open_app),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    secondaryLabel = {
                        Text(
                            if (isApp) currentLabel else context.getString(R.string.choose_from_apps, appsCount),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            item(key = "none_entry") {
                val selected = current == "none"
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect("none") },
                    label = {
                        Text(
                            context.getString(R.string.nothing),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            // ==================== SECTION: MODES ====================
            item(key = "section_hdr_modes") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp, bottom = 4.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_section_modes),
                        color = UltraOrange,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            items(Mapping.modeActions, key = { "mode_${it.first}" }) { (action, labelRes) ->
                val selected = action == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(action) },
                    label = {
                        Text(
                            context.getString(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            // ==================== SECTION: PHONE ACTIONS ====================
            item(key = "section_hdr_phone") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 22.dp, bottom = 4.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_section_phone),
                        color = UltraOrange,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            items(Mapping.phoneActions, key = { "phone_${it.first}" }) { (action, labelRes) ->
                val selected = action == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(action) },
                    label = {
                        Text(
                            context.getString(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            // ==================== SECTION: WATCH ACTIONS ====================
            item(key = "section_hdr_watch") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp, bottom = 4.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_section_watch),
                        color = UltraOrange,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            // Samsung Health Section
            item(key = "hdr_shealth") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_shealth),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            items(Mapping.shealthActions, key = { "sh_${it.first}" }) { (action, labelRes) ->
                val selected = action == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(action) },
                    label = {
                        Text(
                            context.getString(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            // Samsung Functions Section
            item(key = "hdr_samsung") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_samsung),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            items(Mapping.samsungActions, key = { "sam_${it.first}" }) { (action, labelRes) ->
                val selected = action == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(action) },
                    label = {
                        Text(
                            context.getString(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            // Development / ADB Section
            item(key = "hdr_dev") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_dev),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            items(Mapping.devActions, key = { "dev_${it.first}" }) { (action, labelRes) ->
                val selected = action == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(action) },
                    label = {
                        Text(
                            context.getString(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            // Utility Actions Section
            item(key = "hdr_utility") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_utility),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            items(Mapping.utilityActions, key = { "ut_${it.first}" }) { (action, labelRes) ->
                val selected = action == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(action) },
                    label = {
                        Text(
                            context.getString(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            // Home Assistant Section
            item(key = "hdr_home_assistant") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_home_assistant),
                        color = if (haInstalled) Color.White else Color(0xFF7A8392),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Synced custom Home Assistant actions (ha:<id>)
            val haCustomWatchActions = HomeAssistantManager.getActions(context)
            items(haCustomWatchActions, key = { "ha_custom_${it.id}" }) { haAct ->
                val actKey = "ha:${haAct.id}"
                val selected = actKey == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(actKey) },
                    label = {
                        Text(
                            haAct.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            items(Mapping.homeAssistantActions, key = { "ha_${it.first}" }) { (action, labelRes) ->
                val selected = action == current
                RadioButton(
                    selected = selected,
                    enabled = haInstalled,
                    onSelect = { if (haInstalled) onSelect(action) },
                    label = {
                        Text(
                            context.getString(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    secondaryLabel = if (!haInstalled) {
                        {
                            Text(
                                context.getString(R.string.app_not_installed),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee()
                            )
                        }
                    } else null,
                    colors = if (haInstalled) radioColors else disabledRadioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }

            // Media & Volume Section
            item(key = "hdr_media") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp)
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.hdr_media),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            items(Mapping.mediaActions, key = { "med_${it.first}" }) { (action, labelRes) ->
                val selected = action == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(action) },
                    label = {
                        Text(
                            context.getString(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }
        }
    }
}

@Composable
private fun AppListPicker(
    gesture: String,
    apps: List<AppEntry>,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    val current = remember(gesture) { Mapping.get(context, gesture) }
    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    val radioColors = RadioButtonDefaults.radioButtonColors(
        selectedContainerColor = SlateCard,
        selectedContentColor = Color.White,
        selectedControlColor = UltraOrange,
        unselectedContainerColor = SlateCard,
        unselectedContentColor = Color.White,
        unselectedControlColor = Color(0xFF8A93A2)
    )

    ScreenScaffold(scrollState = columnState) { _ ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = PaddingValues(top = 26.dp, bottom = 76.dp, start = 10.dp, end = 10.dp)
        ) {
            item(key = "app_list_hdr") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(context.getString(R.string.select_app), color = UltraOrange, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }

            items(apps, key = { it.action }) { app ->
                val selected = app.action == current
                RadioButton(
                    selected = selected,
                    onSelect = { onSelect(app.action) },
                    icon = if (app.icon != null) {
                        {
                            Image(
                                bitmap = app.icon,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                            )
                        }
                    } else null,
                    label = {
                        Text(
                            app.label,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    colors = radioColors,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }
        }
    }
}

@Composable
private fun UpdateDetailsScreen(
    update: ReleaseUpdate,
    autoStartInstall: Boolean = false,
    onOpenOnPhone: () -> Unit,
) {
    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val cleanNotes = remember(update.releaseNotes) {
        update.releaseNotes
            .lines()
            .map { it.trim().removePrefix("###").removePrefix("##").removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .map { it.replace("**", "") }
    }

    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    var downloadProgress by remember { mutableStateOf("") }
    var downloadFraction by remember { mutableFloatStateOf(0f) }
    var autoStarted by remember { mutableStateOf(false) }
    val isDownloading = downloadProgress.isNotEmpty()

    DisposableEffect(isDownloading) {
        view.keepScreenOn = isDownloading
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(autoStartInstall, update) {
        if (autoStartInstall && !autoStarted && !isDownloading) {
            autoStarted = true
            UpdateChecker.downloadAndInstallOnWatch(context, update) { fraction, status ->
                downloadFraction = fraction
                downloadProgress = status
            }
        }
    }

    ScreenScaffold(scrollState = columnState) { _ ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = PaddingValues(top = 26.dp, bottom = 76.dp, start = 10.dp, end = 10.dp)
        ) {
            item(key = "upd_title") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    val titleRes = if (update.isPrerelease) {
                        R.string.update_details_title_beta
                    } else {
                        R.string.update_details_title
                    }
                    Text(
                        context.getString(titleRes, update.versionName),
                        color = UltraOrange,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            item(key = "upd_install_watch") {
                Button(
                    onClick = {
                        if (!isDownloading) {
                            UpdateChecker.downloadAndInstallOnWatch(context, update) { fraction, status ->
                                downloadFraction = fraction
                                downloadProgress = status
                            }
                        }
                    },
                    label = {
                        Text(
                            if (isDownloading) downloadProgress else context.getString(R.string.update_install_watch),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    },
                    secondaryLabel = {
                        if (isDownloading && downloadFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.35f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(downloadFraction.coerceIn(0f, 1f))
                                        .height(4.dp)
                                        .background(Color.White)
                                )
                            }
                        } else {
                            Text(context.getString(R.string.update_install_watch_sub), maxLines = 1, modifier = Modifier.basicMarquee())
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = UltraOrange,
                        contentColor = Color.White,
                        secondaryContentColor = Color.White.copy(alpha = 0.9f)
                    ),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 14.dp)
                        .transformedHeight(this, transformationSpec)
                )
            }

            if (cleanNotes.isNotEmpty()) {
                item(key = "upd_notes_hdr") {
                    ListHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec)
                    ) {
                        Text(context.getString(R.string.update_whats_new), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                items(cleanNotes, key = { it }) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD5DCE6),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                            .transformedHeight(this, transformationSpec)
                    )
                }
            }
        }
    }
}

@Composable
private fun AdbHelpScreen(
    text: String,
    targetHighlight: String? = null,
    onOpenSettings: (String?) -> Unit,
    onDone: () -> Unit,
) {
    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val context = LocalContext.current

    ScreenScaffold(scrollState = columnState) { _ ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = PaddingValues(top = 26.dp, bottom = 76.dp, start = 10.dp, end = 10.dp)
        ) {
            item(key = "help_title") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        context.getString(R.string.diag_dialog_adb_title),
                        color = UltraOrange,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
            item(key = "help_body") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF181B22))
                        .padding(12.dp)
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        lineHeight = 16.sp
                    )
                }
            }
            item(key = "help_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
            item(key = "help_settings") {
                Button(
                    onClick = { onOpenSettings(targetHighlight) },
                    label = {
                        Text(
                            context.getString(R.string.diag_dialog_go_to_settings),
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth().basicMarquee()
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = UltraOrange,
                        contentColor = Color.White
                    ),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }
            item(key = "help_spacer_buttons") {
                Spacer(modifier = Modifier.height(4.dp))
            }
            item(key = "help_close") {
                Button(
                    onClick = onDone,
                    label = {
                        Text(
                            context.getString(R.string.diag_dialog_close),
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth().basicMarquee()
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1F232A),
                        contentColor = Color(0xFF9EA7B8)
                    ),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }
        }
    }
}

@Composable
private fun AnimatedSplashScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val scale = remember { Animatable(0.85f) }
    val offsetY = remember { Animatable(0f) }
    val versionAlpha = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.3.21"
        } catch (_: Exception) {
            "1.3.21"
        }
    }

    LaunchedEffect(Unit) {
        // 1. Initial short pause centered (300ms)
        delay(300L)

        // 2. Displace upward while enlarging (scale 0.85 -> 1.18, offset 0 -> -20dp) over 500ms
        coroutineScope {
            launch {
                scale.animateTo(1.18f, animationSpec = tween(500, easing = FastOutSlowInEasing))
            }
            launch {
                offsetY.animateTo(-20f, animationSpec = tween(500, easing = FastOutSlowInEasing))
            }
            launch {
                // Version code fades in smoothly as logo reaches upper position
                delay(150L)
                versionAlpha.animateTo(1f, animationSpec = tween(350, easing = FastOutSlowInEasing))
            }
        }

        // 3. Hold complete splash (350ms)
        delay(350L)

        // 4. Smooth exit fade-out transition into menu (300ms) -> total = 1.5s
        exitAlpha.animateTo(0f, animationSpec = tween(300, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .offset(y = offsetY.value.dp)
                .padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .scale(scale.value),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    alpha = exitAlpha.value,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            val isBetaChannel = remember { UpdateChecker.isBetaChannel(context) }
            val isBetaInstalled = remember { versionName.contains("beta", ignoreCase = true) }
            val splashVersionText = if (isBetaInstalled) {
                "v$versionName (Beta)"
            } else if (isBetaChannel) {
                "v$versionName [Beta]"
            } else {
                "v$versionName"
            }
            Text(
                text = splashVersionText,
                color = UltraOrange.copy(alpha = versionAlpha.value * exitAlpha.value),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
    }
}


@Composable
private fun DevOptionsScreen(
    onDone: () -> Unit,
    onBetaChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    var isBeta by remember { mutableStateOf(UpdateChecker.isBetaChannel(context)) }
    val columnState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(scrollState = columnState) { _ ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = PaddingValues(top = 36.dp, bottom = 40.dp, start = 14.dp, end = 14.dp)
        ) {
            item(key = "dev_header") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        text = context.getString(R.string.dev_options_title),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "beta_switch") {
                Button(
                    onClick = {
                        val next = !isBeta
                        isBeta = next
                        UpdateChecker.setBetaChannel(context, next)
                        onBetaChanged()
                    },
                    label = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = context.getString(R.string.dev_beta_title),
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(20.dp)
                                    .clip(CircleShape)
                                    .background(if (isBeta) UltraOrange else Color(0xFF434954))
                                    .padding(2.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .align(if (isBeta) Alignment.CenterEnd else Alignment.CenterStart)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    },
                    secondaryLabel = {
                        Text(
                            text = context.getString(R.string.dev_beta_desc),
                            color = Color(0xFF9EA7B8),
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateCard),
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                )
            }
        }
    }
}
