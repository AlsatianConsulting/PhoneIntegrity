package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.security.CryptoManager
import dev.alsatianconsulting.phoneintegrity.storage.SessionFileStore
import dev.alsatianconsulting.phoneintegrity.util.Hashing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

class ScreenRecorderCollector(
    context: Context,
    repository: IntegrityRepository,
    private val resultCode: Int?,
    private val resultData: Intent?,
    private val sessionFileStore: SessionFileStore = SessionFileStore(context),
    private val cryptoManager: CryptoManager = CryptoManager()
) : BaseCollector(context, repository) {
    override val name: String = NAME
    private var job: Job? = null
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null

    override fun start(scope: CoroutineScope) {
        if (!OptionalRecordingSettings.isScreenEnabled(context)) return
        if (resultCode == null || resultData == null) {
            scope.log(
                category = "Screen Recording",
                type = "screen_recording_unavailable",
                payload = buildJsonObject {
                    put("reason", "MediaProjection consent is missing or expired")
                    put("screenRecordingActive", false)
                },
                evidence = "Unavailable"
            )
            return
        }
        job = scope.launchCollector {
            val session = repository.activeSession()
            if (session == null) return@launchCollector
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            val mediaProjection = manager.getMediaProjection(resultCode, resultData)
            if (mediaProjection == null) {
                repository.appendEvent(
                    session = session,
                    category = "Screen Recording",
                    eventType = "screen_recording_unavailable",
                    sourceCollector = name,
                    payload = buildJsonObject {
                        put("reason", "MediaProjection consent could not be opened")
                        put("screenRecordingActive", false)
                    },
                    evidence = "Unavailable"
                )
                return@launchCollector
            }
            projection = mediaProjection
            projectionCallback = object : MediaProjection.Callback() {
                override fun onStop() {
                    job?.cancel()
                }
            }
            mediaProjection.registerCallback(projectionCallback!!, Handler(Looper.getMainLooper()))
            val metrics = context.resources.displayMetrics
            val size = recordingSize(metrics.widthPixels, metrics.heightPixels)
            var segment = newSegment(size)
            virtualDisplay = mediaProjection.createVirtualDisplay(
                "PhoneIntegrityScreenRecording",
                size.first,
                size.second,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                segment.recorder.surface,
                null,
                null
            )
            segment.start()
            repository.appendEvent(
                session = session,
                category = "Screen Recording",
                eventType = "screen_recording_started",
                sourceCollector = name,
                payload = buildJsonObject {
                    put("width", size.first)
                    put("height", size.second)
                    put("densityDpi", metrics.densityDpi)
                    put("format", "video/mp4; codec=h264")
                    put("segmentMs", SEGMENT_MS)
                    put("storage", "encrypted session artifact")
                    put("screenRecordingActive", true)
                }
            )
            try {
                // Save a segment every minute: if the app is killed, only the
                // segment in progress is lost, not the whole recording.
                while (true) {
                    delay(SEGMENT_MS)
                    val next = newSegment(size)
                    virtualDisplay?.setSurface(next.recorder.surface)
                    next.start()
                    val finished = segment
                    segment = next
                    persist(session.id, finished, stillRecording = true)
                }
            } finally {
                withContext(NonCancellable) {
                    runCatching { virtualDisplay?.release() }
                    virtualDisplay = null
                    persist(session.id, segment, stillRecording = false)
                    projectionCallback?.let { callback -> runCatching { projection?.unregisterCallback(callback) } }
                    projectionCallback = null
                    runCatching { projection?.stop() }
                    projection = null
                }
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
        super.stop()
    }

    private class Segment(val recorder: MediaRecorder, val file: File) {
        var startedAtMs = 0L
        fun start() { recorder.start(); startedAtMs = System.currentTimeMillis() }
    }

    private fun newSegment(size: Pair<Int, Int>): Segment {
        val file = File.createTempFile("phone-integrity-screen-", ".mp4", context.cacheDir)
        val rec = newRecorder(file, size.first, size.second)
        rec.prepare()
        return Segment(rec, file)
    }

    private suspend fun persist(sessionId: String, segment: Segment, stillRecording: Boolean) {
        val endedAtMs = System.currentTimeMillis()
        val output = segment.file
        runCatching { segment.recorder.stop() }
        runCatching { segment.recorder.release() }
        try {
            if (output.length() <= 0L) return
            val plaintext = output.readBytes()
            val encrypted = cryptoManager.encryptBytes(sessionId, plaintext)
            val relativePath = "screen/screen-${segment.startedAtMs}.mp4.enc"
            val artifact = sessionFileStore.artifactFile(sessionId, relativePath)
            artifact.writeBytes(encrypted)
            repository.activeSession()?.let { session ->
                repository.appendEvent(
                    session = session,
                    category = "Screen Recording",
                    eventType = "screen_recording_saved",
                    sourceCollector = name,
                    payload = buildJsonObject {
                        put("fileName", artifact.name)
                        put("relativePath", relativePath)
                        put("mimeType", "video/mp4")
                        put("durationMs", (endedAtMs - segment.startedAtMs).coerceAtLeast(0L))
                        put("plainSizeBytes", plaintext.size)
                        put("encryptedSizeBytes", encrypted.size)
                        put("plaintextSha256", Hashing.sha256Hex(plaintext))
                        put("encryptedSha256", Hashing.sha256Hex(encrypted))
                        put("contentsRead", true)
                        put("screenRecordingActive", stillRecording)
                    }
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            logCollectorFailure(error, "screen_recording_failed")
        } finally {
            output.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun newRecorder(output: File, width: Int, height: Int): MediaRecorder {
        val mediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        mediaRecorder.setVideoSize(width, height)
        mediaRecorder.setVideoFrameRate(30)
        mediaRecorder.setVideoEncodingBitRate(4_000_000)
        mediaRecorder.setOutputFile(output.absolutePath)
        return mediaRecorder
    }

    companion object {
        const val NAME = "ScreenRecorderCollector"
        const val SEGMENT_MS = 60_000L
        const val STATUS = "Disabled by user"
        const val DETAIL = "Optional screen recording requires explicit user opt-in, MediaProjection consent, visible screen-recording notification text, encrypted recordings, hashes, and export inclusion."

        fun recordingSize(width: Int, height: Int): Pair<Int, Int> {
            val longSide = maxOf(width, height).coerceAtMost(1280)
            val shortSide = (minOf(width, height).toFloat() * (longSide.toFloat() / maxOf(width, height).toFloat()))
                .toInt()
                .coerceAtLeast(2)
            val evenLong = longSide - (longSide % 2)
            val evenShort = shortSide - (shortSide % 2)
            return if (width >= height) evenLong to evenShort else evenShort to evenLong
        }
    }
}
