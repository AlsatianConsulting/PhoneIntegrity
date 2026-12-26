package dev.alsatianconsulting.phoneintegrity.collectors

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.security.CryptoManager
import dev.alsatianconsulting.phoneintegrity.storage.SessionFileStore
import dev.alsatianconsulting.phoneintegrity.util.Hashing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

class AudioRecorderCollector(
    context: Context,
    repository: IntegrityRepository,
    private val sessionFileStore: SessionFileStore = SessionFileStore(context),
    private val cryptoManager: CryptoManager = CryptoManager()
) : BaseCollector(context, repository) {
    override val name: String = NAME
    private var job: Job? = null

    override fun start(scope: CoroutineScope) {
        if (!OptionalRecordingSettings.isAudioEnabled(context)) return
        if (!hasAudioPermission()) {
            scope.log(
                category = "Audio Actions",
                type = "audio_recording_unavailable",
                payload = buildJsonObject {
                    put("reason", "RECORD_AUDIO permission missing")
                    put("microphoneActive", false)
                },
                evidence = "Unavailable"
            )
            return
        }
        job = scope.launchCollector {
            repository.activeSession()?.let { session ->
                repository.appendEvent(
                    session = session,
                    category = "Audio Actions",
                    eventType = "audio_recording_started",
                    sourceCollector = name,
                    payload = buildJsonObject {
                        put("chunkDurationMs", CHUNK_DURATION_MS)
                        put("format", "audio/mp4; codec=aac")
                        put("storage", "encrypted session artifact")
                        put("microphoneActive", true)
                    }
                )
            }
            while (isActive) {
                val session = repository.activeSession() ?: break
                recordEncryptedChunk(session.id)
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
        super.stop()
    }

    private suspend fun recordEncryptedChunk(sessionId: String) {
        val startedAt = System.currentTimeMillis()
        val tempFile = File.createTempFile("phone-integrity-audio-", ".m4a", context.cacheDir)
        val recorder = newRecorder(tempFile)
        try {
            recorder.prepare()
            recorder.start()
            delay(CHUNK_DURATION_MS)
            runCatching { recorder.stop() }
            recorder.release()
            encryptAndLogChunk(sessionId, tempFile, startedAt, System.currentTimeMillis())
        } catch (error: Throwable) {
            runCatching { recorder.release() }
            if (error is CancellationException) {
                runCatching {
                    if (tempFile.length() > 0L) {
                        encryptAndLogChunk(sessionId, tempFile, startedAt, System.currentTimeMillis())
                    }
                }
                throw error
            }
            logCollectorFailure(error, "audio_recording_failed")
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun encryptAndLogChunk(
        sessionId: String,
        tempFile: File,
        startedAtMs: Long,
        endedAtMs: Long
    ) {
        val plaintext = tempFile.readBytes()
        if (plaintext.isEmpty()) return
        val encrypted = cryptoManager.encryptBytes(sessionId, plaintext)
        val relativePath = "audio/audio-${startedAtMs}.m4a.enc"
        val output = sessionFileStore.artifactFile(sessionId, relativePath)
        output.writeBytes(encrypted)
        repository.activeSession()?.let { session ->
            repository.appendEvent(
                session = session,
                category = "Audio Actions",
                eventType = "audio_chunk_recorded",
                sourceCollector = name,
                payload = buildJsonObject {
                    put("fileName", output.name)
                    put("relativePath", relativePath)
                    put("mimeType", "audio/mp4")
                    put("durationMs", (endedAtMs - startedAtMs).coerceAtLeast(0L))
                    put("plainSizeBytes", plaintext.size)
                    put("encryptedSizeBytes", encrypted.size)
                    put("plaintextSha256", Hashing.sha256Hex(plaintext))
                    put("encryptedSha256", Hashing.sha256Hex(encrypted))
                    put("contentsRead", true)
                    put("microphoneActive", true)
                }
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun newRecorder(output: File): MediaRecorder {
        val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        recorder.setAudioEncodingBitRate(96_000)
        recorder.setAudioSamplingRate(44_100)
        recorder.setOutputFile(output.absolutePath)
        return recorder
    }

    private fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val NAME = "AudioRecorderCollector"
        const val STATUS = "Disabled by user"
        const val DETAIL = "Optional audio recording requires explicit user opt-in, RECORD_AUDIO permission, visible microphone notification text, encrypted audio chunks, hashes, and export inclusion."
        const val CHUNK_DURATION_MS = 60_000L
    }
}
