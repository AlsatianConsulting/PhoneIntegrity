package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class DataActionsCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "DataActionsCollector"
    private var observer: ContentObserver? = null
    private var safJob: Job? = null
    private var mediaInventoryInitialized = false
    private val safInventoryInitialized = mutableSetOf<String>()
    private val safSeen = mutableMapOf<String, FileObservation>()
    private val mediaSeen = mutableMapOf<String, FileObservation>()
    private val safObservers = mutableListOf<ContentObserver>()
    private val safWatchCursors = mutableListOf<android.database.Cursor>()
    private val safLock = kotlinx.coroutines.sync.Mutex()

    override fun start(scope: CoroutineScope) {
        observeMediaStore(scope)
        observeSafRoots(scope)
    }

    private fun observeMediaStore(scope: CoroutineScope) {
        observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                scope.launchCollector {
                    repository.activeSession()?.let { session ->
                        repository.appendEvent(session, "Data Actions", "mediastore_changed", name, buildJsonObject {
                            putDataActionSafetyMetadata("MediaStore")
                            put("uri", uri?.toString() ?: MediaStore.Files.getContentUri("external").toString())
                            put("note", "MediaStore reported a user-visible file metadata change")
                        })
                        // Without media read access the query throws; the start-up
                        // check already logged mediastore_query_unavailable once.
                        runCatching { queryRecentMedia() }.getOrDefault(emptyList()).forEach { observation ->
                            val previous = mediaSeen.put(observation.id, observation)
                            val eventType = DataActionChangeClassifier.eventType(
                                sourcePrefix = "media",
                                previousSize = previous?.size,
                                previousLastModified = previous?.lastModified,
                                currentSize = observation.size,
                                currentLastModified = observation.lastModified,
                                inventoryInitialized = mediaInventoryInitialized
                            )
                            if (eventType != null) {
                                repository.appendEvent(session, "Data Actions", eventType, name, observation.payload())
                            }
                        }
                    }
                }
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                MediaStore.Files.getContentUri("external"),
                true,
                requireNotNull(observer)
            )
        }.onFailure {
            scope.log("Data Actions", "mediastore_observer_unavailable", buildJsonObject {
                putDataActionSafetyMetadata("MediaStore")
                put("reason", it.javaClass.simpleName)
            }, evidence = "Unavailable")
        }
        scope.launchCollector {
            runCatching { queryRecentMedia() }
                .onSuccess { rows ->
                    rows.forEach { mediaSeen[it.id] = it }
                    mediaInventoryInitialized = true
                }
                .onFailure {
                    repository.activeSession()?.let { session ->
                        repository.appendEvent(session, "Data Actions", "mediastore_query_unavailable", name, buildJsonObject {
                            putDataActionSafetyMetadata("MediaStore")
                            put("reason", it.javaClass.simpleName)
                        }, evidence = "Unavailable")
                    }
                }
        }
    }

    private fun observeSafRoots(scope: CoroutineScope) {
        // Hear about changes in a selected folder as they happen, so a file that
        // exists for only a few seconds is still seen. The poll is a backstop.
        selectedSafRoots().forEach { root ->
            runCatching {
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(root, DocumentsContract.getTreeDocumentId(root))
                val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean, uri: Uri?) {
                        scope.launchCollector { repository.activeSession()?.let { inspectSafRoot(it.id, root) } }
                    }
                }
                context.contentResolver.registerContentObserver(children, true, obs)
                // The storage provider announces changes on the plain (non-tree)
                // children URI of the folder, so listen there too.
                val treeId = DocumentsContract.getTreeDocumentId(root)
                runCatching {
                    context.contentResolver.registerContentObserver(DocumentsContract.buildChildDocumentsUri(root.authority, treeId), true, obs)
                }
                safObservers += obs
                // The storage provider only watches a folder while a query on it is
                // open, so keep one open for the session; closed in stop().
                context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                    ?.let { safWatchCursors += it }
            }
        }
        safJob = scope.launchCollector {
            while (true) {
                val roots = selectedSafRoots()
                repository.activeSession()?.let { session ->
                    if (roots.isEmpty()) {
                        repository.appendEvent(session, "Data Actions", "saf_folder_not_selected", name, buildJsonObject {
                            putDataActionSafetyMetadata("SAF")
                            put("note", "Select a SAF folder in setup to monitor user-approved folder metadata")
                        }, evidence = "Unavailable")
                    } else {
                        roots.forEach { root -> inspectSafRoot(session.id, root) }
                    }
                }
                delay(60_000L)
            }
        }
    }

    private suspend fun inspectSafRoot(sessionId: String, root: Uri) = safLock.withLock {
        val session = repository.activeSession() ?: return@withLock
        val rootKey = root.toString()
        val inventoryInitialized = rootKey in safInventoryInitialized
        val current = runCatching { querySafChildren(root) }
            .onFailure {
                repository.appendEvent(session, "Data Actions", "saf_folder_unavailable", name, buildJsonObject {
                    putDataActionSafetyMetadata("SAF")
                    put("uri", rootKey)
                    put("reason", it.javaClass.simpleName)
                }, evidence = "Unavailable")
            }
            .getOrDefault(emptyList())
        val currentIds = current.map { it.id }.toSet()
        current.forEach { observation ->
            val previous = safSeen.put(observation.id, observation)
            val eventType = DataActionChangeClassifier.eventType(
                sourcePrefix = "saf",
                previousSize = previous?.size,
                previousLastModified = previous?.lastModified,
                currentSize = observation.size,
                currentLastModified = observation.lastModified,
                inventoryInitialized = inventoryInitialized
            )
            if (eventType != null) {
                repository.appendEvent(session, "Data Actions", eventType, name, observation.payload())
            }
        }
        safSeen.values
            .filter { it.root == rootKey && it.id !in currentIds }
            .forEach { deleted ->
                safSeen.remove(deleted.id)
                repository.appendEvent(session, "Data Actions", "saf_file_deleted", name, deleted.payload())
            }
        safInventoryInitialized += rootKey
    }

    private fun selectedSafRoots(): List<Uri> {
        val prefs = context.getSharedPreferences(SAF_PREFS, Context.MODE_PRIVATE)
        return prefs.getStringSet(SAF_ROOTS, emptySet()).orEmpty().map(Uri::parse)
    }

    private fun querySafChildren(root: Uri): List<FileObservation> {
        val treeId = DocumentsContract.getTreeDocumentId(root)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(root, treeId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        return context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val documentId = cursor.getString(0)
                    val uri = DocumentsContract.buildDocumentUriUsingTree(root, documentId)
                    add(
                        FileObservation(
                            id = uri.toString(),
                            root = root.toString(),
                            uri = uri.toString(),
                            name = cursor.getString(1).orEmpty(),
                            mimeType = cursor.getString(2).orEmpty(),
                            size = cursor.getLong(3),
                            lastModified = cursor.getLong(4),
                            source = "SAF"
                        )
                    )
                }
            }
        } ?: emptyList()
    }

    private fun queryRecentMedia(): List<FileObservation> {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.RELATIVE_PATH
        )
        // "... LIMIT 25" in the sort order is rejected on Android 11+; use query arguments.
        val args = android.os.Bundle().apply {
            putStringArray(android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Files.FileColumns.DATE_MODIFIED))
            putInt(android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION, android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, 25)
        }
        return context.contentResolver.query(uri, projection, args, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    add(
                        FileObservation(
                            id = "media:$id",
                            root = cursor.getString(5).orEmpty(),
                            uri = Uri.withAppendedPath(uri, id.toString()).toString(),
                            name = cursor.getString(1).orEmpty(),
                            mimeType = cursor.getString(2).orEmpty(),
                            size = cursor.getLong(3),
                            lastModified = cursor.getLong(4) * 1000L,
                            source = "MediaStore"
                        )
                    )
                }
            }
        } ?: emptyList()
    }

    override fun stop() {
        observer?.let { runCatching { context.contentResolver.unregisterContentObserver(it) } }
        observer = null
        safObservers.forEach { runCatching { context.contentResolver.unregisterContentObserver(it) } }
        safObservers.clear()
        safWatchCursors.forEach { runCatching { it.close() } }
        safWatchCursors.clear()
        safJob?.cancel()
        safJob = null
        super.stop()
    }

    private fun FileObservation.payload() = buildJsonObject {
        putDataActionSafetyMetadata(source)
        put("root", root)
        put("uri", uri)
        put("displayName", name)
        put("mimeType", mimeType)
        put("size", size)
        put("lastModified", lastModified)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putDataActionSafetyMetadata(source: String) {
        put("source", source)
        put("contentsRead", false)
    }

    private data class FileObservation(
        val id: String,
        val root: String,
        val uri: String,
        val name: String,
        val mimeType: String,
        val size: Long,
        val lastModified: Long,
        val source: String
    )

    companion object {
        const val SAF_PREFS = "saf_roots"
        const val SAF_ROOTS = "roots"
    }
}

object DataActionChangeClassifier {
    fun eventType(
        sourcePrefix: String,
        previousSize: Long?,
        previousLastModified: Long?,
        currentSize: Long,
        currentLastModified: Long,
        inventoryInitialized: Boolean
    ): String? =
        when {
            previousSize == null || previousLastModified == null ->
                if (inventoryInitialized) "${sourcePrefix}_file_created" else "${sourcePrefix}_file_seen"
            previousSize != currentSize || previousLastModified != currentLastModified -> "${sourcePrefix}_file_modified"
            else -> null
        }
}
