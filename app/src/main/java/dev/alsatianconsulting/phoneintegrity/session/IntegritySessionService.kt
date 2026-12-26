package dev.alsatianconsulting.phoneintegrity.session

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.UserManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.alsatianconsulting.phoneintegrity.PhoneIntegrityApp
import dev.alsatianconsulting.phoneintegrity.R
import dev.alsatianconsulting.phoneintegrity.collectors.AudioRecorderCollector
import dev.alsatianconsulting.phoneintegrity.collectors.BluetoothBondCollector
import dev.alsatianconsulting.phoneintegrity.collectors.Collector
import dev.alsatianconsulting.phoneintegrity.collectors.DataActionsCollector
import dev.alsatianconsulting.phoneintegrity.collectors.LocationCollector
import dev.alsatianconsulting.phoneintegrity.collectors.MotionSensorCollector
import dev.alsatianconsulting.phoneintegrity.collectors.NetworkCollector
import dev.alsatianconsulting.phoneintegrity.collectors.OptionalRecordingSettings
import dev.alsatianconsulting.phoneintegrity.collectors.PackageCollector
import dev.alsatianconsulting.phoneintegrity.collectors.PowerBatteryCollector
import dev.alsatianconsulting.phoneintegrity.collectors.ScreenRecorderCollector
import dev.alsatianconsulting.phoneintegrity.collectors.ScreenStateCollector
import dev.alsatianconsulting.phoneintegrity.collectors.SettingsCollector
import dev.alsatianconsulting.phoneintegrity.collectors.TelephonyCollector
import dev.alsatianconsulting.phoneintegrity.collectors.TrafficStatsCollector
import dev.alsatianconsulting.phoneintegrity.collectors.UsageCollector
import dev.alsatianconsulting.phoneintegrity.collectors.UsbCollector
import dev.alsatianconsulting.phoneintegrity.collectors.VpnStateCollector
import dev.alsatianconsulting.phoneintegrity.collectors.WifiStateCollector
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class IntegritySessionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var heartbeatJob: Job? = null
    private var collectorHealthJob: Job? = null
    private val collectors = mutableListOf<Collector>()
    private var screenCaptureResultCode: Int? = null
    private var screenCaptureData: Intent? = null
    private var heldKinds: Set<ForegroundTypePolicy.Kind> = emptySet()
    private var audioCollector: AudioRecorderCollector? = null
    private val startMutex = kotlinx.coroutines.sync.Mutex()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.hasExtra(EXTRA_SCREEN_CAPTURE_RESULT_CODE) == true) {
            screenCaptureResultCode = intent.getIntExtra(EXTRA_SCREEN_CAPTURE_RESULT_CODE, 0)
            screenCaptureData = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(EXTRA_SCREEN_CAPTURE_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_SCREEN_CAPTURE_DATA)
            }
        }
        val backgroundStart = ForegroundTypePolicy.isBackgroundStart(intent?.action)
        // At a locked (direct-boot) start the user's credential-encrypted prefs are not readable, so
        // enterForeground must not touch them. Resolve unlock state once and thread it through.
        val unlocked = isUserUnlocked()
        if (!enterForeground(backgroundStart, intent?.action, unlocked)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_FOREGROUND_RESUME && collectors.isNotEmpty()) {
            resumeMicrophoneIfAllowed()
            return START_STICKY
        }
        if (!unlocked) {
            DirectBootJournal.append(applicationContext, "locked_boot_service_deferred", intent?.action)
            return START_STICKY
        }
        val repository = (application as PhoneIntegrityApp).repository
        // Starts arrive in bursts after boot (LOCKED_BOOT_COMPLETED, BOOT_COMPLETED,
        // unlock); handle them one at a time so collectors start once and the
        // boot journal merges once.
        scope.launch { startMutex.withLock {
            val session = repository.activeSession()
            if (session == null) {
                DirectBootJournal.append(applicationContext, "service_start_without_active_session", intent?.action)
                stopSelf(startId)
                return@withLock
            }
            DirectBootJournal.mergeIntoEncryptedLog(applicationContext, repository)
            val serviceStart = ServiceStartClassifier.classify(intent?.action, flags, intent?.getBooleanExtra(EXTRA_NO_REBOOT, false) == true)
            repository.appendEvent(
                session = session,
                category = "Tamper / Integrity",
                eventType = "service_start",
                sourceCollector = "IntegritySessionService",
                payload = buildJsonObject {
                    put("restart", intent?.action ?: "unknown")
                    put("action", intent?.action ?: "")
                    put("flags", flags)
                    put("startId", startId)
                    put("recoveryType", serviceStart.recoveryType)
                    put("description", serviceStart.description)
                },
                evidence = serviceStart.evidence,
                confidence = serviceStart.confidence
            )
            if (serviceStart.crashRecoveryLike) {
                repository.appendEvent(
                    session = session,
                    category = "Tamper / Integrity",
                    eventType = "service_crash_recovery",
                    sourceCollector = "IntegritySessionService",
                    payload = buildJsonObject {
                        put("action", intent?.action ?: "")
                        put("flags", flags)
                        put("startId", startId)
                        put("recoveryType", serviceStart.recoveryType)
                        put("description", serviceStart.description)
                    },
                    evidence = serviceStart.evidence,
                    confidence = serviceStart.confidence
                )
            }
            startCollectorsOnce()
            heartbeatJob?.cancel()
            collectorHealthJob?.cancel()
            heartbeatJob = HeartbeatManager(applicationContext, repository).start(scope)
            collectorHealthJob = CollectorHealthManager(applicationContext, repository).start(scope)
        } }
        return START_STICKY
    }

    override fun onDestroy() {
        runBlocking {
            withContext(NonCancellable + Dispatchers.IO) {
                val repository = (application as PhoneIntegrityApp).repository
                repository.activeSession()?.let {
                    repository.appendEvent(
                        session = it,
                        category = "Tamper / Integrity",
                        eventType = "service_stop",
                        sourceCollector = "IntegritySessionService",
                        payload = dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository.mapPayload("message" to "Foreground service stopped")
                    )
                }
            }
        }
        collectors.forEach { it.stop() }
        heartbeatJob?.cancel()
        collectorHealthJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun isUserUnlocked(): Boolean =
        getSystemService(UserManager::class.java)?.isUserUnlocked != false

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    /**
     * Goes foreground with the types Android allows for this kind of start
     * ([ForegroundTypePolicy]). If Android still refuses, retries with the base
     * type alone so logging carries on; returns false only if that fails too.
     */
    private fun enterForeground(backgroundStart: Boolean, action: String?, unlocked: Boolean): Boolean {
        // audio/screen settings live in credential-encrypted storage; only read them once unlocked.
        // Locked, the service goes foreground with the base/location types and defers the rest.
        val audioWanted = unlocked && OptionalRecordingSettings.isAudioEnabled(this)
        val screenReady = unlocked && screenRecordingReady()
        val kinds = ForegroundTypePolicy.kinds(
            ForegroundTypePolicy.Inputs(
                sdk = Build.VERSION.SDK_INT,
                backgroundStart = backgroundStart,
                fineLocationGranted = granted(Manifest.permission.ACCESS_FINE_LOCATION),
                backgroundLocationGranted = Build.VERSION.SDK_INT < 29 ||
                    granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                audioWanted = audioWanted,
                microphoneGranted = granted(Manifest.permission.RECORD_AUDIO),
                screenRecordingReady = screenReady
            )
        )
        val base = setOf(ForegroundTypePolicy.base(Build.VERSION.SDK_INT))
        for (attempt in listOf(kinds, base).distinct()) {
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(attempt, audioWanted), typeBits(attempt))
                heldKinds = attempt
                return true
            } catch (e: RuntimeException) {
                // SecurityException or ForegroundServiceStartNotAllowedException.
                DirectBootJournal.append(applicationContext, "foreground_start_refused", "${action ?: "restart"}: ${e.javaClass.simpleName}")
            }
        }
        return false
    }

    private fun typeBits(kinds: Set<ForegroundTypePolicy.Kind>): Int = kinds.fold(0) { acc, k ->
        acc or when (k) {
            ForegroundTypePolicy.Kind.SPECIAL_USE -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            ForegroundTypePolicy.Kind.DATA_SYNC -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            ForegroundTypePolicy.Kind.LOCATION -> ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            ForegroundTypePolicy.Kind.MICROPHONE -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            ForegroundTypePolicy.Kind.MEDIA_PROJECTION -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        }
    }

    private val microphoneHeld get() = ForegroundTypePolicy.Kind.MICROPHONE in heldKinds

    /** After a background restart, the app being opened lets the microphone come back. */
    private fun resumeMicrophoneIfAllowed() {
        if (audioCollector != null || !microphoneHeld) return
        val repository = (application as PhoneIntegrityApp).repository
        val collector = AudioRecorderCollector(applicationContext, repository)
        audioCollector = collector
        collectors += collector
        collector.start(scope)
        scope.launch {
            repository.activeSession()?.let {
                repository.appendEvent(
                    session = it,
                    category = "Audio Actions",
                    eventType = "audio_recording_resumed",
                    sourceCollector = "IntegritySessionService",
                    payload = IntegrityRepository.mapPayload("message" to "Microphone recording resumed when the app was opened")
                )
            }
        }
    }

    private fun startCollectorsOnce() {
        if (collectors.isNotEmpty()) return
        val repository = (application as PhoneIntegrityApp).repository
        collectors += listOf(
            UsageCollector(applicationContext, repository),
            PackageCollector(applicationContext, repository),
            SettingsCollector(applicationContext, repository),
            ScreenStateCollector(applicationContext, repository),
            PowerBatteryCollector(applicationContext, repository),
            UsbCollector(applicationContext, repository),
            BluetoothBondCollector(applicationContext, repository),
            NetworkCollector(applicationContext, repository),
            WifiStateCollector(applicationContext, repository),
            VpnStateCollector(applicationContext, repository),
            TrafficStatsCollector(applicationContext, repository),
            TelephonyCollector(applicationContext, repository),
            LocationCollector(applicationContext, repository),
            MotionSensorCollector(applicationContext, repository),
            DataActionsCollector(applicationContext, repository),
            ScreenRecorderCollector(
                applicationContext,
                repository,
                screenCaptureResultCode,
                screenCaptureData
            )
        )
        if (microphoneHeld) {
            audioCollector = AudioRecorderCollector(applicationContext, repository).also { collectors += it }
        } else if (OptionalRecordingSettings.isAudioEnabled(this)) {
            scope.launch {
                repository.activeSession()?.let {
                    repository.appendEvent(
                        session = it,
                        category = "Audio Actions",
                        eventType = "audio_recording_paused",
                        sourceCollector = "IntegritySessionService",
                        payload = IntegrityRepository.mapPayload(
                            "reason" to "Android does not let an app start the microphone after a restart until the app is opened",
                            "microphoneActive" to "false"
                        ),
                        evidence = "Unavailable"
                    )
                }
            }
        }
        collectors.forEach { it.start(scope) }
    }

    private fun notification(kinds: Set<ForegroundTypePolicy.Kind> = heldKinds, audioWanted: Boolean = false): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.icon)
            .setContentTitle(getString(R.string.scanning_integrity))
            .setContentText(notificationText(kinds, audioWanted))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    // Derived only from the granted types and the caller's audioWanted flag — no credential-encrypted
    // reads, so it is safe to build at a locked boot.
    private fun notificationText(kinds: Set<ForegroundTypePolicy.Kind>, audioWanted: Boolean): String {
        val audio = audioWanted
        val mic = ForegroundTypePolicy.Kind.MICROPHONE in kinds
        val screen = ForegroundTypePolicy.Kind.MEDIA_PROJECTION in kinds
        return when {
            audio && !mic && !screen ->
                "Phone activity logging is active. Microphone recording is paused until Phone Integrity is opened. This app cannot prevent disabling."
            mic && screen ->
                "Phone activity logging, microphone recording, and screen recording are active. This app cannot prevent disabling."
            mic ->
                "Phone activity logging and microphone recording are active. This app cannot prevent disabling."
            screen ->
                "Phone activity logging and screen recording are active. This app cannot prevent disabling."
            else ->
                "Phone activity logging is active. This app cannot prevent disabling."
        }
    }

    private fun screenRecordingReady(): Boolean =
        OptionalRecordingSettings.isScreenEnabled(this) &&
            screenCaptureResultCode != null &&
            screenCaptureData != null

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.scanning_integrity),
                NotificationManager.IMPORTANCE_LOW
            )
        )
    }

    companion object {
        const val ACTION_START = "dev.alsatianconsulting.phoneintegrity.START"
        /** Sent when the app comes to the screen during a session, to win back the microphone after a restart. */
        const val ACTION_FOREGROUND_RESUME = "dev.alsatianconsulting.phoneintegrity.FOREGROUND_RESUME"
        const val EXTRA_SCREEN_CAPTURE_RESULT_CODE = "dev.alsatianconsulting.phoneintegrity.SCREEN_CAPTURE_RESULT_CODE"
        const val EXTRA_NO_REBOOT = "dev.alsatianconsulting.phoneintegrity.NO_REBOOT"
        const val EXTRA_SCREEN_CAPTURE_DATA = "dev.alsatianconsulting.phoneintegrity.SCREEN_CAPTURE_DATA"
        private const val CHANNEL_ID = "integrity_session"
        private const val NOTIFICATION_ID = 2701
    }
}
