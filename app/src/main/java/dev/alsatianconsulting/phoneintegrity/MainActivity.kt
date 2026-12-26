package dev.alsatianconsulting.phoneintegrity

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.alsatianconsulting.phoneintegrity.collectors.DataActionsCollector
import dev.alsatianconsulting.phoneintegrity.collectors.OptionalRecordingSettings
import dev.alsatianconsulting.phoneintegrity.data.db.SessionEntity
import dev.alsatianconsulting.phoneintegrity.data.model.AppDiff
import dev.alsatianconsulting.phoneintegrity.data.model.AppSnapshot
import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix
import dev.alsatianconsulting.phoneintegrity.data.repository.AccessLosses
import dev.alsatianconsulting.phoneintegrity.data.repository.HashChain
import dev.alsatianconsulting.phoneintegrity.data.repository.ReportCounters
import dev.alsatianconsulting.phoneintegrity.data.repository.ReportEvidenceDeriver
import dev.alsatianconsulting.phoneintegrity.data.repository.ReportSummaryFindings
import dev.alsatianconsulting.phoneintegrity.data.repository.RouteEventPinSelector
import dev.alsatianconsulting.phoneintegrity.export.ExportManager
import dev.alsatianconsulting.phoneintegrity.security.PinManager
import dev.alsatianconsulting.phoneintegrity.session.SessionManager
import dev.alsatianconsulting.phoneintegrity.ui.components.ExportPasswordOption
import dev.alsatianconsulting.phoneintegrity.ui.components.rememberExportPasswordState
import dev.alsatianconsulting.phoneintegrity.ui.components.InfoPanel
import dev.alsatianconsulting.phoneintegrity.ui.components.Section
import dev.alsatianconsulting.phoneintegrity.ui.navigation.AppTab
import dev.alsatianconsulting.phoneintegrity.ui.theme.PhoneIntegrityTheme
import dev.alsatianconsulting.phoneintegrity.ui.theme.IntegrityOrange
import dev.alsatianconsulting.phoneintegrity.util.Geo
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import dev.alsatianconsulting.phoneintegrity.util.Permissions
import dev.alsatianconsulting.phoneintegrity.util.UpdateChecker
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PhoneIntegrityTheme {
                PhoneIntegrityAppScreen(application as PhoneIntegrityApp)
            }
        }
    }

    /**
     * While a session is active, opening the app restarts the service if it
     * was stopped and lets it take back the microphone after a reboot.
     */
    override fun onResume() {
        super.onResume()
        if (!dev.alsatianconsulting.phoneintegrity.session.SessionManager(this).isActiveDirectBoot()) return
        try {
            androidx.core.content.ContextCompat.startForegroundService(
                this,
                android.content.Intent(this, dev.alsatianconsulting.phoneintegrity.session.IntegritySessionService::class.java)
                    .setAction(dev.alsatianconsulting.phoneintegrity.session.IntegritySessionService.ACTION_FOREGROUND_RESUME)
            )
        } catch (_: RuntimeException) {
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhoneIntegrityAppScreen(app: PhoneIntegrityApp) {
    val context = LocalContext.current
    val latest by app.repository.latestSessionFlow().collectAsState(initial = null)
    var selected by remember { mutableStateOf(AppTab.Summary) }
    var events by remember { mutableStateOf<List<IntegrityEvent>>(emptyList()) }
    var reportUnlocked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(latest?.id, latest?.active) {
        latest?.let { events = app.repository.events(it.id) }
        if (latest?.active == true) reportUnlocked = false
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Phone Integrity") }) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = selected.ordinal) {
                AppTab.entries.forEach { tab ->
                    Tab(selected = selected == tab, onClick = { selected = tab }, text = { Text(tab.label) })
                }
            }
            when (selected) {
                AppTab.Summary -> SummaryScreen(latest, events, onRefresh = {
                    scope.launch { latest?.let { events = app.repository.events(it.id) } }
                }, reportUnlocked = reportUnlocked, onReportUnlocked = { reportUnlocked = true })
                AppTab.Baseline -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { dev.alsatianconsulting.phoneintegrity.ui.screens.BaselineScreen(app) }
                AppTab.Timeline -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { EventList(events, enableFilters = true) }
                AppTab.AppActions -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { AppActionsReportScreen(latest, events) }
                AppTab.PhoneActions -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { PhoneActionsReportScreen(latest, events) }
                AppTab.Peripheral -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { PeripheralReportScreen(events) }
                AppTab.Network -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { NetworkReportScreen(events) }
                AppTab.Movement -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { MovementReportScreen(events) }
                AppTab.Notifications -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { NotificationsReportScreen(events) }
                AppTab.AudioActions -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { AudioActionsReportScreen(events) }
                AppTab.ScreenRecording -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { ScreenRecordingReportScreen(events) }
                AppTab.DataActions -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { DataActionsReportScreen(events) }
                AppTab.Evidence -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { EvidenceScreen(events) }
                AppTab.Tamper -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { TamperIntegrityReportScreen(events) }
                AppTab.MapRoute -> SensitiveReportScreen(reportUnlocked, onUnlocked = { reportUnlocked = true }) { RouteScreen(app, latest, events) }
                AppTab.ExportDelete -> ExportDeleteScreen(app, latest)
                AppTab.About -> AboutScreen()
            }
        }
    }
}

@Composable
private fun SummaryScreen(
    session: SessionEntity?,
    events: List<IntegrityEvent>,
    onRefresh: () -> Unit,
    reportUnlocked: Boolean,
    onReportUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { SessionManager(context) }
    val pinManager = remember { PinManager(context) }
    var pin by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var audioEnabled by remember { mutableStateOf(OptionalRecordingSettings.isAudioEnabled(context)) }
    var screenEnabled by remember { mutableStateOf(OptionalRecordingSettings.isScreenEnabled(context)) }
    var screenCaptureResultCode by remember { mutableStateOf<Int?>(null) }
    var screenCaptureData by remember { mutableStateOf<Intent?>(null) }
    val permissionsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    val screenCaptureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            screenCaptureResultCode = result.resultCode
            screenCaptureData = result.data
            status = "Screen recording consent prepared for the next session."
        } else {
            screenCaptureResultCode = null
            screenCaptureData = null
            OptionalRecordingSettings.setScreenEnabled(context, false)
            screenEnabled = false
            status = "Screen recording consent was not granted."
        }
    }
    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val prefs = context.getSharedPreferences(DataActionsCollector.SAF_PREFS, android.content.Context.MODE_PRIVATE)
            val roots = prefs.getStringSet(DataActionsCollector.SAF_ROOTS, emptySet()).orEmpty().toMutableSet()
            roots += uri.toString()
            prefs.edit().putStringSet(DataActionsCollector.SAF_ROOTS, roots).apply()
            status = "SAF folder selected for metadata monitoring."
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 180.dp)
    ) {
        item {
            Section("Consent") {
                InfoPanel {
                    Text("This app records observable activity and notification contents after consent. It does not keylog, capture typed text, capture passwords, bypass Android security, decrypt HTTPS traffic, read private app files, hide its notification, or provide remote control/remediation.")
                    Spacer(Modifier.height(8.dp))
                    Text("This app records activity and detects interruptions where Android allows. It cannot prevent a person with physical access from disabling Android permissions, force-stopping the app, or powering off the phone.")
                    Spacer(Modifier.height(8.dp))
                    Text("Setup checklist: enable Usage Access, Notification Access, runtime permissions, battery optimization exemption, and confirm the phone OEM has not put Phone Integrity in a restricted or deep-sleep background mode.")
                }
            }
        }
        item {
            Section("Setup") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { context.startActivity(Permissions.usageAccessIntent()) }) { Text("Usage Access") }
                    Button(onClick = { context.startActivity(Permissions.notificationAccessIntent()) }) { Text("Notification Access") }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = {
                        val permissions = buildList {
                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                            add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
                            add(Manifest.permission.READ_PHONE_STATE)
                            add(Manifest.permission.RECORD_AUDIO)
                            // Media library metadata for Data Actions (names, sizes, dates; never contents).
                            if (Build.VERSION.SDK_INT >= 33) {
                                add(Manifest.permission.READ_MEDIA_IMAGES)
                                add(Manifest.permission.READ_MEDIA_VIDEO)
                                add(Manifest.permission.READ_MEDIA_AUDIO)
                            } else {
                                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                            }
                        }
                        permissionsLauncher.launch(permissions.toTypedArray())
                    }) { Text("Runtime Permissions") }
                    Button(onClick = {
                        runCatching { context.startActivity(Permissions.batteryOptimizationIntent(context)) }
                            .recoverCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    }) { Text("Battery Exemption") }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { context.startActivity(Permissions.appDetailsIntent(context)) }) { Text("App Settings") }
                    Button(onClick = { safLauncher.launch(null) }) { Text("Select SAF Folder") }
                }
            }
        }
        item {
            Section("Optional Recording") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Microphone audio recording")
                        Text("Requires explicit opt-in before session start. Chunks are encrypted, hashed, logged, and included in export.")
                    }
                    Switch(
                        checked = audioEnabled,
                        enabled = session?.active != true,
                        onCheckedChange = {
                            audioEnabled = it
                            OptionalRecordingSettings.setAudioEnabled(context, it)
                            status = if (it) {
                                "Audio recording enabled for the next session. Grant Runtime Permissions before starting."
                            } else {
                                "Audio recording disabled for the next session."
                            }
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Screen recording")
                        Text("Requires explicit Android screen-capture consent before session start. Recordings are encrypted, hashed, logged, and included in export.")
                    }
                    Switch(
                        checked = screenEnabled,
                        enabled = session?.active != true,
                        onCheckedChange = {
                            screenEnabled = it
                            screenCaptureResultCode = null
                            screenCaptureData = null
                            OptionalRecordingSettings.setScreenEnabled(context, it)
                            status = if (it) {
                                "Screen recording enabled for the next session. Prepare screen recording consent before starting."
                            } else {
                                "Screen recording disabled for the next session."
                            }
                        }
                    )
                }
                if (screenEnabled && session?.active != true) {
                    Button(onClick = {
                        val managerProjection = context.getSystemService(MediaProjectionManager::class.java)
                        screenCaptureLauncher.launch(managerProjection.createScreenCaptureIntent())
                    }) { Text(if (screenCaptureData == null) "Prepare Screen Recording" else "Refresh Screen Consent") }
                    Text(if (screenCaptureData == null) "Screen recording is not prepared." else "Screen recording consent is ready for the next session.")
                }
                if (session?.active == true) {
                    Text("Optional recording settings are locked while a session is active.")
                }
            }
        }
        item {
            Section("Session") {
                Text("Status: ${if (session?.active == true) "Active" else "Stopped / Not started"}")
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit) },
                    label = { Text(if (pinManager.hasPin()) "PIN" else "Set PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Button(enabled = session?.active != true && pin.length >= 4, onClick = {
                        scope.launch {
                            status = if (screenEnabled && (screenCaptureResultCode == null || screenCaptureData == null)) {
                                "Prepare screen recording consent before starting, or disable screen recording."
                            } else if (manager.startSession(pin, screenCaptureResultCode, screenCaptureData)) {
                                screenCaptureResultCode = null
                                screenCaptureData = null
                                "Session started. Foreground notification title: Scanning Integrity."
                            } else {
                                PinManager.lastFailureText.ifBlank { "Invalid PIN." }
                            }
                            onRefresh()
                        }
                    }) { Text("Start Integrity Session") }
                    Button(enabled = session?.active == true && pin.isNotBlank(), onClick = {
                        scope.launch {
                            status = if (manager.stopSession(pin)) {
                                onReportUnlocked()
                                "Session stopped. Report ready."
                            } else {
                                PinManager.lastFailureText.ifBlank { "Invalid PIN." }
                            }
                            onRefresh()
                        }
                    }) { Text("Compare / Stop") }
                }
                if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            }
        }
        item {
            Section("Report Summary") {
                if (reportUnlocked || session == null) {
                    val metrics = summaryMetrics(session, events)
                    Text("Start: ${metrics.startTimeUtc ?: "Not started"}")
                    Text("End: ${metrics.endTimeUtc ?: if (session?.active == true) "Active" else "Not stopped"}")
                    Text("Session length: ${formatDuration(metrics.sessionLengthMs)}")
                    Text("Total events: ${metrics.totalEvents}")
                    Text("High priority findings: ${metrics.highPriorityFindings.size}")
                    Text("Apps opened: ${metrics.appsOpenedCount}")
                    Text("Apps installed: ${metrics.appsInstalledCount}")
                    Text("Apps removed: ${metrics.appsRemovedCount}")
                    Text("Settings changed: ${metrics.settingsChangedCount}")
                    Text("USB events: ${metrics.usbEventsCount}")
                    Text("Bluetooth pairing changes: ${metrics.bluetoothPairingCount}")
                    Text("Wi-Fi joins: ${metrics.wifiJoinsCount}")
                    Text("Notifications: ${metrics.notificationCount}")
                    Text("Audio chunks: ${metrics.audioChunkCount}")
                    Text("Screen recordings: ${metrics.screenRecordingCount}")
                    Text("Data actions: ${metrics.dataActionsCount}")
                    Text("Distance traveled: ${"%.1f".format(metrics.distanceMeters)} m")
                    Text("Logging interruptions: ${metrics.loggingInterruptionsCount}")
                    metrics.highPriorityFindings.take(4).forEach { Text(it) }
                } else {
                    Text("Report data is locked. Enter the PIN and stop the active session, or open a report tab and unlock with the PIN.")
                }
            }
        }
    }
}

