# Phone Integrity

Phone Integrity is a sideload-only Android 10+ app for consent-based phone integrity recording. It helps a user start a PIN-protected session before handing over an unlocked phone, records observable activity while a visible foreground notification is active, and produces an in-app report plus signed exports for the primary user.

## What It Does

Phone Integrity answers two questions:

- **What happened while someone else had my phone?** A recording session, started before you hand the phone over and stopped when it comes back (Session Workflow below).
- **Was my phone changed while it was out of my hands?** A standalone baseline, taken before a border crossing, a repair or a seizure and again afterwards, then compared (Device Baselines below). No session is needed.

### Device Baselines

The Baseline tab takes a snapshot of the phone's security posture and compares any two snapshots. A baseline records:

- the boot state the phone's secure hardware signs into a key attestation certificate (bootloader locked or unlocked, verified-boot state, the key that signs the operating system, OS/boot/vendor patch levels, the attestation chain's root key);
- every installed app with its version, installer, install time, enabled state and the SHA-256 of its signing certificates;
- user-added CA certificates, active device admins, enabled accessibility services, notification listeners and keyboards, and the default keyboard;
- lock-screen security, storage encryption, Developer Options, ADB and wireless ADB, HTTP proxy, private DNS, active VPN, and the number of profiles;
- root indicators (su binaries, root manager apps, test-keys builds) and build details.

A comparison lists every change with a severity. High: the bootloader unlocked or the OS re-signed, a patch level gone back, an app re-signed by another key or installed from outside a store, a new CA certificate, device admin, accessibility service, notification listener or keyboard, a profile added, the lock screen removed, root appearing. Medium: installs, reinstalls, installer changes, proxy/DNS/VPN changes, ADB turned on. Info: updates, removals, OS updates. Changes are not proof of tampering. Values Android does not let an app read are recorded as unavailable and not compared.

Baselines are stored encrypted, each under its own Android Keystore key, with a SHA-256 of the plaintext checked on every read. A comparison exports as an AES-encrypted ZIP (the PIN is the password unless a separate export passphrase is chosen) holding both baselines, `comparison.json`, `findings.csv`, and an Ed25519-signed `manifest.json`.

### Session Workflow

The app shows a consent screen, lets the user set a non-recoverable PIN, starts an integrity session, captures a baseline snapshot, runs a foreground service titled `Scanning Integrity`, writes heartbeat events every 60 seconds, and requires the PIN to start later sessions, stop an active session, view sensitive report data, export, or delete session data.

PIN guessing is limited two ways. The stored PIN check is PBKDF2 of the PIN, HMAC'd with a non-exportable Android Keystore key (StrongBox where the phone has one), so a copy of the app's files cannot be used to test PINs on another computer; every guess has to go through the app on that phone. In the app, the first four wrong PINs are free; after that each wrong PIN locks entry for 30 s, 1 min, 5 min, 15 min, then 1 hour per guess. The lockout survives closing the app, and a reboot restarts the current wait rather than ending it. Nothing is erased after too many tries. During a session each wrong PIN is logged as `pin_wrong` (or `pin_attempt_while_locked`) under Tamper / Integrity. PINs set before this change are upgraded to the new check the first time they are entered correctly. Someone with root on the unlocked phone could still reset the counter.

Export ZIPs use the PIN as their password by default. Because a PIN is quick to guess once a file has left the phone, each export screen (Export / Delete, Map Route KML, and the Baseline comparison) has an optional "Use a separate export passphrase" box. Ticked, the ZIP is locked with a passphrase of at least 10 characters (not all digits, entered twice) instead of the PIN. The passphrase is never stored and is cleared after the export; the PIN is still required to export.

### App Actions

Phone Integrity records usage-access events for apps moving foreground/background, package installs, removals, updates, package metadata in baseline/final snapshots, per-app UID network counters where Android exposes them, and related app event timeline entries. The App Actions report summarizes each package with open count, paired foreground duration, notification count, UID RX/TX bytes, install/update/remove status, and expandable raw evidence rows.

### Phone Actions

