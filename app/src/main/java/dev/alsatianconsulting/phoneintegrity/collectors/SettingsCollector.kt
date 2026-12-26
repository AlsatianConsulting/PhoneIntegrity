package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.util.PermissionAccessLossClassifier
import dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshotDiffs
import dev.alsatianconsulting.phoneintegrity.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class SettingsCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "SettingsCollector"
    private var running = true
    private var last = Permissions.snapshot(context)
    private var lastDeveloperState = developerSettingsState()
    private var lastAccessibleSettings = accessibleSettingsState()
    private var lastWatched = readWatched()
    private val watchLock = Mutex()
    private var observer: ContentObserver? = null

    override fun start(scope: CoroutineScope) {
        // Report a watched setting the moment it changes, so a quick on-and-off
        // (ADB, say) between two polls is still caught. The poll below is a backstop.
        observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                scope.launchCollector { checkWatched() }
            }
        }.also { obs ->
            WatchedSettings.KEYS.forEach { key ->
                runCatching { context.contentResolver.registerContentObserver(uriFor(key), false, obs) }
            }
        }
        scope.launchCollector {
            var restored = false
            while (running) {
                val sessionId = repository.activeSession()?.id
                if (!restored && sessionId != null) {
                    // Revoking a permission makes Android kill the app. Compare against
                    // the state saved before the kill, or the loss would go unseen.
                    loadSaved(sessionId)?.let { last = it }
                    restored = true
                }
                val current = Permissions.snapshot(context)
                if (current != last) {
                    val diff = PermissionSnapshotDiffs.between(last, current)
                    log("Phone Actions", "permission_state_changed", buildJsonObject {
                        put("usageAccess", current.usageAccess)
                        put("notificationAccess", current.notificationAccess)
                        put("postNotifications", current.postNotifications)
                        put("fineLocation", current.fineLocation)
                        put("backgroundLocation", current.backgroundLocation)
                        put("bluetoothConnect", current.bluetoothConnect)
                        put("readPhoneState", current.readPhoneState)
                        put("microphone", current.microphone)
                        put("batteryOptimizationIgnored", current.batteryOptimizationIgnored)
                        put("mediaLibrary", current.mediaLibrary)
                        put("appStandbyBucket", current.appStandbyBucket)
                        put("backgroundRestricted", current.backgroundRestricted)
                        put("lostAccess", JsonArray(diff.lostAccess.map(::JsonPrimitive)))
                        put("gainedAccess", JsonArray(diff.gainedAccess.map(::JsonPrimitive)))
                    })
                    diff.lostAccess.mapNotNull(PermissionAccessLossClassifier::classify).forEach { loss ->
                        log("Tamper / Integrity", loss.eventType, buildJsonObject {
                            put("access", loss.accessKey)
                            put("finding", loss.finding)
                            put("usageAccess", current.usageAccess)
                            put("notificationAccess", current.notificationAccess)
                            put("postNotifications", current.postNotifications)
                            put("fineLocation", current.fineLocation)
                            put("backgroundLocation", current.backgroundLocation)
                            put("bluetoothConnect", current.bluetoothConnect)
                            put("readPhoneState", current.readPhoneState)
                            put("microphone", current.microphone)
                            put("batteryOptimizationIgnored", current.batteryOptimizationIgnored)
                            put("appStandbyBucket", current.appStandbyBucket)
                            put("backgroundRestricted", current.backgroundRestricted)
                        })
                    }
                    last = current
                }
                sessionId?.let { save(it, last) }
                val developerState = developerSettingsState()
                if (developerState != lastDeveloperState) {
                    log("Phone Actions", "developer_options_signal", buildJsonObject {
                        put("developmentSettingsEnabled", developerState.developmentSettingsEnabled)
                        put("adbEnabled", developerState.adbEnabled)
                    })
                    lastDeveloperState = developerState
                }
                val accessibleSettings = accessibleSettingsState()
                if (accessibleSettings != lastAccessibleSettings) {
                    log("Phone Actions", "settings_state_changed", buildJsonObject {
                        put("developmentSettingsEnabled", accessibleSettings.developmentSettingsEnabled)
                        put("adbEnabled", accessibleSettings.adbEnabled)
                        put("airplaneModeOn", accessibleSettings.airplaneModeOn)
                        put("autoTime", accessibleSettings.autoTime)
                        put("autoTimeZone", accessibleSettings.autoTimeZone)
                        put("screenBrightnessMode", accessibleSettings.screenBrightnessMode)
                    })
                    lastAccessibleSettings = accessibleSettings
                }
                checkWatched()
                delay(30_000L)
            }
        }
    }

    override fun stop() {
        running = false
        observer?.let { runCatching { context.contentResolver.unregisterContentObserver(it) } }
        observer = null
        super.stop()
    }

    private fun prefs() = context.getSharedPreferences("permission_watch", Context.MODE_PRIVATE)

    private fun loadSaved(sessionId: String): dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot? =
        prefs().getString("snapshot_$sessionId", null)?.let {
            runCatching { dev.alsatianconsulting.phoneintegrity.util.AppJson.instance.decodeFromString(dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot.serializer(), it) }.getOrNull()
        }

    private fun save(sessionId: String, snapshot: dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot) {
        val text = dev.alsatianconsulting.phoneintegrity.util.AppJson.instance.encodeToString(dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot.serializer(), snapshot)
        // Keep only this session's snapshot.
        prefs().edit().clear().putString("snapshot_$sessionId", text).commit()
    }

    private suspend fun checkWatched() = watchLock.withLock {
        val now = readWatched()
        WatchedSettings.diff(lastWatched, now).forEach { change ->
            repository.activeSession()?.let { session ->
                repository.appendEvent(session, "Phone Actions", "setting_changed", name, buildJsonObject {
                    put("namespace", change.key.namespace.name.lowercase())
                    put("setting", change.key.name)
                    put("from", change.from ?: "unset")
                    put("to", change.to ?: "unset")
                })
            }
        }
        lastWatched = now
    }

    /** Readable watched settings only; null means readable but unset. */
    private fun readWatched(): Map<WatchedSettings.Key, String?> = buildMap {
        val cr = context.contentResolver
        WatchedSettings.KEYS.forEach { key ->
            runCatching {
                when (key.namespace) {
                    WatchedSettings.Namespace.GLOBAL -> Settings.Global.getString(cr, key.name)
                    WatchedSettings.Namespace.SECURE -> Settings.Secure.getString(cr, key.name)
                    WatchedSettings.Namespace.SYSTEM -> Settings.System.getString(cr, key.name)
                }
            }.onSuccess { put(key, it) }
        }
    }

    private fun uriFor(key: WatchedSettings.Key): Uri = when (key.namespace) {
        WatchedSettings.Namespace.GLOBAL -> Settings.Global.getUriFor(key.name)
        WatchedSettings.Namespace.SECURE -> Settings.Secure.getUriFor(key.name)
        WatchedSettings.Namespace.SYSTEM -> Settings.System.getUriFor(key.name)
    }

    private fun developerSettingsState(): DeveloperSettingsState =
        DeveloperSettingsState(
            developmentSettingsEnabled = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                0
            ) == 1,
            adbEnabled = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.ADB_ENABLED,
                0
            ) == 1
        )

    private fun accessibleSettingsState(): AccessibleSettingsState =
        AccessibleSettingsState(
            developmentSettingsEnabled = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                0
            ) == 1,
            adbEnabled = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.ADB_ENABLED,
                0
            ) == 1,
            airplaneModeOn = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0
            ) == 1,
            autoTime = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AUTO_TIME,
                0
            ) == 1,
            autoTimeZone = Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AUTO_TIME_ZONE,
                0
            ) == 1,
            screenBrightnessMode = Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                -1
            )
        )

    private data class DeveloperSettingsState(
        val developmentSettingsEnabled: Boolean,
        val adbEnabled: Boolean
    )

    private data class AccessibleSettingsState(
        val developmentSettingsEnabled: Boolean,
        val adbEnabled: Boolean,
        val airplaneModeOn: Boolean,
        val autoTime: Boolean,
        val autoTimeZone: Boolean,
        val screenBrightnessMode: Int
    )
}