internal data class SummaryMetrics(
    val startTimeUtc: String?,
    val endTimeUtc: String?,
    val sessionLengthMs: Long,
    val totalEvents: Int,
    val highPriorityFindings: List<String>,
    val appsOpenedCount: Int,
    val appsInstalledCount: Int,
    val appsRemovedCount: Int,
    val settingsChangedCount: Int,
    val usbEventsCount: Int,
    val bluetoothPairingCount: Int,
    val wifiJoinsCount: Int,
    val notificationCount: Int,
    val audioChunkCount: Int,
    val screenRecordingCount: Int,
    val dataActionsCount: Int,
    val distanceMeters: Double,
    val loggingInterruptionsCount: Int
)

internal fun summaryMetrics(session: SessionEntity?, events: List<IntegrityEvent>): SummaryMetrics {
    val heartbeatGaps = dev.alsatianconsulting.phoneintegrity.data.repository.HeartbeatAnalyzer.gaps(events)
    val fixes = events.mapNotNull { it.toGpsFixOrNull() }
    val comparison = session?.comparisonJson?.let(::comparisonAppDiffOrNull)
    return SummaryMetrics(
        startTimeUtc = session?.startedAtUtc,
        endTimeUtc = session?.endedAtUtc,
        sessionLengthMs = sessionLengthMs(session),
        totalEvents = events.size,
        highPriorityFindings = ReportSummaryFindings.highPriorityFindings(events, heartbeatGaps),
        appsOpenedCount = events.count { it.eventType == "app_foreground" },
        appsInstalledCount = comparison?.installed?.size ?: ReportCounters.packageInstalledCount(events),
        appsRemovedCount = comparison?.uninstalled?.size ?: ReportCounters.packageRemovedCount(events),
        settingsChangedCount = comparison?.settingsChanges?.size?.takeIf { it > 0 } ?: ReportCounters.settingsChangedCount(events),
        usbEventsCount = events.count { it.category == "Peripheral Actions" && it.eventType.contains("usb") },
        bluetoothPairingCount = events.count { it.eventType == "bluetooth_bond_changed" },
        wifiJoinsCount = events.count { it.eventType == "wifi_joined" },
        notificationCount = events.count { it.category == "Notifications" },
        audioChunkCount = events.count { it.eventType == "audio_chunk_recorded" },
        screenRecordingCount = events.count { it.eventType == "screen_recording_saved" },
        dataActionsCount = events.count { it.category == "Data Actions" },
        distanceMeters = Geo.distanceMeters(fixes),
        loggingInterruptionsCount = heartbeatGaps.size
    )
}

private fun comparisonAppDiffOrNull(comparisonJson: String): AppDiff? =
    runCatching { AppJson.instance.decodeFromString<AppDiff>(comparisonJson) }.getOrNull()

private fun sessionLengthMs(session: SessionEntity?): Long {
    val startedAt = session?.startedAtUtc ?: return 0L
    val endedAt = session.endedAtUtc ?: return 0L
    return runCatching {
        java.time.Duration.between(java.time.Instant.parse(startedAt), java.time.Instant.parse(endedAt)).toMillis()
    }.getOrDefault(0L).coerceAtLeast(0L)
}

@Composable
private fun SensitiveReportScreen(unlocked: Boolean, onUnlocked: () -> Unit, content: @Composable () -> Unit) {
    if (unlocked) {
        content()
    } else {
        ReportUnlockScreen(onUnlocked)
    }
}

@Composable
private fun ReportUnlockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val pinManager = remember { PinManager(context) }
    // No PIN yet (a baseline-only user has never started a session): set one here. There is no
    // session data before a PIN exists, so nothing is exposed by setting it.
    val firstPin = !pinManager.hasPin()
    var pin by remember { mutableStateOf("") }
    var status by remember {
        mutableStateOf(if (firstPin) "Set a PIN of at least 4 digits. It protects reports, baselines and exports, and cannot be recovered." else "Report data requires the PIN.")
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(status)
        OutlinedTextField(
            pin,
            { pin = it.filter(Char::isDigit) },
            label = { Text(if (firstPin) "Set PIN" else "PIN") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth()
        )
        if (firstPin) Button(enabled = pin.length >= 4, onClick = {
            pinManager.setPin(pin)
            onUnlocked()
        }) { Text("Set PIN") } else Button(onClick = {
            if (pinManager.verify(pin)) {
                onUnlocked()
                status = "PIN accepted."
            } else {
                status = PinManager.lastFailureText.ifBlank { "Invalid PIN." }
            }
        }) { Text("Unlock Report") }
    }
}