The app records baseline/final state, permission/access state, Android-exposed settings state, screen on/off/user-present events, power and battery events, app standby/background restriction state where Android exposes it, Developer Options and ADB enabled evidence, reboot resume signals, service starts/stops, and inferred findings from heartbeat gaps. Watched settings are reported the moment they change (`setting_changed`, with old and new values): Developer Options, ADB, wireless ADB, airplane mode, automatic time and time zone, Private DNS, HTTP proxy, stay-awake, Wi-Fi, Bluetooth, keyboards, accessibility services, notification listeners, location mode, screen timeout, and brightness mode. A permission revoked during a session is reported even though Android restarts the app when it revokes one. The Phone Actions report groups these into permission, accessible settings, screen, power, developer/ADB, and reboot/service sections.

### Peripheral Actions

The app records the phone's own USB connection to a computer (`usb_data_connection`: connected, configured, and which data functions such as file transfer or ADB are on), USB attach/detach and USB power events, exposed USB device metadata, conservative possible-computer-connection evidence, Bluetooth bond changes, exposed device names, and exposed Bluetooth addresses. The Peripheral Actions report groups USB timeline, possible computer evidence, Bluetooth pair/unpair timeline, and Bluetooth permission state. Bluetooth behavior is passive only; the app does not actively scan.

### Network Actions

The app records connectivity changes, transport type, metered/validated/internet capability state, interface name, DNS servers, Wi-Fi joined network details where Android exposes them, VPN active/inactive state with local tunnel interface/address metadata, total device, active-interface Wi-Fi/cellular/VPN/ethernet, and per-app UID traffic counters from `TrafficStats`, and cell tower identity/signal fields where Android exposes them.

### Movement Actions

The app records fused-location GPS fixes when location permission is granted, stores fixes in the local database, and exports `gps_fixes.csv` plus `route.kml`. The Movement Actions report summarizes GPS fix count, distance, moving/stationary time estimates, unavailable permission states, approximate motion-sensor backup evidence, and notable route event pins. The Map Route tab provides a local pan/zoom route view with start/end markers, an event-pin list, and a PIN-gated KML ZIP export action. Motion-sensor movement is marked inferred/approximate.

### Notifications

The app uses `NotificationListenerService` after explicit user setup. Posted, updated, and removed notifications are stored with package, channel, importance, title, text, big text, text lines where exposed, timestamp, and key. The Notifications report shows a filterable feed by event state and package.

### Audio Actions

The app can optionally record microphone audio during an active integrity session after explicit user opt-in and Android microphone permission approval. When enabled before session start, the foreground notification states that microphone recording is active, audio is written in short chunks, each chunk is encrypted under the session key into app-private `session-artifacts`, and each chunk logs its relative path, duration, size, and SHA-256 hashes. The Audio Actions report shows recording start, unavailable/failed states, and encrypted chunk evidence. Encrypted audio artifacts are included in exports under `session-artifacts/audio/`.

### Screen Recording

The app can optionally record the screen during an active integrity session after explicit user opt-in and Android MediaProjection consent. The user must prepare screen-recording consent before starting a session. When recording is active, the foreground notification states that screen recording is active. The app records video-only MP4 segments of one minute, so a kill or crash loses at most the minute in progress, encrypts each under the session key into app-private `session-artifacts`, logs the artifact path, duration, size, and SHA-256 hashes, and includes encrypted screen artifacts in export under `session-artifacts/screen/`. If the service resumes after reboot or restart without a valid one-time MediaProjection token, it logs screen recording as unavailable rather than recording silently.

### Data Actions

The app can monitor user-selected SAF folders for metadata-only changes (created, modified, deleted), reported as they happen and observes MediaStore/Downloads-style user-visible file metadata where Android exposes it. It logs URI, display name, MIME type, size, and timestamps, and records `contentsRead: false`; it does not read file contents. The Data Actions report groups SAF, MediaStore, and unavailable/setup evidence, with source filters and expandable metadata rows.

### Evidence

The Evidence tab groups findings into High Confidence, Medium Confidence, Informational, and Unavailable / Permission Missing buckets. Each finding shows timestamp, category, event type, source collector, evidence label, optional confidence, hash-chain values, and raw payload details when expanded.

### Tamper / Integrity

Root is never required; the app only reads what Android gives an ordinary app. A session survives reboots and restarts: after a reboot the service comes back at the lock screen (Direct Boot) and resumes full logging once the phone is unlocked, and the session ends only when the PIN stops it. On Android 14+ the service runs as a `specialUse` foreground service, because Android 15+ blocks `dataSync` services at boot and limits them to 6 hours a day. Android does not let any app turn the microphone or screen recording back on after a restart without the app being on screen: microphone recording resumes the next time Phone Integrity is opened (logged as `audio_recording_paused` and `audio_recording_resumed`), and screen recording needs fresh consent. Location after a reboot needs "Allow all the time" location access.

