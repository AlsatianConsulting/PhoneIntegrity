package dev.alsatianconsulting.phoneintegrity

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.alsatianconsulting.phoneintegrity.export.ExportArtifacts
import dev.alsatianconsulting.phoneintegrity.export.ExportManager
import dev.alsatianconsulting.phoneintegrity.session.SessionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.ZipFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceSessionExportSmokeTest {
    @Test
    fun startStopExportAndDeleteSessionOnDevice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as PhoneIntegrityApp
        val manager = SessionManager(context)
        val pin = "1234"

        manager.resetAppForForgottenPin()

        assertTrue(manager.startSession(pin))
        delay(3_000L)

        val active = app.repository.activeSession()
        assertNotNull(active)
        val activeEvents = app.repository.events(active!!.id)
        assertTrue(activeEvents.any { it.eventType == "session_started" })
        assertTrue(activeEvents.any { it.eventType == "service_start" })

        assertTrue(manager.stopSession(pin))
        delay(1_000L)

        val stopped = app.repository.latestSessionFlow().first()
        assertNotNull(stopped)
        assertFalse(stopped!!.active)
        assertNotNull(stopped.finalJson)
        assertNotNull(stopped.comparisonJson)

        val stoppedEvents = app.repository.events(stopped.id)
        assertTrue(stoppedEvents.any { it.eventType == "session_stopped" })

        val exportFile = ExportManager(context, app.repository).export(stopped, pin)
        assertTrue(exportFile.exists())
        assertTrue(exportFile.length() > 0L)

        val zip = ZipFile(exportFile, pin.toCharArray())
        assertTrue(zip.isEncrypted)
        val fileNames = zip.fileHeaders.map { it.fileName }.toSet()
        assertTrue(fileNames.containsAll(ExportArtifacts.requiredBaseFileNames))
        assertTrue(fileNames.contains("manifest.json"))
        assertTrue(fileNames.contains("signature.sig"))
        assertTrue(fileNames.contains("route.kml"))

        assertTrue(manager.deleteLatest(pin))
        assertTrue(app.repository.latestSessionFlow().first() == null)
    }
}