@Composable
private fun EventList(events: List<IntegrityEvent>, enableFilters: Boolean = false) {
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var expandedEventId by remember { mutableStateOf<Long?>(null) }
    val visibleEvents = filteredTimelineEvents(events, selectedCategory)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (enableFilters) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All") }
                    )
                    timelineCategories(events).forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category) }
                        )
                    }
                }
            }
            item {
                Text("Showing ${visibleEvents.size} of ${events.size} events")
            }
        }
        items(visibleEvents) { event ->
            InfoPanel {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedEventId = if (expandedEventId == event.id) null else event.id
                        }
                ) {
                    Text("${event.timestampUtc}  ${event.category} / ${event.eventType}", color = MaterialTheme.colorScheme.primary)
                    Text("Source: ${event.sourceCollector}  Evidence: ${event.evidence}")
                    if (expandedEventId == event.id) {
                        Text("Elapsed: ${event.elapsedMs} ms")
                        event.confidence?.let { Text("Confidence: ${"%.2f".format(it)}") }
                        Text("Previous hash: ${event.previousHash}")
                        Text("Event hash: ${event.eventHash}")
                        Text(event.payloadJson)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryScreen(category: String, events: List<IntegrityEvent>) {
    EventList(events.filter { it.category == category })
}

@Composable
private fun TamperIntegrityReportScreen(events: List<IntegrityEvent>) {
    val tamperEvents = tamperIntegrityEvents(events)
    val heartbeats = tamperEvents.filter { it.eventType == "heartbeat" }
    val heartbeatGaps = dev.alsatianconsulting.phoneintegrity.data.repository.HeartbeatAnalyzer.gaps(events)
    val serviceAndBootEvents = phoneServiceAndBootEvents(events)
    val collectorHealth = tamperEvents.filter { it.eventType == "collector_health" }
    val latestHealthRows = collectorHealth.lastOrNull()?.collectorHealthRows().orEmpty()
    val collectorProblems = latestHealthRows.filter { it.status != "Active" }
    val permissionConcerns = permissionConcernEvents(events)
    val batteryConcerns = batteryOptimizationConcernEvents(events)
    val latestHeartbeat = heartbeats.lastOrNull()

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Tamper / Integrity Summary") {
                Text("Tamper events: ${tamperEvents.size}")
                Text("Event hash chain: ${hashChainStatus(events)}")
                Text("Heartbeats: ${heartbeats.size}  Gaps: ${heartbeatGaps.size}")
                Text("Collector health samples: ${collectorHealth.size}  Current collector problems: ${collectorProblems.size}")
                Text("Permission concerns: ${permissionConcerns.size}  Battery optimization concerns: ${batteryConcerns.size}")
                Text("Reboot/service evidence: ${serviceAndBootEvents.size}")
            }
        }
        item {
            Section("Heartbeat Status") {
                if (latestHeartbeat == null) {
                    Text("No heartbeat event has been recorded yet.")
                } else {
                    Text("Latest heartbeat: ${latestHeartbeat.timestampUtc}")
                    Text("Battery: ${latestHeartbeat.payloadValue("batteryLevel")}%  Status: ${latestHeartbeat.payloadValue("batteryStatus")}")
                    Text("Standby bucket: ${latestHeartbeat.payloadValue("appStandbyBucket")}  Background restricted: ${latestHeartbeat.payloadValue("backgroundRestricted")}")
                    Text("Active collectors: ${latestHeartbeat.payloadValue("activeCollectors")}")
                }
                if (heartbeatGaps.isEmpty()) {
                    Text("No heartbeat gaps detected.")
                } else {
                    heartbeatGaps.takeLast(8).forEach { gap ->
                        Text("${gap.previousTimestampUtc} -> ${gap.nextTimestampUtc}: ${formatDuration(gap.gapMs)} ${gap.cause} (${gap.evidence})")
                    }
                }
            }
        }
        item {
            Section("Collector Health") {
                if (latestHealthRows.isEmpty()) {
                    Text("No collector-health sample recorded yet.")
                } else {
                    Text("Latest collector-health sample: ${collectorHealth.last().timestampUtc}")
                    Text("Active: ${latestHealthRows.count { it.status == "Active" }}")
                    Text("Permission missing: ${latestHealthRows.count { it.status == "Permission missing" }}")
                    Text("Disabled by system: ${latestHealthRows.count { it.status == "Disabled by system" }}")
                    Text("Failed: ${latestHealthRows.count { it.status == "Failed" }}")
                    collectorProblems.forEach { row ->
                        Text("${row.collector}: ${row.status}")
                        val detail = row.detail.ifBlank { row.lastEventType }
                        if (detail.isNotBlank()) Text(detail)
                    }
                }
            }
        }
        item {
            Section("Permission Changes") {
                if (permissionConcerns.isEmpty()) {
                    Text("No permission-loss concern recorded.")
                } else {
                    permissionConcerns.takeLast(8).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} (${event.evidence})")
                        Text("Usage=${event.payloadValue("usageAccess")} Notifications=${event.payloadValue("notificationAccess")} Location=${event.payloadValue("fineLocation")}/${event.payloadValue("backgroundLocation")}")
                        Text("Bluetooth=${event.payloadValue("bluetoothConnect")} Phone=${event.payloadValue("readPhoneState")} Mic=${event.payloadValue("microphone")}")
                        Text("Standby=${event.payloadValue("appStandbyBucket")} Background restricted=${event.payloadValue("backgroundRestricted")}")
                    }
                }
            }
        }
        item {
            Section("Battery / Background Restrictions") {
                val latestBackgroundState = (heartbeats + collectorHealth).lastOrNull()
                if (latestBackgroundState != null) {
                    Text("Latest standby bucket: ${latestBackgroundState.payloadValue("appStandbyBucket")}")
                    Text("Background restricted: ${latestBackgroundState.payloadValue("backgroundRestricted")}")
                }
                if (batteryConcerns.isEmpty()) {
                    Text("No battery optimization or background restriction concern recorded.")
                } else {
                    batteryConcerns.takeLast(6).forEach { event ->
                        Text("${event.timestampUtc}: batteryOptimizationIgnored=${event.payloadValue("batteryOptimizationIgnored")} standby=${event.payloadValue("appStandbyBucket")} backgroundRestricted=${event.payloadValue("backgroundRestricted")}")
                    }
                }
            }
        }
        item {
            Section("Reboot / Service Restart") {
                if (serviceAndBootEvents.isEmpty()) {
                    Text("No reboot, direct-boot, unlock-resume, or service restart evidence recorded.")
                } else {
                    serviceAndBootEvents.takeLast(12).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} (${event.sourceCollector})")
                        val action = event.payloadValue("action").ifBlank { event.payloadValue("restart") }
                        if (action.isNotBlank()) Text("Action: $action")
                    }
                }
            }
        }
        item {
            Section("Raw Tamper Events") {
                Text("Open Timeline or Evidence for expandable hash-chain and payload details. This tab summarizes tamper and availability findings.")
            }
        }
    }
}

@Composable
private fun PhoneActionsReportScreen(session: SessionEntity?, events: List<IntegrityEvent>) {
    val phoneEvents = events.filter { it.category == "Phone Actions" }
    val permissionEvents = phoneEvents.filter { it.eventType == "permission_state_changed" }
    val screenEvents = phoneEvents.filter { it.eventType in screenEventTypes }
    val powerEvents = phoneEvents.filter { it.eventType == "power_battery_event" }
    val developerEvents = phoneEvents.filter { it.eventType == "developer_options_signal" }
    val settingsEvents = accessibleSettingsEvents(events)
    val serviceAndBootEvents = phoneServiceAndBootEvents(events)
    val comparison = session?.comparisonJson?.let(::comparisonAppDiffOrNull)
    val latestPermission = permissionEvents.lastOrNull()
    val latestPower = powerEvents.lastOrNull()
    val latestDeveloper = developerEvents.lastOrNull()
    val latestSettings = settingsEvents.lastOrNull()

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Phone Activity") {
                Text("Screen events: ${screenEvents.size}")
                Text("Power/battery events: ${powerEvents.size}")
                Text("Permission changes: ${permissionEvents.size}")
                Text("Accessible settings changes: ${settingsEvents.size}")
                Text("Baseline/final permission changes: ${comparison?.permissionChanges?.size ?: 0}")
                Text("Baseline/final settings changes: ${comparison?.settingsChanges?.size ?: 0}")
                Text("Baseline/final battery/background changes: ${comparison?.batteryChanges?.size ?: 0}")
                Text("Developer / ADB signals: ${developerEvents.size}")
                Text("Reboot/service evidence: ${serviceAndBootEvents.size}")
            }
        }
        item {
            Section("Baseline vs Final Permission Diff") {
                val changes = comparison?.permissionChanges.orEmpty()
                if (changes.isEmpty()) {
                    Text("No permission/access differences recorded between baseline and final snapshots.")
                } else {
                    changes.forEach { change ->
                        Text("${change.key}: ${change.baseline} -> ${change.final}")
                    }
                }
            }
        }
        item {
            Section("Baseline vs Final Settings Diff") {
                val changes = comparison?.settingsChanges.orEmpty()
                if (changes.isEmpty()) {
                    Text("No accessible settings differences recorded between baseline and final snapshots.")
                } else {
                    changes.forEach { change ->
                        Text("${change.key}: ${change.baseline} -> ${change.final}")
                    }
                }
            }
        }
        item {
            Section("Baseline vs Final Battery / Background Diff") {
                val changes = comparison?.batteryChanges.orEmpty()
                if (changes.isEmpty()) {
                    Text("No battery or background-state differences recorded between baseline and final snapshots.")
                } else {
                    changes.forEach { change ->
                        Text("${change.key}: ${change.baseline} -> ${change.final}")
                    }
                }
            }
        }
        item {
            Section("Permission State") {
                if (latestPermission == null) {
                    Text("No permission-state changes recorded during this session.")
                } else {
                    Text("Usage Access: ${latestPermission.payloadValue("usageAccess")}  Notification Access: ${latestPermission.payloadValue("notificationAccess")}")
                    Text("Location: fine=${latestPermission.payloadValue("fineLocation")} background=${latestPermission.payloadValue("backgroundLocation")}")
                    Text("Bluetooth: ${latestPermission.payloadValue("bluetoothConnect")}  Phone state: ${latestPermission.payloadValue("readPhoneState")}")
                    Text("Microphone: ${latestPermission.payloadValue("microphone")}  Battery exempt: ${latestPermission.payloadValue("batteryOptimizationIgnored")}")
                    Text("Standby bucket: ${latestPermission.payloadValue("appStandbyBucket")}  Background restricted: ${latestPermission.payloadValue("backgroundRestricted")}")
                    Text("Last change: ${latestPermission.timestampUtc}")
                }
            }
        }
        item {
            Section("Screen / Unlock Signals") {
                if (screenEvents.isEmpty()) {
                    Text("No screen or user-present events recorded.")
                } else {
                    screenEvents.takeLast(8).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} ${event.payloadValue("action")}")
                    }
                }
            }
        }
        item {
            Section("Power / Battery") {
                if (latestPower == null) {
                    Text("No power or battery broadcasts recorded.")
                } else {
                    Text("Latest action: ${latestPower.payloadValue("action")}")
                    Text("Level: ${latestPower.payloadValue("level")}  Status: ${latestPower.payloadValue("status")}  Plugged: ${latestPower.payloadValue("plugged")}")
                    Text("Last sample: ${latestPower.timestampUtc}")
                }
            }
        }
        item {
            Section("Accessible Settings") {
                if (latestSettings == null) {
                    Text("No accessible settings changes observed. Baseline/final snapshots include current accessible settings values.")
                } else {
                    Text("Airplane mode: ${latestSettings.payloadValue("airplaneModeOn")}")
                    Text("Auto time: ${latestSettings.payloadValue("autoTime")}  Auto time zone: ${latestSettings.payloadValue("autoTimeZone")}")
                    Text("Brightness mode: ${latestSettings.payloadValue("screenBrightnessMode")}")
                    Text("Last settings change: ${latestSettings.timestampUtc}")
                }
            }
        }
        item {
            Section("Developer / ADB Evidence") {
                if (latestDeveloper == null) {
                    Text("No Developer Options or ADB state changes observed. Baseline/final snapshots also include these states.")
                } else {
                    Text("Developer Options: ${latestDeveloper.payloadValue("developmentSettingsEnabled")}")
                    Text("ADB enabled: ${latestDeveloper.payloadValue("adbEnabled")}")
                    Text("Last signal: ${latestDeveloper.timestampUtc}")
                }
            }
        }
        item {
            Section("Reboot / Service Evidence") {
                if (serviceAndBootEvents.isEmpty()) {
                    Text("No reboot or service resume evidence recorded.")
                } else {
                    serviceAndBootEvents.takeLast(10).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} (${event.sourceCollector})")
                        val action = event.payloadValue("action").ifBlank { event.payloadValue("restart") }
                        if (action.isNotBlank()) Text("Action: $action")
                    }
                }
            }
        }
    }
}

