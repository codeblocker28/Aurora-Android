package dev.aurora.player.data.library

import android.content.Context
import android.content.ContentUris
import android.provider.MediaStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Ignore
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val mediaStoreId: Long, val uri: String, val title: String, val artist: String,
    val album: String, val albumId: Long = 0, val durationMs: Long, val mimeType: String?, val modifiedSeconds: Long,
    val isFavorite: Boolean = false, val lastPlayedAt: Long? = null,
    val fileSizeBytes: Long? = null, val sampleRateHz: Int? = null, val bitDepth: Int? = null,
    val channels: Int? = null, val averageBitrate: Long? = null, val embeddedArtworkUri: String? = null,
    val metadataScannedModified: Long? = null
) {
    @get:Ignore val artworkUri: String? get() = albumId.takeIf { it > 0 }?.let {
        ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, it).toString()
    } ?: embeddedArtworkUri
}
@Dao interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE") fun observeAll(): Flow<List<TrackEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(item: TrackEntity)
    @Query("UPDATE tracks SET uri = :uri, title = :title, artist = :artist, album = :album, albumId = :albumId, durationMs = :durationMs, mimeType = :mimeType, modifiedSeconds = :modifiedSeconds WHERE mediaStoreId = :id")
    suspend fun updateLibraryFields(id: Long, uri: String, title: String, artist: String, album: String, albumId: Long, durationMs: Long, mimeType: String?, modifiedSeconds: Long)
    @Transaction suspend fun upsertLibrary(items: List<TrackEntity>) {
        items.forEach { item ->
            val existing = find(item.mediaStoreId)
            val unchanged = existing != null && item.modifiedSeconds > 0 && existing.metadataScannedModified == item.modifiedSeconds
            insertIgnore(item)
            updateLibraryFields(item.mediaStoreId, item.uri,
                if (unchanged && item.title == "Untitled") existing!!.title else item.title,
                if (unchanged && item.artist in setOf("Unknown artist", "<unknown>")) existing!!.artist else item.artist,
                if (unchanged && item.album in setOf("Unknown album", "<unknown>")) existing!!.album else item.album,
                item.albumId, if (unchanged && item.durationMs <= 0) existing!!.durationMs else item.durationMs,
                if (unchanged && existing!!.mimeType == "audio/flac") existing.mimeType else item.mimeType, item.modifiedSeconds)
        }
    }
    @Query("UPDATE tracks SET fileSizeBytes = :size, sampleRateHz = :rate, bitDepth = :bits, channels = :channels, averageBitrate = :bitrate, embeddedArtworkUri = :artwork, metadataScannedModified = :modified WHERE mediaStoreId = :id")
    suspend fun updateMetadata(id: Long, size: Long?, rate: Int?, bits: Int?, channels: Int?, bitrate: Long?, artwork: String?, modified: Long?)
    @Query("SELECT mediaStoreId FROM tracks") suspend fun mediaStoreIds(): List<Long>
    @Query("SELECT * FROM tracks WHERE mediaStoreId = :id") suspend fun find(id: Long): TrackEntity?
    @Query("UPDATE playlist_entries SET trackId = :newId WHERE trackId = :oldId") suspend fun reassignPlaylistEntries(oldId: Long, newId: Long)
    @Query("UPDATE tracks SET isFavorite = :favorite, lastPlayedAt = :played WHERE mediaStoreId = :id") suspend fun restoreUserFields(id: Long, favorite: Boolean, played: Long?)
    @Transaction suspend fun promoteFolderTrack(oldId: Long, track: TrackEntity) {
        val old = find(oldId)
        insertIgnore(track)
        val target = find(track.mediaStoreId)
        if (old != null && oldId != track.mediaStoreId) {
            restoreUserFields(track.mediaStoreId, old.isFavorite || target?.isFavorite == true, listOfNotNull(old.lastPlayedAt, target?.lastPlayedAt).maxOrNull())
            reassignPlaylistEntries(oldId, track.mediaStoreId)
            deleteById(oldId)
        }
        updateLibraryFields(track.mediaStoreId, track.uri, track.title,
            if (track.artist == "Unknown artist") target?.artist ?: track.artist else track.artist,
            if (track.album == "Unknown album") target?.album ?: track.album else track.album,
            target?.albumId?.takeIf { it > 0 } ?: track.albumId, track.durationMs.takeIf { it > 0 } ?: target?.durationMs ?: 0, track.mimeType, track.modifiedSeconds)
        if (track.metadataScannedModified != null) updateMetadata(track.mediaStoreId, track.fileSizeBytes, track.sampleRateHz, track.bitDepth, track.channels, track.averageBitrate, track.embeddedArtworkUri, track.metadataScannedModified)
        else if (old != null && oldId != track.mediaStoreId && target?.metadataScannedModified == null) updateMetadata(track.mediaStoreId, old.fileSizeBytes, old.sampleRateHz, old.bitDepth, old.channels, old.averageBitrate, old.embeddedArtworkUri, old.metadataScannedModified)
    }
    @Query("DELETE FROM tracks WHERE mediaStoreId = :id") suspend fun deleteById(id: Long)
    @Query("UPDATE tracks SET isFavorite = NOT isFavorite WHERE mediaStoreId = :id") suspend fun toggleFavorite(id: Long)
    @Query("UPDATE tracks SET lastPlayedAt = :whenMs WHERE mediaStoreId = :id") suspend fun markPlayed(id: Long, whenMs: Long)
}
@Entity(tableName = "playlists")
data class PlaylistEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(tableName = "playlist_entries", foreignKeys = [ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE)], indices = [Index("playlistId")])
data class PlaylistEntryEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val playlistId: Long, val trackId: Long, val position: Long)

