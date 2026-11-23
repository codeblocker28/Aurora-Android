package dev.aurora.player.data.library

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class MediaStoreLibraryRepository(private val context: Context, private val dao: TrackDao) {
    fun tracks(): Flow<List<TrackEntity>> = dao.observeAll()
    suspend fun scan() = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.DATE_MODIFIED)
        val tracks = buildList {
            context.contentResolver.query(collection, projection, "${MediaStore.Audio.Media.IS_MUSIC}!=0", null, "${MediaStore.Audio.Media.TITLE} ASC")?.use { cursor ->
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
        dao.upsertLibrary(tracks)
        // Avoid a large NOT IN bind list, which fails once a sizeable library crosses SQLite's parameter limit.
        val discoveredIds = tracks.asSequence().map { it.mediaStoreId }.toHashSet()
        for (existingId in dao.mediaStoreIds()) {
            if (existingId !in discoveredIds) dao.deleteById(existingId)
        }
    }
}
