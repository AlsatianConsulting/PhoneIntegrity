package dev.alsatianconsulting.phoneintegrity.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SessionFileStoreTest {
    @Test
    fun deleteSessionFilesRemovesOnlyMatchingSessionDirectory() {
        val root = createTempRoot()
        val store = SessionFileStore(root)
        val targetFile = File(store.sessionDirectory("session-a"), "capture.bin")
        val otherFile = File(store.sessionDirectory("session-b"), "capture.bin")
        targetFile.parentFile!!.mkdirs()
        otherFile.parentFile!!.mkdirs()
        targetFile.writeText("local session artifact")
        otherFile.writeText("other session artifact")

        assertTrue(store.deleteSessionFiles("session-a"))

        assertFalse(targetFile.exists())
        assertFalse(store.sessionDirectory("session-a").exists())
        assertTrue(otherFile.exists())
        root.deleteRecursively()
    }

    @Test
    fun deleteAllSessionFilesRemovesSessionArtifactRoot() {
        val root = createTempRoot()
        val store = SessionFileStore(root)
        File(store.sessionDirectory("session-a"), "capture.bin").apply {
            parentFile!!.mkdirs()
            writeText("local session artifact")
        }

        assertTrue(store.deleteAllSessionFiles())

        assertFalse(root.exists())
    }

    @Test
    fun deleteSessionFilesDoesNotTouchExportDirectoryBesideArtifactRoot() {
        val appFilesRoot = createTempRoot()
        val sessionArtifactRoot = File(appFilesRoot, SessionFileStore.ROOT_DIRECTORY)
        val exportFile = File(appFilesRoot, "exports/phone-integrity-session-a.zip")
        exportFile.parentFile!!.mkdirs()
        exportFile.writeText("already exported copy")
        val store = SessionFileStore(sessionArtifactRoot)
        File(store.sessionDirectory("session-a"), "capture.bin").apply {
            parentFile!!.mkdirs()
            writeText("local session artifact")
        }

        assertTrue(store.deleteSessionFiles("session-a"))

        assertTrue(exportFile.exists())
        appFilesRoot.deleteRecursively()
    }

    @Test
    fun artifactFileCreatesRelativePathAndListSessionFilesSortsArtifacts() {
        val root = createTempRoot()
        val store = SessionFileStore(root)

        store.artifactFile("session-a", "audio/b.m4a.enc").writeText("b")
        store.artifactFile("session-a", "audio/a.m4a.enc").writeText("a")

        val files = store.listSessionFiles("session-a")

        assertEquals(listOf("audio/a.m4a.enc", "audio/b.m4a.enc"), files.map { it.relativePath })
        assertEquals("a", files.first().file.readText())
        root.deleteRecursively()
    }

    @Test
    fun artifactFileRejectsTraversal() {
        val root = createTempRoot()
        val store = SessionFileStore(root)

        assertTrue(runCatching { store.artifactFile("session-a", "../outside.enc") }.isFailure)
        assertTrue(runCatching { store.artifactFile("session-a", "/absolute.enc") }.isFailure)
        root.deleteRecursively()
    }

    private fun createTempRoot(): File {
        return Files.createTempDirectory("phone-integrity-session-files").toFile()
    }
}