The app records session start/stop, service start/stop, heartbeats, permission changes, collector health states, battery optimization state, app standby bucket/background restriction state, reboot resume attempts, and heartbeat gaps as `Logging Interruption`. A reboot or crash recovery always counts as a `Logging Interruption`, even when it is shorter than the heartbeat tolerance. The Tamper / Integrity report summarizes heartbeat status, inferred gaps, collector health problems, permission-loss concerns, battery/background restriction concerns, and reboot/service restart evidence.

## How It Does It

Phone Integrity is written in Kotlin with Jetpack Compose Material 3. The app package is `dev.alsatianconsulting.phoneintegrity`, minSdk is 29, and compile/target SDK is 36 from the installed Android SDK.

Main entry points:

- `MainActivity.kt`: Compose UI, consent, setup, PIN workflow, report tabs, export/delete, About.
- `PhoneIntegrityApp.kt`: application-level repository wiring.
- `session/IntegritySessionService.kt`: foreground service with persistent notification, `dataSync` service type, and runtime `location` service type when location permission is granted.
- `session/CollectorHealthManager.kt`: periodic collector health rollups for Active, Permission missing, Disabled by system, or Unavailable states.
- `session/BootResumeReceiver.kt` and `session/UserUnlockedReceiver.kt`: Direct Boot and unlock resume.
- `data/db/`: SQLCipher-backed encrypted Room database for sessions, encrypted event payload rows, and GPS fixes.
- `data/repository/`: session lifecycle, snapshots, diff engine, hash-chain, heartbeat gap detection.
- `security/`: Android Keystore AES-GCM session payload encryption, PBKDF2 + Keystore-HMAC PIN check with escalating lockout (`PinThrottle`), crypto-erase.
- `collectors/`: passive collectors for usage, package, settings, screen state, power, USB, Bluetooth, network, Wi-Fi, VPN, traffic, telephony, location, motion, notifications, optional audio chunks, optional screen recordings, and data-action metadata.
- `export/`: JSONL/grouped JSON, CSV, KML, encrypted session artifacts, manifest hashing, Ed25519 signature, AES-encrypted ZIP export.

The Room database is encrypted with SQLCipher. Its random database passphrase is wrapped by an Android Keystore AES-GCM key. Event payloads are also encrypted before being stored in Room. Each event includes UTC timestamp, elapsed session time, category, type, source collector, evidence label, optional confidence, payload JSON, previous hash, and event hash.

Hash chain:

```text
hash_i = SHA256(prev_hash || canonical_json(event_i))
```

## How to Install

### Prerequisites

- Android Studio or Android command-line SDK installed.
- Java 17.
- Use the included Gradle wrapper (`./gradlew`).
- An Android 10+ (API 29) `arm64-v8a` device with USB debugging enabled. The debug APK's native libraries target `arm64-v8a`; the app is developed and verified on a Pixel 7.

### Recommended Installation

```bash
adb devices -l
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/PhoneIntegrity-debug-0.1.0-<DTG>.apk
```

Use `adb devices -l` to confirm the device, then install the built APK with `adb install -r` (add `-s <serial>` if more than one device is attached).

### Manual Installation

There is no all-in-one installer. Manual recovery steps are:

1. Confirm `icon.png` exists in the project root.
2. Confirm Android SDK platform 36 is installed.
3. Build the debug APK:

   ```bash
   ./gradlew :app:assembleDebug
   ```

4. Confirm the Pixel 7 is connected and note its serial:

   ```bash
   adb devices -l
   ```

5. Install and launch on that Pixel 7 only:

   ```bash
   scripts/pixel7-smoke.sh <pixel-7-serial> app/build/outputs/apk/debug/PhoneIntegrity-debug-0.1.0-<DTG>.apk
   ```

   The script checks `ro.product.model` and `ro.product.device` before install.

### Files to Edit or Create

- `VERSION`: single version source of truth.
- `icon.png`: required launcher icon source. Do not substitute a generated icon.
- `app/build.gradle.kts`: SDK/dependency configuration.

### Additional Install Modes

This project is sideload-only and is not intended for Play Store release.

## How to Use It

