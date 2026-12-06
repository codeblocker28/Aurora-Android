package dev.aurora.player.data.library

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class MediaStoreLibraryRepository(private val context: Context, private val dao: TrackDao) {
    val folders = FolderLibrary(context, dao)
    private val scanMutex = kotlinx.coroutines.sync.Mutex()
    fun tracks(): Flow<List<TrackEntity>> = kotlinx.coroutines.flow.combine(dao.observeAll(), folders.settings, folders.members, folders.deviceIds) { tracks, settings, members, deviceIds ->
        tracks.filter { ((settings.scanDevice && it.mediaStoreId >= 0 && (deviceIds == null || it.mediaStoreId in deviceIds)) || it.mediaStoreId in members) && (settings.minimumSeconds == 0 || it.durationMs >= settings.minimumSeconds * 1000L) }
    }
    fun changes(): Flow<Unit> = kotlinx.coroutines.flow.callbackFlow {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }
    suspend fun toggleFavorite(id: Long) = dao.toggleFavorite(id)
    suspend fun markPlayed(id: Long, whenMs: Long) = dao.markPlayed(id, whenMs)
    suspend fun scan() = withContext(Dispatchers.IO) { scanMutex.lock(); try {
        folders.beginScan()
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.DATE_MODIFIED)
        val scanDevice = folders.settings.value.scanDevice
        val tracks = if (!scanDevice) emptyList() else buildList {
            val cursor = context.contentResolver.query(collection, projection, "${MediaStore.Audio.Media.IS_MUSIC}!=0", null, "${MediaStore.Audio.Media.TITLE} ASC")
                ?: throw java.io.IOException("MediaStore query did not return a cursor")
            cursor.use { cursor ->
                val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val album = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val mime = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val modified = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(id)
                    add(TrackEntity(mediaId, ContentUris.withAppendedId(collection, mediaId).toString(), cursor.getString(title) ?: "Untitled",
                        cursor.getString(artist) ?: "Unknown artist", cursor.getString(album) ?: "Unknown album", cursor.getLong(albumId), cursor.getLong(duration), cursor.getString(mime), cursor.getLong(modified)))
                }
            }
        }
        val needsMetadata = tracks.filter { item ->
            val saved = dao.find(item.mediaStoreId)
            item.modifiedSeconds <= 0 || saved?.metadataScannedModified != item.modifiedSeconds
        }
        dao.upsertLibrary(tracks)
        for (track in needsMetadata) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            try {
                val metadata = ExternalAudioReader(context).read(android.net.Uri.parse(track.uri))
                dao.updateLibraryFields(track.mediaStoreId, track.uri,
                    if (track.title == "Untitled") metadata.title else track.title,
                    if (track.artist == "Unknown artist" || track.artist == "<unknown>") metadata.artist else track.artist,
                    if (track.album == "Unknown album" || track.album == "<unknown>") metadata.album else track.album,
                    track.albumId, track.durationMs.takeIf { it > 0 } ?: metadata.durationMs,
                    if (metadata.mimeType == "audio/flac") metadata.mimeType else track.mimeType ?: metadata.mimeType, track.modifiedSeconds)
                dao.updateMetadata(track.mediaStoreId, metadata.fileSizeBytes, metadata.sampleRateHz, metadata.bitDepth, metadata.channels, metadata.averageBitrate, metadata.embeddedArtworkUri, track.modifiedSeconds)
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) { android.util.Log.w("AURORA_AUDIO", "Unable to read audio metadata", error) }
        }
        if (scanDevice) folders.recordDeviceIds(tracks.map { it.mediaStoreId }.toSet())
        // Keep missing rows so removable storage and transient scan failures never erase
        // favorites or playlist identity. Availability reconciliation is a separate step.
        folders.scan(tracks.size)
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (error: Exception) { folders.scanFailed(); throw error }
    finally { scanMutex.unlock() } }
}