@Composable
private fun PeripheralReportScreen(events: List<IntegrityEvent>) {
    val peripheralEvents = events.filter { it.category == "Peripheral Actions" }
    val usbEvents = peripheralEvents.filter { it.eventType == "usb_event" }
    val bluetoothEvents = peripheralEvents.filter { it.eventType == "bluetooth_bond_changed" }
    val possibleComputerEvents = possibleComputerConnectionEvents(usbEvents)
    val permissionEvents = events.filter {
        it.eventType == "permission_state_changed" && it.payloadValue("bluetoothConnect").isNotBlank()
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Peripheral Activity") {
                Text("USB events: ${usbEvents.size}")
                Text("Possible computer connection evidence: ${possibleComputerEvents.size}")
                Text("Bluetooth bond changes: ${bluetoothEvents.size}")
                Text("Bluetooth behavior is passive. This app does not actively scan.")
            }
        }
        item {
            Section("USB Timeline") {
                if (usbEvents.isEmpty()) {
                    Text("No USB attach/detach or power events recorded.")
                } else {
                    usbEvents.takeLast(10).forEach { event ->
                        Text("${event.timestampUtc}: ${event.payloadValue("action")}")
                        Text("Device: ${event.payloadValue("device")}")
                        Text("VID/PID: ${event.payloadValue("vendorId")} / ${event.payloadValue("productId")}  Class: ${event.payloadValue("deviceClass")}.${event.payloadValue("deviceSubclass")}")
                        Text("Interfaces: ${event.payloadValue("interfaceCount")}  Possible computer: ${event.payloadValue("possibleComputerConnection")}")
                    }
                }
            }
        }
        item {
            Section("Possible Computer Connection") {
                if (possibleComputerEvents.isEmpty()) {
                    Text("No power-only USB connection evidence recorded.")
                } else {
                    possibleComputerEvents.takeLast(6).forEach { event ->
                        Text("${event.timestampUtc}: ${event.payloadValue("action")}")
                        Text("Evidence is inferred from USB power connection without exposed device metadata.")
                    }
                }
            }
        }
        item {
            Section("Bluetooth Pairing Timeline") {
                if (bluetoothEvents.isEmpty()) {
                    Text("No Bluetooth pair/unpair broadcasts recorded.")
                } else {
                    bluetoothEvents.takeLast(10).forEach { event ->
                        Text("${event.timestampUtc}: ${bondStateLabel(event.payloadValue("bondState"))}")
                        Text("Device: ${event.payloadValue("name")}  Address: ${event.payloadValue("address")}")
                    }
                }
            }
        }
        item {
            Section("Bluetooth Permission") {
                val latest = permissionEvents.lastOrNull()
                if (latest == null) {
                    Text("No Bluetooth permission-state change recorded.")
                } else {
                    Text("Bluetooth connect permission: ${latest.payloadValue("bluetoothConnect")}")
                    Text("Last permission event: ${latest.timestampUtc}")
                }
            }
        }
    }
}

@Composable
private fun DataActionsReportScreen(events: List<IntegrityEvent>) {
    var selectedSource by remember { mutableStateOf<String?>(null) }
    var expandedEventId by remember { mutableStateOf<Long?>(null) }
    val dataEvents = events.filter { it.category == "Data Actions" }
    val visible = filteredDataActionEvents(dataEvents, selectedSource)
    val safEvents = dataEvents.filter { !isUnavailableDataAction(it) && dataActionSource(it) == "SAF" }
    val mediaEvents = dataEvents.filter { !isUnavailableDataAction(it) && dataActionSource(it) == "MediaStore" }
    val unavailable = dataEvents.filter { isUnavailableDataAction(it) }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Data Activity") {
                Text("Created/seen: ${dataEvents.count { it.eventType.endsWith("_created") || it.eventType.endsWith("_seen") }}")
                Text("Modified: ${dataEvents.count { it.eventType.endsWith("_modified") }}")
                Text("Deleted: ${dataEvents.count { it.eventType.endsWith("_deleted") }}")
                Text("SAF events: ${safEvents.size}  MediaStore events: ${mediaEvents.size}")
                Text("Metadata only. File contents are not read unless the file is part of this app's own export.")
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = selectedSource == null, onClick = { selectedSource = null }, label = { Text("All Sources") })
                listOf("SAF", "MediaStore", "Unavailable").forEach { source ->
                    FilterChip(selected = selectedSource == source, onClick = { selectedSource = source }, label = { Text(source) })
                }
            }
        }
        item {
            Section("Unavailable / Setup") {
                if (unavailable.isEmpty()) {
                    Text("No Data Actions setup or availability problems recorded.")
                } else {
                    unavailable.takeLast(6).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} (${event.evidence})")
                        Text(event.payloadValue("reason").ifBlank { event.payloadValue("note").ifBlank { event.payloadJson } })
                    }
                }
            }
        }
        if (dataEvents.isEmpty()) {
            item { InfoPanel { Text("No data-action events recorded. Select a SAF folder in setup to monitor user-approved folder metadata.") } }
        }
        items(visible) { event ->
            InfoPanel {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedEventId = if (expandedEventId == event.id) null else event.id
                        }
                ) {
                    Text("${event.timestampUtc} / ${event.eventType}", color = MaterialTheme.colorScheme.primary)
                    Text("Source: ${dataActionSource(event)}  Contents read: ${event.payloadValue("contentsRead").ifBlank { "false" }}")
                    Text("Name: ${event.payloadValue("displayName")}")
                    Text("URI: ${event.payloadValue("uri")}")
                    if (expandedEventId == event.id) {
                        Text("Root/path: ${event.payloadValue("root")}")
                        Text("MIME: ${event.payloadValue("mimeType")}  Size: ${event.payloadValue("size")}")
                        Text("Last modified: ${event.payloadValue("lastModified")}")
                        Text("Evidence: ${event.evidence}")
                        Text("Previous hash: ${event.previousHash}")
                        Text("Event hash: ${event.eventHash}")
                    }
                }
            }
        }
    }
}

@Composable
private fun AppActionsReportScreen(session: SessionEntity?, events: List<IntegrityEvent>) {
    var expandedPackage by remember { mutableStateOf<String?>(null) }
    val summaries = appActionSummaries(events, session?.comparisonJson?.let(::comparisonAppDiffOrNull))
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("App Activity") {
                Text("Apps opened: ${summaries.count { it.openCount > 0 }}")
                Text("Foreground opens: ${summaries.sumOf { it.openCount }}")
                Text("Installed: ${summaries.count { it.installed }}  Updated: ${summaries.count { it.updated }}  Removed: ${summaries.count { it.removed }}")
                Text("Apps with UID traffic counters: ${summaries.count { it.rxBytes >= 0 || it.txBytes >= 0 }}")
            }
        }
        if (summaries.isEmpty()) {
            item { InfoPanel { Text("No app action events recorded. Usage Access may be missing or no app activity occurred during the session.") } }
        }
        items(summaries) { summary ->
            InfoPanel {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedPackage = if (expandedPackage == summary.packageName) null else summary.packageName
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppPackageIcon(summary.packageName, summary.label.ifBlank { summary.packageName })
                        Column {
                            Text(summary.label.ifBlank { summary.packageName }, color = MaterialTheme.colorScheme.primary)
                            Text(summary.packageName)
                        }
                    }
                    Text("Opens: ${summary.openCount}  Foreground: ${formatDuration(summary.foregroundDurationMs)}  Notifications: ${summary.notificationCount}")
                    Text("Network RX/TX: ${formatTrafficBytes(summary.rxBytes, summary.rxUnavailable)} / ${formatTrafficBytes(summary.txBytes, summary.txUnavailable)}")
                    Text("Installed: ${summary.installed}  Updated: ${summary.updated}  Removed: ${summary.removed}")
                    if (expandedPackage == summary.packageName) {
                        Text("Version: ${summary.versionName.ifBlank { "Unavailable" }} (${summary.versionCode.takeIf { it >= 0 }?.toString() ?: "Unavailable"})")
                        Text("Installer: ${summary.installerSource.ifBlank { "Unavailable" }}")
                        Text("First install: ${summary.firstInstallTime.takeIf { it >= 0 }?.toString() ?: "Unavailable"}")
                        Text("Last update: ${summary.lastUpdateTime.takeIf { it >= 0 }?.toString() ?: "Unavailable"}")
                        if (summary.rxUnavailable || summary.txUnavailable) {
                            Text("Traffic counter availability: Android reported one or more UID counters as Unavailable.")
                        }
                        summary.events.takeLast(8).forEach { event ->
                            Text("${event.timestampUtc} / ${event.eventType} / ${event.sourceCollector}")
                            Text(event.payloadJson)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppPackageIcon(packageName: String, label: String) {
    val context = LocalContext.current
    val bitmap = remember(packageName) {
        runCatching {
            context.packageManager
                .getApplicationIcon(packageName)
                .toBitmap(width = 96, height = 96)
                .asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Icon for $label",
            modifier = Modifier.size(40.dp)
        )
    } else {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(label.firstOrNull()?.uppercaseChar()?.toString() ?: "?")
        }
    }
}

@Composable
private fun NetworkReportScreen(events: List<IntegrityEvent>) {
    val networkEvents = events.filter { it.category == "Network Actions" }
    val latestTraffic = networkEvents.lastOrNull { it.eventType == "traffic_totals" }
    val latestUidTraffic = networkEvents.lastOrNull { it.eventType == "uid_traffic_sample" }
    val latestInterfaceTraffic = networkEvents.lastOrNull { it.eventType == "interface_traffic_sample" }
    val uidTrafficRows = latestUidTraffic?.uidTrafficRows().orEmpty()
    val interfaceTrafficRows = latestInterfaceTraffic?.interfaceTrafficRows().orEmpty()
    val wifiJoins = networkEvents.filter { it.eventType == "wifi_joined" }
    val vpnEvents = networkEvents.filter { it.eventType == "vpn_active" || it.eventType == "vpn_inactive" }
    val cellEvents = networkEvents.filter { it.eventType == "cell_tower_identity" || it.eventType == "cell_tower_unavailable" }
    val connectivity = networkEvents.filter {
        it.eventType == "network_available" ||
            it.eventType == "network_lost" ||
            it.eventType == "network_capabilities"
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Traffic Totals") {
                if (latestTraffic == null) {
                    Text("No traffic total sample recorded yet.")
                } else {
                    Text("Mobile RX/TX: ${latestTraffic.payloadValue("mobileRxBytes")} / ${latestTraffic.payloadValue("mobileTxBytes")} bytes")
                    Text("Device RX/TX: ${latestTraffic.payloadValue("totalRxBytes")} / ${latestTraffic.payloadValue("totalTxBytes")} bytes")
                    Text("Sample: ${latestTraffic.timestampUtc}")
                }
                if (interfaceTrafficRows.isEmpty()) {
                    Text("No active interface counters exposed in the latest sample.")
                } else {
                    Text("Interface traffic:")
                    interfaceTrafficRows.forEach { row ->
                        Text("${row.transport} ${row.interfaceName}: ${formatTrafficBytes(row.rxBytes, row.rxUnavailable)} / ${formatTrafficBytes(row.txBytes, row.txUnavailable)}")
                    }
                }
                if (uidTrafficRows.isEmpty()) {
                    Text("No per-app UID counters exposed in the latest sample.")
                } else {
                    Text("UID traffic apps: ${uidTrafficRows.size}")
                    uidTrafficRows.take(8).forEach { row ->
                        Text("${row.packageName}: ${formatTrafficBytes(row.rxBytes, row.rxUnavailable)} / ${formatTrafficBytes(row.txBytes, row.txUnavailable)}")
                    }
                }
            }
        }
        item {
            Section("Wi-Fi") {
                Text("Joined networks: ${wifiJoins.size}")
                wifiJoins.takeLast(3).forEach { event ->
                    Text("${event.timestampUtc}: ${event.payloadValue("ssid")} ${event.payloadValue("bssid")}")
                    Text("RSSI ${event.payloadValue("rssi")} dBm, link ${event.payloadValue("linkSpeed")} Mbps")
                }
            }
        }
        item {
            Section("VPN") {
                Text("VPN events: ${vpnEvents.size}")
                vpnEvents.takeLast(3).forEach { event ->
                    Text("${event.timestampUtc}: ${event.eventType}")
                    Text("Interfaces: ${event.payloadValue("interfaces")}")
                    Text("Local addresses: ${event.payloadValue("localAddresses")}")
                    Text("DNS: ${event.payloadValue("dnsServers")}")
                }
            }
        }
        item {
            Section("Cell Tower") {
                Text("Cell events: ${cellEvents.size}")
                cellEvents.takeLast(4).forEach { event ->
                    Text("${event.timestampUtc}: ${event.eventType} (${event.evidence})")
                    Text("Radio: ${event.payloadValue("radioType")} registered=${event.payloadValue("registered")} signal=${event.payloadValue("signalDbm")}")
                    Text("MCC/MNC: ${event.payloadValue("mcc")} / ${event.payloadValue("mnc")} TAC/LAC: ${event.payloadValue("tac").ifBlank { event.payloadValue("lac") }}")
                    Text("CI/NCI/PCI: ${event.payloadValue("ci").ifBlank { event.payloadValue("nci") }} / ${event.payloadValue("pci")}")
                }
            }
        }
        item {
            Section("Connectivity Timeline") {
                Text("Connectivity events: ${connectivity.size}")
                connectivity.takeLast(8).forEach { event ->
                    Text("${event.timestampUtc}: ${event.eventType}")
                    Text("Wi-Fi=${event.payloadValue("wifi")} cellular=${event.payloadValue("cellular")} VPN=${event.payloadValue("vpn")} metered=${event.payloadValue("metered")} validated=${event.payloadValue("validated")}")
                    Text("Interface: ${event.payloadValue("interfaceName")} DNS: ${event.payloadValue("dnsServers")}")
                }
            }
        }
    }
}