1. Open Phone Integrity.
2. Read the consent warning.
3. Use setup buttons for Usage Access, Notification Access, runtime permissions, App Settings, SAF folder selection, and battery optimization guidance.
4. In App Settings, approve background location when available and check the phone OEM battery/background settings so Phone Integrity is not in restricted, deep-sleep, or auto-disable mode.
5. Enter a PIN of at least four digits.
6. Tap `Start Integrity Session`.
7. Verify the foreground notification title is `Scanning Integrity`.
8. Hand over the unlocked phone.
9. Reopen the app.
10. Enter the PIN.
11. Tap `Compare / Stop`.
12. Re-enter the PIN when opening sensitive report tabs after app relaunch.
13. Review report tabs, including Audio Actions or Screen Recording if optional recording was enabled.
14. Export data or delete local session data from `Export / Delete`.

To check a phone that was out of your hands:

1. Open the Baseline tab and enter the PIN (or set one there; no session is needed).
2. Before handing the phone over, add a label such as "before travel" and tap `Take baseline now`.
3. When it comes back, take another baseline.
4. Tap `Compare the newest with the one before` (or tick any two and compare them).
5. Review the findings, High first. `Export this comparison` writes an encrypted, signed ZIP.

## Configuration

The app stores the active-session Direct Boot flag in device-protected shared preferences and PIN metadata in private app preferences. Sessions are created only through the PIN-gated app workflow; the foreground service resumes existing active sessions but does not create a new session by itself.

## Data Storage and Exports

Local data is stored in app-private SQLCipher-encrypted Room tables. The database passphrase is randomly generated and wrapped by Android Keystore. Event payloads are additionally encrypted with per-session Android Keystore AES-GCM keys. Baseline and final snapshots include package inventory, permissions, device details, battery/background state, and Android-exposed settings values. The comparison artifact records installed, removed, and updated apps plus baseline/final permission, accessible-settings, and battery/background differences. App-owned per-session file artifacts, when present, live under the app private `session-artifacts` folder. PIN-authorized delete crypto-erases the selected session key and removes that session's local DB rows, GPS rows, and app-owned session files. Forgotten-PIN app reset stops the service, destroys all local session keys, clears all local session/event/GPS rows, deletes app-owned session files, clears PIN metadata, and clears the Direct Boot active flag.

Export ZIP includes:

- `baseline.json`
- `final_state.json`
- `comparison.json`
- `activity_log.jsonl`
- `app_actions.json`
- `phone_actions.json`
- `peripheral_actions.json`
- `network_actions.json`
- `movement_actions.json`
- `notifications.json`
- `audio_actions.json`
- `screen_recording.json`
- `data_actions.json`
- `tamper_integrity.json`
- `gps_fixes.csv`
- `route.kml`
- `summary.json`
- `export_warning.txt`
- `manifest.json`
- `signature.sig`
- optional encrypted session artifacts under `session-artifacts/`

`manifest.json` includes SHA-256 hashes for every exported file plus the Ed25519 public key needed to verify `signature.sig`.

The ZIP is AES-encrypted with the export PIN. Keep the exported ZIP and PIN separate; already exported copies cannot be deleted by the app.

Export warning:

```text
Exported files are encrypted with the export PIN. Local deletion crypto-erases the session key, removes database rows, and deletes app-owned files under `session-artifacts`. Store the ZIP and PIN separately; already exported copies cannot be deleted by this app.
```

## Screenshots

Screenshots should be stored in:

```text
docs/screenshots/
```

Captured on the attached Pixel 7 during smoke testing:

- `docs/screenshots/main-screen.png`
- `docs/screenshots/setup-session.png`
- `docs/screenshots/report-summary.png`
- `docs/screenshots/report-locked.png`
- `docs/screenshots/report-tabs.png`
- `docs/screenshots/export-delete.png`
- `docs/screenshots/about-screen.png`

## About

The About tab displays:

```text
Phone Integrity
Version 0.1.0

(c) Alsatian Consulting, LLC 2026

GitHub:
https://github.com/AlsatianConsulting

Website:
https://www.alsatian.consulting
```

## Troubleshooting

### Foreground Notification Missing

Confirm the session is active and notification permission is granted on Android 13+.

### Usage Events Missing

Open Usage Access settings from the setup section and enable Phone Integrity.

### Notification Events Missing

Open Notification Access settings from the setup section and enable Phone Integrity Notifications.

### Location Route Missing

Grant foreground location permission with `Runtime Permissions`. Background location may require manual approval from `App Settings`. The foreground service declares the Android location service type and enables that type only when location permission is granted, so GPS collection can run during an active visible session where Android allows it.