@Dao abstract class PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE, id") abstract fun observePlaylists(): Flow<List<PlaylistEntity>>
    @Query("SELECT * FROM playlist_entries ORDER BY playlistId, position, id") abstract fun observeEntries(): Flow<List<PlaylistEntryEntity>>
    @Query("SELECT * FROM playlist_entries WHERE playlistId = :playlistId ORDER BY position, id") abstract suspend fun entries(playlistId: Long): List<PlaylistEntryEntity>
    @Insert abstract suspend fun insertPlaylist(playlist: PlaylistEntity): Long
    @Insert abstract suspend fun insertEntries(entries: List<PlaylistEntryEntity>)
    @Query("UPDATE playlists SET name = :name WHERE id = :id") abstract suspend fun rename(id: Long, name: String)
    @Query("DELETE FROM playlists WHERE id = :id") abstract suspend fun delete(id: Long)
    @Query("DELETE FROM playlist_entries WHERE id = :id AND playlistId = :playlistId") abstract suspend fun remove(playlistId: Long, id: Long)
    @Query("UPDATE playlist_entries SET position = :position WHERE id = :id AND playlistId = :playlistId") abstract suspend fun setPosition(playlistId: Long, id: Long, position: Long)
    @Transaction open suspend fun append(playlistId: Long, trackIds: List<Long>) {
        val start = (entries(playlistId).maxOfOrNull { it.position } ?: -1L) + 1
        insertEntries(trackIds.mapIndexed { index, id -> PlaylistEntryEntity(playlistId = playlistId, trackId = id, position = start + index) })
    }
    @Transaction open suspend fun move(playlistId: Long, entryId: Long, delta: Int) {
        val all = entries(playlistId).toMutableList(); val from = all.indexOfFirst { it.id == entryId }; val to = from + delta
        if (from < 0 || to !in all.indices) return
        val entry = all.removeAt(from); all.add(to, entry)
        all.forEachIndexed { index, item -> setPosition(playlistId, item.id, index.toLong()) }
    }
}
@Database(entities = [TrackEntity::class, PlaylistEntity::class, PlaylistEntryEntity::class], version = 4, exportSchema = false)
abstract class AuroraDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE tracks ADD COLUMN albumId INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)")
                database.execSQL("CREATE TABLE IF NOT EXISTS `playlist_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, `position` INTEGER NOT NULL, FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_entries_playlistId` ON `playlist_entries` (`playlistId`)")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                listOf("fileSizeBytes INTEGER", "sampleRateHz INTEGER", "bitDepth INTEGER", "channels INTEGER", "averageBitrate INTEGER", "embeddedArtworkUri TEXT", "metadataScannedModified INTEGER").forEach { database.execSQL("ALTER TABLE tracks ADD COLUMN $it") }
            }
        }
        fun create(context: Context) = Room.databaseBuilder(context, AuroraDatabase::class.java, "aurora.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }
}