@Composable
private fun NotificationsReportScreen(events: List<IntegrityEvent>) {
    var selectedState by remember { mutableStateOf<String?>(null) }
    var selectedPackage by remember { mutableStateOf<String?>(null) }
    var expandedEventId by remember { mutableStateOf<Long?>(null) }
    val notificationEvents = events.filter { it.category == "Notifications" }
    val packages = notificationPackages(notificationEvents)
    val visible = filteredNotificationEvents(notificationEvents, selectedState, selectedPackage)

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Notification Feed") {
                Text("Posted: ${notificationEvents.count { it.eventType == "notification_posted" }}")
                Text("Updated: ${notificationEvents.count { it.eventType == "notification_updated" }}")
                Text("Removed: ${notificationEvents.count { it.eventType == "notification_removed" }}")
                Text("Showing ${visible.size} of ${notificationEvents.size} events")
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = selectedState == null, onClick = { selectedState = null }, label = { Text("All States") })
                listOf("notification_posted", "notification_updated", "notification_removed").forEach { state ->
                    FilterChip(selected = selectedState == state, onClick = { selectedState = state }, label = { Text(state.removePrefix("notification_").replaceFirstChar(Char::uppercase)) })
                }
            }
        }
        if (packages.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(selected = selectedPackage == null, onClick = { selectedPackage = null }, label = { Text("All Apps") })
                    packages.forEach { packageName ->
                        FilterChip(selected = selectedPackage == packageName, onClick = { selectedPackage = packageName }, label = { Text(packageName) })
                    }
                }
            }
        }
        if (notificationEvents.isEmpty()) {
            item { InfoPanel { Text("No notification events recorded. Notification Access may be missing or no notifications were posted during the session.") } }
        }
        items(visible) { event ->
            InfoPanel {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedEventId = if (expandedEventId == event.id) null else event.id
                        }
                ) {
                    Text("${event.timestampUtc} / ${event.eventType}", color = MaterialTheme.colorScheme.primary)
                    Text("Package: ${event.payloadValue("packageName")}")
                    Text("Title: ${event.payloadValue("title")}")
                    Text("Text: ${event.payloadValue("text")}")
                    if (expandedEventId == event.id) {
                        Text("Channel: ${event.payloadValue("channelId")}  Importance: ${event.payloadValue("importance")}")
                        Text("Post time: ${event.payloadValue("postTime")}  Key: ${event.payloadValue("key")}")
                        val bigText = event.payloadValue("bigText")
                        val lines = event.payloadValue("lines")
                        if (bigText.isNotBlank()) Text("Big text: $bigText")
                        if (lines.isNotBlank()) Text("Lines:\n$lines")
                        Text("Evidence: ${event.evidence}")
                        Text("Previous hash: ${event.previousHash}")
                        Text("Event hash: ${event.eventHash}")
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioActionsReportScreen(events: List<IntegrityEvent>) {
    var expandedEventId by remember { mutableStateOf<Long?>(null) }
    val audioEvents = events.filter { it.category == "Audio Actions" }
    val chunks = audioEvents.filter { it.eventType == "audio_chunk_recorded" }
    val unavailable = audioEvents.filter { it.evidence == "Unavailable" || it.evidence == "Failed" }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Audio Recording") {
                Text("Recording starts: ${audioEvents.count { it.eventType == "audio_recording_started" }}")
                Text("Encrypted chunks: ${chunks.size}")
                Text("Unavailable or failed states: ${unavailable.size}")
                Text("Audio is optional and only records after explicit opt-in plus microphone permission.")
            }
        }
        item {
            Section("Availability") {
                if (unavailable.isEmpty()) {
                    Text("No audio recording availability problems recorded.")
                } else {
                    unavailable.takeLast(6).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} (${event.evidence})")
                        Text(event.payloadValue("reason").ifBlank { event.payloadValue("message").ifBlank { event.payloadJson } })
                    }
                }
            }
        }
        if (audioEvents.isEmpty()) {
            item { InfoPanel { Text("No audio action events recorded. Enable microphone audio recording before starting a session to capture encrypted audio chunks.") } }
        }
        items(audioEvents) { event ->
            InfoPanel {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedEventId = if (expandedEventId == event.id) null else event.id
                        }
                ) {
                    Text("${event.timestampUtc} / ${event.eventType}", color = MaterialTheme.colorScheme.primary)
                    Text("Evidence: ${event.evidence}  Source: ${event.sourceCollector}")
                    val path = event.payloadValue("relativePath")
                    if (path.isNotBlank()) Text("Encrypted artifact: $path")
                    val duration = event.payloadValue("durationMs")
                    if (duration.isNotBlank()) Text("Duration: ${formatDuration(duration.toLongOrNull() ?: 0L)}")
                    if (expandedEventId == event.id) {
                        Text("Plain size: ${event.payloadValue("plainSizeBytes")}  Encrypted size: ${event.payloadValue("encryptedSizeBytes")}")
                        Text("Plain SHA-256: ${event.payloadValue("plaintextSha256")}")
                        Text("Encrypted SHA-256: ${event.payloadValue("encryptedSha256")}")
                        Text("Previous hash: ${event.previousHash}")
                        Text("Event hash: ${event.eventHash}")
                        Text(event.payloadJson)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenRecordingReportScreen(events: List<IntegrityEvent>) {
    var expandedEventId by remember { mutableStateOf<Long?>(null) }
    val screenEvents = events.filter { it.category == "Screen Recording" }
    val recordings = screenEvents.filter { it.eventType == "screen_recording_saved" }
    val unavailable = screenEvents.filter { it.evidence == "Unavailable" || it.evidence == "Failed" }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Screen Recording") {
                Text("Recording starts: ${screenEvents.count { it.eventType == "screen_recording_started" }}")
                Text("Encrypted recordings: ${recordings.size}")
                Text("Unavailable or failed states: ${unavailable.size}")
                Text("Screen recording is optional and only records after explicit Android screen-capture consent.")
            }
        }
        item {
            Section("Availability") {
                if (unavailable.isEmpty()) {
                    Text("No screen recording availability problems recorded.")
                } else {
                    unavailable.takeLast(6).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} (${event.evidence})")
                        Text(event.payloadValue("reason").ifBlank { event.payloadValue("message").ifBlank { event.payloadJson } })
                    }
                }
            }
        }
        if (screenEvents.isEmpty()) {
            item { InfoPanel { Text("No screen recording events recorded. Enable screen recording and prepare Android screen-capture consent before starting a session.") } }
        }
        items(screenEvents) { event ->
            InfoPanel {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedEventId = if (expandedEventId == event.id) null else event.id
                        }
                ) {
                    Text("${event.timestampUtc} / ${event.eventType}", color = MaterialTheme.colorScheme.primary)
                    Text("Evidence: ${event.evidence}  Source: ${event.sourceCollector}")
                    val path = event.payloadValue("relativePath")
                    if (path.isNotBlank()) Text("Encrypted artifact: $path")
                    val duration = event.payloadValue("durationMs")
                    if (duration.isNotBlank()) Text("Duration: ${formatDuration(duration.toLongOrNull() ?: 0L)}")
                    if (expandedEventId == event.id) {
                        Text("Plain size: ${event.payloadValue("plainSizeBytes")}  Encrypted size: ${event.payloadValue("encryptedSizeBytes")}")
                        Text("Plain SHA-256: ${event.payloadValue("plaintextSha256")}")
                        Text("Encrypted SHA-256: ${event.payloadValue("encryptedSha256")}")
                        Text("Previous hash: ${event.previousHash}")
                        Text("Event hash: ${event.eventHash}")
                        Text(event.payloadJson)
                    }
                }
            }
        }
    }
}

