package dev.aurora.player.data.library

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException

data class FolderNode(val id: String, val name: String, val parent: String?, val trackIds: Set<Long> = emptySet())

data class FolderSettings(val scanDevice: Boolean = true, val recursive: Boolean = true, val autoRefresh: Boolean = false, val minimumSeconds: Int = 0)

/** SAF grants and folder list are persisted independently from the Room music records. */
class FolderLibrary(
    private val context: Context,
    private val dao: TrackDao,
    private val readAudio: (Uri) -> TrackEntity = { ExternalAudioReader(context).read(it) },
    private val matchMedia: ((Uri, Uri, String) -> Pair<Long, Uri>?)? = null
) {
    private val resolver = context.contentResolver
    private val prefs = context.getSharedPreferences("library_folders", Context.MODE_PRIVATE)
    private val mutableFolders = MutableStateFlow(prefs.getStringSet("trees", emptySet())!!.sorted())
    val folders = mutableFolders.asStateFlow()
    private val mutableStatus = MutableStateFlow("")
    val status = mutableStatus.asStateFlow()
    private val mutableSettings = MutableStateFlow(FolderSettings(prefs.getBoolean("device", true), prefs.getBoolean("recursive", true), prefs.getBoolean("auto", false), prefs.getInt("minimum", 0)))
    val settings = mutableSettings.asStateFlow()
    private fun key(tree: String) = "members:" + externalTrackId(tree)
    private fun identityKey(uri: Uri, documentId: String) = "identity:" + externalTrackId("${uri.authority}:$documentId")
    private fun nodesKey(tree: String) = "nodes:" + externalTrackId(tree)
    private fun readNodes(tree: String): List<FolderNode> = runCatching {
        val json = org.json.JSONArray(prefs.getString(nodesKey(tree), "[]"))
        (0 until json.length()).map { index ->
            val node = json.getJSONObject(index); val ids = node.getJSONArray("tracks")
            FolderNode(node.getString("id"), node.getString("name"), node.optString("parent").takeIf { it.isNotEmpty() }, (0 until ids.length()).map { ids.getLong(it) }.toSet())
        }
    }.getOrDefault(emptyList())
    private fun writeNodes(tree: String, nodes: List<FolderNode>) {
        val json = org.json.JSONArray()
        nodes.forEach { node -> json.put(org.json.JSONObject().put("id", node.id).put("name", node.name).put("parent", node.parent ?: "").put("tracks", org.json.JSONArray(node.trackIds.toList()))) }
        prefs.edit().putString(nodesKey(tree), json.toString()).apply()
    }
    private val mutableNodes = MutableStateFlow(mutableFolders.value.associateWith(::readNodes))
    val nodes = mutableNodes.asStateFlow()
    private fun memberMap() = mutableFolders.value.associateWith { tree -> prefs.getStringSet(key(tree), emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet() }
    private val mutableMemberMap = MutableStateFlow(memberMap())
    val memberFolders = mutableMemberMap.asStateFlow()
    private val mutableMembers = MutableStateFlow(mutableMemberMap.value.values.flatten().toSet())
    val members = mutableMembers.asStateFlow()
    private val mutableDeviceIds = MutableStateFlow(if (prefs.getBoolean("device_indexed", false)) prefs.getStringSet("device_ids", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet() else null)
    val deviceIds = mutableDeviceIds.asStateFlow()
    fun recordDeviceIds(ids: Set<Long>) {
        prefs.edit().putStringSet("device_ids", ids.map(Long::toString).toSet()).putBoolean("device_indexed", true).apply()
        mutableDeviceIds.value = ids
    }
    private fun publishMembers() { mutableMemberMap.value = memberMap(); mutableMembers.value = mutableMemberMap.value.values.flatten().toSet() }
    fun configure(value: FolderSettings) {
        prefs.edit().putBoolean("device", value.scanDevice).putBoolean("recursive", value.recursive).putBoolean("auto", value.autoRefresh).putInt("minimum", value.minimumSeconds).apply()
        mutableSettings.value = value
    }

    fun add(tree: Uri) {
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val updated = (mutableFolders.value + tree.toString()).distinct().sorted()
        prefs.edit().putStringSet("trees", updated.toSet()).apply()
        mutableFolders.value = updated
        mutableNodes.value = updated.associateWith(::readNodes)
    }
    fun remove(tree: String) {
        val updated = mutableFolders.value - tree
        prefs.edit().putStringSet("trees", updated.toSet()).remove(key(tree)).remove(nodesKey(tree)).apply()
        mutableFolders.value = updated
        mutableNodes.value = updated.associateWith(::readNodes)
        publishMembers()
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(tree), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun beginScan() { mutableStatus.value = "Scanning library…" }
    fun scanFailed() { mutableStatus.value = "Scan failed. Check audio permission and folder access." }
    suspend fun scan(deviceCount: Int = 0) {
        mutableStatus.value = "Scanning selected folders…"
        var count = 0
        val recursive = mutableSettings.value.recursive
        val failures = mutableListOf<String>()
        for (value in mutableFolders.value) {
            val tree = Uri.parse(value)
            try {
                val previousIds = prefs.getStringSet(key(value), emptySet()).orEmpty().toSet()
                val foundIds = mutableSetOf<String>()
                var folderHadErrors = false
                if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission }) throw IOException("Folder permission was revoked")
                val pending = ArrayDeque<String>()
                val rootId = DocumentsContract.getTreeDocumentId(tree)
                val nodes = linkedMapOf(rootId to FolderNode(rootId, rootId.substringAfterLast('/').substringAfterLast(':' ).ifBlank { "Storage" }, null))
                pending.add(rootId)
                val visited = HashSet<String>()
                while (pending.isNotEmpty()) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val parent = pending.removeFirst()
                    if (!visited.add(parent)) continue
                    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
                    val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val cursor = resolver.query(children, projection, null, null, null) ?: throw IOException("Folder is unavailable")
                    cursor.use {
                        while (it.moveToNext()) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            val id = it.getString(0) ?: continue
                            val mime = it.getString(2) ?: ""
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                if (recursive) { nodes.putIfAbsent(id, FolderNode(id, it.getString(1) ?: "Folder", parent)); pending.add(id) }
                                continue
                            }
                            if (!mime.startsWith("audio/") && !it.getString(1).orEmpty().substringAfterLast('.', "").lowercase().let { ext -> ext in setOf("flac", "alac", "m4a", "wav", "mp3", "aac", "ogg", "opus") }) continue
                            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                            try {
                                val oldId = externalTrackId("${uri.authority}:$id")
                                val indexed = if (matchMedia == null) indexedMedia(tree, uri, id) else matchMedia.invoke(tree, uri, id)?.let { IndexedMedia(it.first, it.second) }
                                val modified = it.getLong(3) / 1000
                                val existing = dao.find(indexed?.id ?: oldId) ?: dao.find(oldId)
                                val found = if (modified > 0 && existing?.metadataScannedModified == modified) {
                                    existing.copy(mediaStoreId = indexed?.id ?: oldId, uri = (indexed?.uri ?: uri).toString())
                                } else readAudio(uri).copy(mediaStoreId = indexed?.id ?: oldId, uri = (indexed?.uri ?: uri).toString(), modifiedSeconds = modified, metadataScannedModified = modified)
                                dao.promoteFolderTrack(oldId, found)
                                prefs.edit().putLong(identityKey(uri, id), found.mediaStoreId).apply()
                                foundIds.remove(oldId.toString())
                                foundIds.add(found.mediaStoreId.toString())
                                nodes[parent]?.let { node -> nodes[parent] = node.copy(trackIds = node.trackIds + found.mediaStoreId) }
                                count++
                                if (count % 10 == 0) mutableStatus.value = "Scanning selected folders: $count files"
                            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
                            catch (error: Exception) { folderHadErrors = true; failures.add(error.message ?: "File unavailable") }
                        }
                    }
                }
                if (folderHadErrors) foundIds.addAll(previousIds)
                prefs.edit().putStringSet(key(value), foundIds).apply()
                if (folderHadErrors) readNodes(value).forEach { previous ->
                    val current = nodes[previous.id]
                    nodes[previous.id] = if (current == null) previous else current.copy(trackIds = current.trackIds + previous.trackIds)
                }
                writeNodes(value, nodes.values.toList())
                mutableNodes.value = mutableFolders.value.associateWith(::readNodes)
                publishMembers()
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (error: Exception) { failures.add(error.message ?: "Folder unavailable") }
        }
        mutableStatus.value = "Scanned $deviceCount device tracks and $count folder files" + if (failures.isEmpty()) "" else "; ${failures.size} unavailable or unsupported. Check folder access."
    }

    /** Only import when identity can be compared against MediaStore without guessing. */
    private data class IndexedMedia(val id: Long, val uri: Uri)
    private fun indexedMedia(tree: Uri, uri: Uri, documentId: String): IndexedMedia? {
        val permission = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            if (mutableSettings.value.scanDevice) throw IOException("Audio permission is needed to reconcile the device library")
            val key = identityKey(uri, documentId)
            return if (prefs.contains(key)) IndexedMedia(prefs.getLong(key, 0), uri) else null
        }
        val media = runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
        if (media != null) return IndexedMedia(runCatching { ContentUris.parseId(media) }.getOrNull() ?: throw IOException("Cannot identify media item"), media)
        if (tree.authority != "com.android.externalstorage.documents") throw IOException("Folder provider cannot be matched safely")
        val parts = documentId.split(':', limit = 2)
        if (parts.size != 2 || parts[1].split('/').any { it == ".." }) throw IOException("Unsupported storage document")
        val root = if (parts[0].equals("primary", true)) Environment.getExternalStorageDirectory()
            else if (parts[0].matches(Regex("[0-9a-fA-F]{4}-[0-9a-fA-F]{4}"))) File("/storage", parts[0])
            else throw IOException("Unsupported storage volume")
        val path = File(root, parts[1]).absolutePath
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val cursor = resolver.query(collection, arrayOf(MediaStore.Audio.Media._ID), "${MediaStore.Audio.Media.DATA} = ?", arrayOf(path), null) ?: throw IOException("MediaStore identity unavailable")
        return cursor.use { if (it.moveToFirst()) it.getLong(0).let { id -> IndexedMedia(id, ContentUris.withAppendedId(collection, id)) } else null }
    }
}
