package dev.alsatianconsulting.phoneintegrity.storage

import android.content.Context
import java.io.File

class SessionFileStore(private val root: File) {
    constructor(context: Context) : this(File(context.filesDir, ROOT_DIRECTORY))

    fun sessionDirectory(sessionId: String): File = File(root, sessionId)

    fun artifactFile(sessionId: String, relativePath: String): File {
        require(!relativePath.startsWith(File.separator)) { "Artifact path must be relative" }
        require(!relativePath.contains("..")) { "Artifact path must not traverse directories" }
        val file = File(sessionDirectory(sessionId), relativePath)
        file.parentFile?.mkdirs()
        return file
    }

    fun listSessionFiles(sessionId: String): List<SessionArtifactFile> {
        val directory = sessionDirectory(sessionId)
        if (!directory.exists()) return emptyList()
        return directory.walkTopDown()
            .filter { it.isFile }
            .map { file ->
                SessionArtifactFile(
                    relativePath = file.relativeTo(directory).invariantSeparatorsPath,
                    file = file
                )
            }
            .sortedBy { it.relativePath }
            .toList()
    }

    fun deleteSessionFiles(sessionId: String): Boolean {
        val directory = sessionDirectory(sessionId)
        return !directory.exists() || directory.deleteRecursively()
    }

    fun deleteAllSessionFiles(): Boolean {
        return !root.exists() || root.deleteRecursively()
    }

    companion object {
        const val ROOT_DIRECTORY = "session-artifacts"
    }
}

data class SessionArtifactFile(
    val relativePath: String,
    val file: File
)