@Composable
private fun MovementReportScreen(events: List<IntegrityEvent>) {
    val movementEvents = events.filter { it.category == "Movement Actions" }
    val gpsEvents = movementEvents.filter { it.eventType == "gps_fix" }
    val fixes = gpsEvents.mapNotNull { it.toGpsFixOrNull() }
    val summary = movementSummary(fixes)
    val unavailable = movementEvents.filter { it.evidence == "Unavailable" || it.eventType.contains("permission") }
    val inferred = movementEvents.filter { it.evidence == "Inferred" || it.eventType.contains("motion") }
    val notable = notableRouteEvents(events)

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Movement Summary") {
                Text("GPS fixes: ${fixes.size}")
                Text("Distance traveled: ${"%.1f".format(summary.distanceMeters)} m")
                Text("Moving time: ${formatDuration(summary.movingTimeMs)}")
                Text("Stationary time: ${formatDuration(summary.stationaryTimeMs)}")
                Text("Approximate/inferred evidence events: ${inferred.size}")
            }
        }
        item {
            Section("GPS Route") {
                if (fixes.isEmpty()) {
                    Text("No GPS fixes recorded. Grant location permission before starting a session to capture route data.")
                } else {
                    Text("First fix: ${fixes.first().timestampUtc}")
                    Text("Last fix: ${fixes.last().timestampUtc}")
                    Text("Average accuracy: ${"%.1f".format(summary.averageAccuracyMeters ?: 0.0)} m")
                    fixes.takeLast(5).forEach { fix ->
                        Text("${fix.timestampUtc}: ${"%.6f".format(fix.latitude)}, ${"%.6f".format(fix.longitude)} accuracy=${fix.accuracyMeters ?: -1f} provider=${fix.provider.orEmpty()}")
                    }
                }
            }
        }
        item {
            Section("Unavailable / Permission") {
                if (unavailable.isEmpty()) {
                    Text("No movement permission or availability problems recorded.")
                } else {
                    unavailable.takeLast(6).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} (${event.evidence})")
                        Text(event.payloadJson)
                    }
                }
            }
        }
        item {
            Section("Motion Sensor Backup") {
                if (inferred.isEmpty()) {
                    Text("No accelerometer/gyro backup evidence recorded.")
                } else {
                    inferred.takeLast(6).forEach { event ->
                        Text("${event.timestampUtc}: ${event.eventType} (${event.evidence})")
                        Text(event.payloadValue("note").ifBlank { event.payloadJson })
                    }
                }
            }
        }
        item {
            Section("Route Event Pins") {
                Text("Notable route events: ${notable.size}")
                notable.takeLast(8).forEach { event ->
                    Text("${event.timestampUtc}: ${event.category} / ${event.eventType}")
                }
            }
        }
    }
}

internal fun timelineCategories(events: List<IntegrityEvent>): List<String> =
    events.map { it.category }.distinct().sorted()

internal fun filteredTimelineEvents(events: List<IntegrityEvent>, category: String?): List<IntegrityEvent> =
    if (category == null) events else events.filter { it.category == category }

private val screenEventTypes = setOf("screen_on", "screen_off", "user_present")

internal fun phoneServiceAndBootEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
    evidenceEvents(events).filter { event ->
        event.category == "Tamper / Integrity" &&
            (
                event.eventType == "service_start" ||
                    event.eventType == "service_stop" ||
                    event.eventType == "service_crash_recovery" ||
                    event.eventType == "service_restart_inferred" ||
                    event.eventType.contains("boot", ignoreCase = true) ||
                    event.eventType.contains("reboot", ignoreCase = true) ||
                    event.eventType == "direct_boot_journal_merged" ||
                    event.eventType == "locked_boot_service_deferred" ||
                    event.eventType == "user_unlocked_resume_requested"
                )
    }.sortedBy { it.elapsedMs }

internal fun tamperIntegrityEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
    events.filter { it.category == "Tamper / Integrity" }.sortedBy { it.elapsedMs }

internal fun hashChainStatus(events: List<IntegrityEvent>): String =
    when {
        events.isEmpty() -> "No events"
        HashChain.verify(events.sortedBy { it.id }) -> "Valid"
        else -> "Invalid"
    }

internal data class CollectorHealthRow(
    val collector: String,
    val status: String,
    val lastSuccessfulEventUtc: String,
    val lastEventType: String,
    val detail: String
)

internal fun IntegrityEvent.collectorHealthRows(): List<CollectorHealthRow> =
    (payloadJsonObject()["collectors"] as? JsonArray).orEmpty().mapNotNull { element ->
        val row = element as? JsonObject ?: return@mapNotNull null
        CollectorHealthRow(
            collector = row["collector"]?.displayValue().orEmpty(),
            status = row["status"]?.displayValue().orEmpty(),
            lastSuccessfulEventUtc = row["lastSuccessfulEventUtc"]?.displayValue().orEmpty(),
            lastEventType = row["lastEventType"]?.displayValue().orEmpty(),
            detail = row["detail"]?.displayValue().orEmpty()
        )
    }

internal fun permissionConcernEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
    events.filter { event ->
        AccessLosses.lostAccess(event).isNotEmpty()
    }.sortedBy { it.elapsedMs }

internal fun batteryOptimizationConcernEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
    events.filter { event ->
        event.eventType in setOf("permission_state_changed", "heartbeat", "collector_health") &&
            (
                event.payloadValue("batteryOptimizationIgnored") == "false" ||
                    event.payloadValue("backgroundRestricted") == "true" ||
                    event.payloadValue("appStandbyBucket") == "Restricted" ||
                    event.payloadValue("appStandbyBucket") == "Rare"
                )
    }.sortedBy { it.elapsedMs }

internal fun accessibleSettingsEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
    events.filter { event ->
        event.category == "Phone Actions" &&
            event.eventType in setOf("settings_state_changed", "developer_options_signal")
    }.sortedBy { it.elapsedMs }

internal fun possibleComputerConnectionEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
    events.filter { event ->
        event.category == "Peripheral Actions" &&
            event.eventType == "usb_event" &&
            (
                event.payloadValue("possibleComputerConnection") == "true" ||
                    (
                        event.payloadValue("action") == "android.intent.action.ACTION_POWER_CONNECTED" &&
                            event.payloadValue("device").isBlank()
                        )
                )
    }

internal fun bondStateLabel(value: String): String =
    when (value.toIntOrNull()) {
        10 -> "Unpaired"
        11 -> "Pairing"
        12 -> "Paired"
        else -> "Unknown bond state ($value)"
    }

internal fun dataActionSource(event: IntegrityEvent): String =
    event.payloadValue("source").ifBlank {
        when {
            event.eventType.startsWith("saf_") -> "SAF"
            event.eventType.startsWith("media") -> "MediaStore"
            event.evidence == "Unavailable" -> "Unavailable"
            else -> "Unknown"
        }
    }

internal fun filteredDataActionEvents(events: List<IntegrityEvent>, source: String?): List<IntegrityEvent> =
    events.filter { event ->
        if (event.category != "Data Actions") return@filter false
        val unavailable = isUnavailableDataAction(event)
        when (source) {
            null -> true
            "Unavailable" -> unavailable
            else -> !unavailable && dataActionSource(event) == source
        }
    }.sortedBy { it.elapsedMs }

internal fun isUnavailableDataAction(event: IntegrityEvent): Boolean =
    event.evidence == "Unavailable" ||
        event.eventType.contains("unavailable") ||
        event.eventType == "saf_folder_not_selected"

internal fun notificationPackages(events: List<IntegrityEvent>): List<String> =
    events.map { it.payloadValue("packageName") }.filter { it.isNotBlank() }.distinct().sorted()

internal fun filteredNotificationEvents(
    events: List<IntegrityEvent>,
    eventType: String?,
    packageName: String?
): List<IntegrityEvent> =
    events.filter { event ->
        event.category == "Notifications" &&
            (eventType == null || event.eventType == eventType) &&
            (packageName == null || event.payloadValue("packageName") == packageName)
    }

data class MovementSummary(
    val distanceMeters: Double,
    val movingTimeMs: Long,
    val stationaryTimeMs: Long,
    val averageAccuracyMeters: Double?
)

internal fun movementSummary(fixes: List<GpsFix>): MovementSummary {
    val distance = Geo.distanceMeters(fixes)
    var movingTime = 0L
    var stationaryTime = 0L
    fixes.zipWithNext().forEach { (first, second) ->
        val delta = timestampDeltaMs(first.timestampUtc, second.timestampUtc)
        val segment = Geo.distanceMeters(listOf(first, second))
        if (segment >= movementThresholdMeters(first, second)) {
            movingTime += delta
        } else {
            stationaryTime += delta
        }
    }
    val accuracies = fixes.mapNotNull { it.accuracyMeters?.toDouble() }.filter { it >= 0.0 }
    return MovementSummary(
        distanceMeters = distance,
        movingTimeMs = movingTime,
        stationaryTimeMs = stationaryTime,
        averageAccuracyMeters = accuracies.takeIf { it.isNotEmpty() }?.average()
    )
}

internal fun IntegrityEvent.toGpsFixOrNull(): GpsFix? {
    if (eventType != "gps_fix") return null
    val latitude = payloadValue("latitude").toDoubleOrNull() ?: return null
    val longitude = payloadValue("longitude").toDoubleOrNull() ?: return null
    return GpsFix(
        timestampUtc = timestampUtc,
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = payloadValue("accuracyMeters").toFloatOrNull(),
        provider = payloadValue("provider").ifBlank { null }
    )
}

private fun movementThresholdMeters(first: GpsFix, second: GpsFix): Double {
    val firstAccuracy = first.accuracyMeters?.toDouble()?.takeIf { it >= 0.0 } ?: 10.0
    val secondAccuracy = second.accuracyMeters?.toDouble()?.takeIf { it >= 0.0 } ?: 10.0
    return maxOf(10.0, minOf(50.0, (firstAccuracy + secondAccuracy) / 2.0))
}

private fun timestampDeltaMs(first: String, second: String): Long =
    runCatching { java.time.Duration.between(java.time.Instant.parse(first), java.time.Instant.parse(second)).toMillis() }
        .getOrDefault(0L)
        .coerceAtLeast(0L)

internal fun IntegrityEvent.payloadValue(key: String): String =
    payloadJsonObject()[key]?.displayValue().orEmpty()

private fun IntegrityEvent.payloadJsonObject(): JsonObject =
    runCatching { dev.alsatianconsulting.phoneintegrity.util.AppJson.instance.parseToJsonElement(payloadJson).jsonObject }
        .getOrDefault(JsonObject(emptyMap()))

private fun JsonElement.displayValue(): String =
    when (this) {
        is JsonPrimitive -> booleanOrNull?.toString() ?: contentOrNull.orEmpty()
        else -> toString()
    }

data class AppActionSummary(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val installerSource: String,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val openCount: Int,
    val foregroundDurationMs: Long,
    val notificationCount: Int,
    val rxBytes: Long,
    val txBytes: Long,
    val rxUnavailable: Boolean,
    val txUnavailable: Boolean,
    val installed: Boolean,
    val updated: Boolean,
    val removed: Boolean,
    val events: List<IntegrityEvent>
)