### OEM Background Restrictions

Some Android vendors add battery, deep-sleep, restricted app, or auto-disable controls that can stop background work even when the app uses a foreground service. Use the setup checklist and vendor battery settings to keep Phone Integrity unrestricted. Heartbeats, collector-health samples, and permission-state events record `appStandbyBucket` and `backgroundRestricted` where Android exposes those values.

### Export Missing GPS Route

`route.kml` is always included. It contains an empty route if no GPS fixes were captured.

## Project Layout

```text
app/src/main/java/dev/alsatianconsulting/phoneintegrity/
  MainActivity.kt
  PhoneIntegrityApp.kt
  collectors/
  data/
  export/
  security/
  session/
  ui/
  util/
docs/screenshots/
scripts/
icon.png
VERSION
```

## Known Limitations

Phone Integrity cannot prevent someone with physical access from disabling Android permissions, force-stopping the app, powering off the phone, or uninstalling the app. It records activity and detects interruptions where Android allows. Interruptions are shown in the final report.

Optional audio recording is implemented behind explicit user opt-in and Android microphone permission. Optional screen recording is implemented behind explicit user opt-in and Android MediaProjection consent. MediaProjection consent is one-time; if Android restarts the service after reboot or process death without a valid token, the app logs screen recording as unavailable until the user prepares consent again.

The in-app route tab draws an interactive local route polyline with pan/zoom controls, start/end markers, and notable-event rings. It does not download or display online basemap tiles.

SAF folder monitoring is metadata-only and watches the selected folders' direct children (with a once-a-minute check as a backstop); subfolders and files outside selected folders are not watched.

MediaStore monitoring asks for the photos/videos and music/audio permissions (Runtime Permissions button). With them, new, changed and removed media files are logged by name, type, size and dates (`media_file_created`, `media_file_modified`); contents are never read. Without them (or with "limited access" on Android 14+), Android shows the app only its own files and changes are noted as `mediastore_changed` without names. Revoking the permission during a session is logged as `media_permission_revoked`.

Force-stopping the app does not end a session on Android 15+: Android restarts the app within seconds and the report records it as `restart_after_force_stop` (Android re-sends its boot broadcast, but the boot count shows no reboot).

GPS distance counts a move only once the position has left the last counted point by more than the fixes' accuracy (at least 10 m), so a still phone indoors shows no travel.

## Privacy and Security

The app does not implement keylogging, typed text capture, password capture, Android security bypass, HTTPS decryption, private app sandbox file reads, silent operation, hidden services, remote control, or undo/remediation features.

Notification contents are sensitive and are stored only after user consent and Notification Access setup. The Room database is encrypted with SQLCipher, and event payloads are encrypted before Room insertion.

## Release Notes

### Unreleased

- Device baselines and comparison (Baseline tab): hardware key attestation boot state, app signing keys, CA certificates, device admins, accessibility services, notification listeners, keyboards, profiles, network and ADB settings, root indicators; severity-ranked findings; encrypted, signed export.
- The PIN can be set from the report unlock screen, so baselines work without ever starting a session.
- Database version 2 (adds the baselines table; existing sessions are kept). Forgotten-PIN reset also crypto-erases baselines.
- Apache License 2.0.

### 0.1.0

- Initial sideload-only Android project.
- Pixel 7 `arm64-v8a` debug APK packaging.
- PIN-protected integrity sessions.
- Foreground service notification titled `Scanning Integrity`.
- Direct Boot resume receivers.
- Heartbeat logging and heartbeat-gap detection.
- Collector health rollups for required, permission-gated, unavailable, and disabled optional collectors.
- App standby bucket and background restriction evidence in setup guidance, heartbeats, collector health, snapshots, and reports.
- Passive core collectors.
- Metadata-only Data Actions collector for selected SAF folders and MediaStore-visible files.
- Encrypted event payload storage and append-only hash-chain.
- Baseline/final comparison for app, permission, accessible-settings, and battery/background state changes.
- Movement availability events for missing foreground or background location permissions.
- In-app report tabs.
- Signed ZIP export with manifest hashes, JSONL, CSV, and KML.
- Optional encrypted microphone audio chunks with Audio Actions report and export inclusion.
- Optional encrypted screen recording artifacts with Screen Recording report and export inclusion.
- PIN-gated delete and crypto-erase.

## License

Apache License 2.0. See [LICENSE](LICENSE).