internal fun appActionSummaries(events: List<IntegrityEvent>, comparison: AppDiff? = null): List<AppActionSummary> {
    val appEvents = events.filter { it.category == "App Actions" }
    val trafficRowsByPackage = latestUidTrafficRows(events).associateBy { it.packageName }
    val notificationCounts = events
        .filter { it.category == "Notifications" }
        .groupingBy { it.payloadValue("packageName") }
        .eachCount()
    val comparisonSnapshots = comparison?.snapshotByPackage().orEmpty()
    val packages = (appEvents.map { it.payloadValue("packageName") } + notificationCounts.keys + trafficRowsByPackage.keys + comparisonSnapshots.keys)
        .filter { it.isNotBlank() }
        .distinct()
    return packages.map { packageName ->
        val packageEvents = appEvents.filter { it.payloadValue("packageName") == packageName }
        val traffic = trafficRowsByPackage[packageName]
        val comparisonSnapshot = comparisonSnapshots[packageName]
        val metadataEvents = packageEvents.filter {
            it.payloadValue("appLabel").isNotBlank() ||
                it.payloadValue("versionCode").toLongOrNull()?.let { version -> version >= 0L } == true
        }
        AppActionSummary(
            packageName = packageName,
            label = metadataEvents.latestPayloadValue("appLabel").ifBlank { comparisonSnapshot?.label.orEmpty() },
            versionName = metadataEvents.latestPayloadValue("versionName").ifBlank { comparisonSnapshot?.versionName.orEmpty() },
            versionCode = metadataEvents.latestPayloadValue("versionCode").toLongOrNull() ?: comparisonSnapshot?.versionCode ?: -1L,
            installerSource = metadataEvents.latestPayloadValue("installerSource").ifBlank { comparisonSnapshot?.installerSource.orEmpty() },
            firstInstallTime = metadataEvents.latestPayloadValue("firstInstallTime").toLongOrNull() ?: comparisonSnapshot?.firstInstallTime ?: -1L,
            lastUpdateTime = metadataEvents.latestPayloadValue("lastUpdateTime").toLongOrNull() ?: comparisonSnapshot?.lastUpdateTime ?: -1L,
            openCount = packageEvents.count { it.eventType == "app_foreground" },
            foregroundDurationMs = foregroundDuration(packageEvents),
            notificationCount = notificationCounts[packageName] ?: 0,
            rxBytes = traffic?.rxBytes ?: -1L,
            txBytes = traffic?.txBytes ?: -1L,
            rxUnavailable = traffic?.rxUnavailable ?: false,
            txUnavailable = traffic?.txUnavailable ?: false,
            installed = packageEvents.any { it.eventType == "package_added" } || comparison?.installed?.any { it.packageName == packageName } == true,
            updated = packageEvents.any { it.eventType == "package_updated" } || comparison?.updated?.any { it.packageName == packageName } == true,
            removed = packageEvents.any { it.eventType == "package_removed" } || comparison?.uninstalled?.any { it.packageName == packageName } == true,
            events = packageEvents.sortedBy { it.elapsedMs }
        )
    }.sortedWith(
        compareByDescending<AppActionSummary> { it.openCount }
            .thenByDescending { it.foregroundDurationMs }
            .thenBy { it.packageName }
    )
}

private fun AppDiff.snapshotByPackage(): Map<String, AppSnapshot> =
    (installed + updated + uninstalled).associateBy { it.packageName }

private fun List<IntegrityEvent>.latestPayloadValue(key: String): String =
    sortedBy { it.elapsedMs }
        .asReversed()
        .firstNotNullOfOrNull { event -> event.payloadValue(key).takeIf { it.isNotBlank() } }
        .orEmpty()

internal data class UidTrafficRow(
    val packageName: String,
    val uid: Int,
    val rxBytes: Long,
    val txBytes: Long,
    val rxUnavailable: Boolean,
    val txUnavailable: Boolean
)

internal data class InterfaceTrafficRow(
    val network: String,
    val interfaceName: String,
    val transport: String,
    val rxBytes: Long,
    val txBytes: Long,
    val rxUnavailable: Boolean,
    val txUnavailable: Boolean
)

internal fun latestUidTrafficRows(events: List<IntegrityEvent>): List<UidTrafficRow> =
    events
        .filter { it.category == "Network Actions" && it.eventType == "uid_traffic_sample" }
        .maxByOrNull { it.elapsedMs }
        ?.uidTrafficRows()
        .orEmpty()

internal fun IntegrityEvent.uidTrafficRows(): List<UidTrafficRow> =
    (payloadJsonObject()["apps"] as? JsonArray).orEmpty().mapNotNull { element ->
        val row = element as? JsonObject ?: return@mapNotNull null
        val packageName = row["packageName"]?.displayValue().orEmpty()
        if (packageName.isBlank()) return@mapNotNull null
        val rx = trafficBytesValue(row["rxBytes"])
        val tx = trafficBytesValue(row["txBytes"])
        UidTrafficRow(
            packageName = packageName,
            uid = row["uid"]?.displayValue()?.toIntOrNull() ?: -1,
            rxBytes = rx.bytes,
            txBytes = tx.bytes,
            rxUnavailable = rx.unavailable,
            txUnavailable = tx.unavailable
        )
    }

internal fun IntegrityEvent.interfaceTrafficRows(): List<InterfaceTrafficRow> =
    (payloadJsonObject()["interfaces"] as? JsonArray).orEmpty().mapNotNull { element ->
        val row = element as? JsonObject ?: return@mapNotNull null
        val interfaceName = row["interfaceName"]?.displayValue().orEmpty()
        if (interfaceName.isBlank()) return@mapNotNull null
        val rx = trafficBytesValue(row["rxBytes"])
        val tx = trafficBytesValue(row["txBytes"])
        InterfaceTrafficRow(
            network = row["network"]?.displayValue().orEmpty(),
            interfaceName = interfaceName,
            transport = row["transport"]?.displayValue().orEmpty().ifBlank { "unknown" },
            rxBytes = rx.bytes,
            txBytes = tx.bytes,
            rxUnavailable = rx.unavailable,
            txUnavailable = tx.unavailable
        )
    }

internal data class TrafficBytesValue(
    val bytes: Long,
    val unavailable: Boolean
)

internal fun trafficBytesValue(element: JsonElement?): TrafficBytesValue {
    val value = element?.displayValue().orEmpty()
    return TrafficBytesValue(
        bytes = value.toLongOrNull() ?: -1L,
        unavailable = value.equals("Unavailable", ignoreCase = true)
    )
}

internal fun foregroundDuration(events: List<IntegrityEvent>): Long {
    var currentStart: Long? = null
    var total = 0L
    events.sortedBy { it.elapsedMs }.forEach { event ->
        when (event.eventType) {
            "app_foreground" -> currentStart = event.elapsedMs
            "app_background" -> {
                val start = currentStart
                if (start != null && event.elapsedMs >= start) total += event.elapsedMs - start
                currentStart = null
            }
        }
    }
    return total
}

private fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val minutes = seconds / 60
    val remainingSeconds = seconds % 60
    return if (minutes > 0) "${minutes}m ${remainingSeconds}s" else "${remainingSeconds}s"
}

private fun formatBytes(bytes: Long): String =
    if (bytes < 0) {
        "Unavailable"
    } else if (bytes >= 1_048_576L) {
        "${"%.1f".format(bytes / 1_048_576.0)} MB"
    } else if (bytes >= 1024L) {
        "${"%.1f".format(bytes / 1024.0)} KB"
    } else {
        "$bytes B"
    }

internal fun formatTrafficBytes(bytes: Long, unavailable: Boolean): String =
    if (unavailable) "Unavailable" else formatBytes(bytes)

@Composable
private fun EvidenceScreen(events: List<IntegrityEvent>) {
    var selectedBucket by remember { mutableStateOf<String?>(null) }
    var expandedEventId by remember { mutableStateOf<Long?>(null) }
    val buckets = evidenceBuckets(events)
    val visibleBuckets = buckets.filter { selectedBucket == null || it.label == selectedBucket }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Section("Evidence Findings") {
                Text("High confidence: ${buckets.first { it.label == "High Confidence" }.events.size}")
                Text("Medium confidence: ${buckets.first { it.label == "Medium Confidence" }.events.size}")
                Text("Informational: ${buckets.first { it.label == "Informational" }.events.size}")
                Text("Unavailable / permission missing: ${buckets.first { it.label == "Unavailable / Permission Missing" }.events.size}")
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = selectedBucket == null, onClick = { selectedBucket = null }, label = { Text("All") })
                buckets.forEach { bucket ->
                    FilterChip(
                        selected = selectedBucket == bucket.label,
                        onClick = { selectedBucket = bucket.label },
                        label = { Text(bucket.label) }
                    )
                }
            }
        }
        visibleBuckets.forEach { bucket ->
            item {
                Section(bucket.label) {
                    Text("${bucket.events.size} findings")
                    Text(bucket.description)
                }
            }
            if (bucket.events.isEmpty()) {
                item { InfoPanel { Text("No ${bucket.label.lowercase()} findings recorded.") } }
            } else {
                items(bucket.events) { event ->
                    InfoPanel {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedEventId = if (expandedEventId == event.id) null else event.id
                                }
                        ) {
                            Text("${event.timestampUtc} / ${event.category}", color = MaterialTheme.colorScheme.primary)
                            Text("${event.eventType}  Source: ${event.sourceCollector}")
                            Text("Evidence: ${event.evidence}${event.confidence?.let { "  Confidence: ${"%.2f".format(it)}" } ?: ""}")
                            if (expandedEventId == event.id) {
                                Text("Elapsed: ${event.elapsedMs} ms")
                                Text("Previous hash: ${event.previousHash}")
                                Text("Event hash: ${event.eventHash}")
                                Text(event.payloadJson)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal data class EvidenceBucket(
    val label: String,
    val description: String,
    val events: List<IntegrityEvent>
)

internal fun evidenceBuckets(events: List<IntegrityEvent>): List<EvidenceBucket> {
    val grouped = evidenceEvents(events)
        .sortedBy { it.elapsedMs }
        .groupBy { evidenceBucketLabel(it) }
    return evidenceBucketOrder.map { (label, description) ->
        EvidenceBucket(label, description, grouped[label].orEmpty())
    }
}

internal fun evidenceEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
    events + ReportEvidenceDeriver.derivedTamperEvents(events)

internal fun evidenceBucketLabel(event: IntegrityEvent): String =
    when {
        isUnavailableOrPermissionMissing(event) -> "Unavailable / Permission Missing"
        event.confidence != null && event.confidence < 0.8 -> "Medium Confidence"
        event.evidence == "Inferred" -> "Medium Confidence"
        highConfidenceEventTypes.any { event.eventType.contains(it) } -> "High Confidence"
        event.evidence == "Observed" -> "Informational"
        else -> "Informational"
    }

internal fun isUnavailableOrPermissionMissing(event: IntegrityEvent): Boolean =
    event.evidence == "Unavailable" ||
        event.eventType.contains("permission_missing") ||
        event.eventType.contains("permission_revoked") ||
        event.eventType.contains("access_disabled") ||
        event.eventType.contains("unavailable")

private val evidenceBucketOrder = listOf(
    "High Confidence" to "Directly observed or cryptographically logged findings that usually deserve first review.",
    "Medium Confidence" to "Inferred findings, lower-confidence signals, and state-mismatch evidence.",
    "Informational" to "Routine observed events that provide context for the timeline.",
    "Unavailable / Permission Missing" to "Signals Android did not expose, or collectors that could not run because access was missing."
)

private val highConfidenceEventTypes = listOf(
    "heartbeat_gap",
    "logging_interruption",
    "service_stop",
    "service_start",
    "boot_resume",
    "direct_boot",
    "settings_changed",
    "package_added",
    "package_removed",
    "package_updated",
    "usb_event",
    "bluetooth_bond_changed"
)

@Composable
private fun PlaceholderScreen(text: String) {
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        InfoPanel { Text(text) }
    }
}

@Composable
private fun RouteScreen(app: PhoneIntegrityApp, session: SessionEntity?, events: List<IntegrityEvent>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fixes by remember { mutableStateOf<List<GpsFix>>(emptyList()) }
    var mapScale by remember { mutableStateOf(1f) }
    var mapPan by remember { mutableStateOf(Offset.Zero) }
    var routeExportPin by remember { mutableStateOf("") }
    val routeExportPassword = rememberExportPasswordState()
    var routeExportStatus by remember { mutableStateOf("") }
    LaunchedEffect(session?.id) {
        fixes = session?.let { app.repository.gpsFixes(it.id) } ?: emptyList()
    }
    LaunchedEffect(fixes.size) {
        mapScale = 1f
        mapPan = Offset.Zero
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("GPS fixes: ${fixes.size}")
        Text("Distance: ${"%.1f".format(Geo.distanceMeters(fixes))} m")
        Section("KML Export") {
            Text("Export creates the encrypted, signed ZIP and includes route.kml plus gps_fixes.csv.")
            OutlinedTextField(
                routeExportPin,
                { routeExportPin = it.filter(Char::isDigit) },
                label = { Text("PIN") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth()
            )
            ExportPasswordOption(routeExportPassword)
            Button(enabled = session != null && !session.active, onClick = {
                scope.launch {
                    val currentSession = session
                    val password = routeExportPassword.choose(routeExportPin)
                    routeExportStatus = if (password.isFailure) {
                        password.exceptionOrNull()?.message ?: "Check the export passphrase."
                    } else if (currentSession != null && PinManager(context).verify(routeExportPin)) {
                        val file = ExportManager(context, app.repository).export(currentSession, password.getOrThrow())
                        routeExportPassword.clear()
                        "Exported encrypted ZIP with route.kml: ${file.absolutePath}"
                    } else {
                        PinManager.lastFailureText.ifBlank { "PIN required to export route KML." }
                    }
                }
            }) { Text("Export KML ZIP") }
            if (routeExportStatus.isNotBlank()) Text(routeExportStatus, color = MaterialTheme.colorScheme.primary)
        }
        InfoPanel {
            if (fixes.size < 2) {
                Text("No route polyline is available yet. Grant location permission before starting a session to capture GPS fixes. Exports still include route.kml and gps_fixes.csv.")
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { mapScale = (mapScale * 1.25f).coerceAtMost(8f) }) { Text("Zoom In") }
                    Button(onClick = { mapScale = (mapScale / 1.25f).coerceAtLeast(1f) }) { Text("Zoom Out") }
                    Button(onClick = {
                        mapScale = 1f
                        mapPan = Offset.Zero
                    }) { Text("Reset") }
                }
                Text("Zoom: ${"%.1f".format(mapScale)}x")
                Box(Modifier.fillMaxWidth().height(420.dp)) {
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(fixes) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    mapScale = (mapScale * zoom).coerceIn(1f, 8f)
                                    mapPan += pan
                                }
                            }
                    ) {
                        val bounds = routeBounds(fixes) ?: return@Canvas
                        val padding = 32f
                        fun point(fix: GpsFix): Offset {
                            val x = padding + ((fix.longitude - bounds.minLon) / bounds.lonSpan).toFloat() * (size.width - padding * 2)
                            val y = padding + (1f - ((fix.latitude - bounds.minLat) / bounds.latSpan).toFloat()) * (size.height - padding * 2)
                            val center = Offset(size.width / 2f, size.height / 2f)
                            return (Offset(x, y) - center) * mapScale + center + mapPan
                        }
                        fixes.zipWithNext().forEach { (first, second) ->
                            drawLine(
                                color = IntegrityOrange,
                                start = point(first),
                                end = point(second),
                                strokeWidth = 7f,
                                cap = StrokeCap.Round
                            )
                        }
                        drawCircle(color = androidx.compose.ui.graphics.Color(0xFF5CC8FF), radius = 14f, center = point(fixes.first()))
                        drawCircle(color = androidx.compose.ui.graphics.Color(0xFFFF6B6B), radius = 14f, center = point(fixes.last()))
                        val notable = notableRouteEvents(events)
                        notable.forEach { event ->
                            val index = routeEventFixIndex(event, events, fixes)
                            drawCircle(
                                color = androidx.compose.ui.graphics.Color(0xFFFFD166),
                                radius = 9f,
                                center = point(fixes[index]),
                                style = Stroke(width = 3f)
                            )
                        }
                    }
                }
                Text("Blue marker: start. Red marker: end. Yellow rings: notable event pins by elapsed session time. Export / Delete includes the full KML route.")
                val notable = notableRouteEvents(events)
                Section("Event Pins") {
                    if (notable.isEmpty()) {
                        Text("No notable route events recorded.")
                    } else {
                        notable.take(12).forEach { event ->
                            val fix = fixes[routeEventFixIndex(event, events, fixes)]
                            Text("${event.timestampUtc}: ${event.eventType}")
                            Text("Approximate route position: ${"%.5f".format(fix.latitude)}, ${"%.5f".format(fix.longitude)}")
                        }
                    }
                }
            }
        }
    }
}

internal data class RouteBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    val latSpan: Double = (maxLat - minLat).takeIf { it != 0.0 } ?: 0.00001
    val lonSpan: Double = (maxLon - minLon).takeIf { it != 0.0 } ?: 0.00001
}

internal fun routeBounds(fixes: List<GpsFix>): RouteBounds? =
    fixes.takeIf { it.isNotEmpty() }?.let {
        RouteBounds(
            minLat = it.minOf { fix -> fix.latitude },
            maxLat = it.maxOf { fix -> fix.latitude },
            minLon = it.minOf { fix -> fix.longitude },
            maxLon = it.maxOf { fix -> fix.longitude }
        )
    }

internal fun routeEventFixIndex(event: IntegrityEvent, events: List<IntegrityEvent>, fixes: List<GpsFix>): Int {
    if (fixes.isEmpty()) return 0
    val maxElapsed = events.maxOfOrNull { it.elapsedMs }?.coerceAtLeast(1L) ?: event.elapsedMs.coerceAtLeast(1L)
    val ratio = (event.elapsedMs.toFloat() / maxElapsed).coerceIn(0f, 1f)
    return (ratio * fixes.lastIndex).toInt().coerceIn(0, fixes.lastIndex)
}

internal fun notableRouteEvents(events: List<IntegrityEvent>): List<IntegrityEvent> {
    return RouteEventPinSelector.notableEvents(events)
}

@Composable
private fun ExportDeleteScreen(app: PhoneIntegrityApp, session: SessionEntity?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { SessionManager(context) }
    var pin by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val exportPassword = rememberExportPasswordState()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Exports are AES-encrypted (with the PIN, or a separate export passphrase if you choose one) and signed with a manifest signature.")
        Text("Store the ZIP and its password separately. Already exported copies cannot be deleted by this app.")
        OutlinedTextField(pin, { pin = it.filter(Char::isDigit) }, label = { Text("PIN") }, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
        ExportPasswordOption(exportPassword)
        Button(enabled = session != null && session.active.not(), onClick = {
            scope.launch {
                val password = exportPassword.choose(pin)
                if (password.isFailure) { status = password.exceptionOrNull()?.message ?: "Check the export passphrase."; return@launch }
                val verified = PinManager(context).verify(pin)
                status = if (verified && session != null) {
                    val file = ExportManager(context, app.repository).export(session, password.getOrThrow())
                    exportPassword.clear()
                    "Exported: ${file.absolutePath}"
                } else PinManager.lastFailureText.ifBlank { "PIN required to export data." }
            }
        }) { Text("Export Data") }
        Button(enabled = session != null && session.active.not(), onClick = {
            scope.launch {
                status = if (manager.deleteLatest(pin)) "Local session data deleted and crypto-erased."
                    else PinManager.lastFailureText.ifBlank { "Stop the active session before deleting its data." }
            }
        }) { Text("Delete Session Data") }
        // Reset needs no PIN (it is the forgotten-PIN way out) but it destroys
        // every session and baseline, so it needs a typed confirmation.
        var resetConfirm by remember { mutableStateOf("") }
        OutlinedTextField(resetConfirm, { resetConfirm = it.trim() }, label = { Text("Type RESET to erase everything") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(enabled = resetConfirm == "RESET", onClick = {
            scope.launch {
                manager.resetAppForForgottenPin()
                resetConfirm = ""
                status = "App reset / crypto-erase complete. Local sessions, event rows, GPS rows, session keys, baselines, and PIN metadata were destroyed. Existing encrypted session data is unrecoverable."
            }
        }) { Text("Reset App") }
        Text(status)
    }
}

@Composable
private fun AboutScreen() {
    var updateStatus by remember { mutableStateOf("Update checks require the production GitHub repository in OWNER/REPO format. This sideload build does not auto-download or auto-install updates.") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Phone Integrity", style = MaterialTheme.typography.headlineSmall)
        Text("Version ${BuildConfig.VERSION_NAME}")
        Text("(c) Alsatian Consulting, LLC 2026")
        HorizontalDivider()
        Text("GitHub:\nhttps://github.com/AlsatianConsulting")
        Text("Website:\nhttps://www.alsatian.consulting")
        Button(onClick = {
            scope.launch {
                updateStatus = "Checking for updates..."
                updateStatus = UpdateChecker.check(
                    configuredRepo = BuildConfig.PRODUCTION_GITHUB_REPOSITORY,
                    currentVersion = BuildConfig.VERSION_NAME
                ).message
            }
        }) { Text("Check for Updates") }
        Text(updateStatus)
    }
}
