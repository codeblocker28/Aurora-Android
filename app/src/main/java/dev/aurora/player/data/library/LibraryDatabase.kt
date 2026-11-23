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
    val isFavorite: Boolean = false, val lastPlayedAt: Long? = null
) {
    @get:Ignore val artworkUri: String? get() = albumId.takeIf { it > 0 }?.let {
        ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, it).toString()
    }
}
@Dao interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE") fun observeAll(): Flow<List<TrackEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(item: TrackEntity)
    @Query("UPDATE tracks SET uri = :uri, title = :title, artist = :artist, album = :album, albumId = :albumId, durationMs = :durationMs, mimeType = :mimeType, modifiedSeconds = :modifiedSeconds WHERE mediaStoreId = :id")
    suspend fun updateLibraryFields(id: Long, uri: String, title: String, artist: String, album: String, albumId: Long, durationMs: Long, mimeType: String?, modifiedSeconds: Long)
    @Transaction suspend fun upsertLibrary(items: List<TrackEntity>) {
        items.forEach { item ->
            insertIgnore(item)
            updateLibraryFields(item.mediaStoreId, item.uri, item.title, item.artist, item.album, item.albumId, item.durationMs, item.mimeType, item.modifiedSeconds)
        }
    }
    @Query("SELECT mediaStoreId FROM tracks") suspend fun mediaStoreIds(): List<Long>
    @Query("DELETE FROM tracks WHERE mediaStoreId = :id") suspend fun deleteById(id: Long)
    @Query("UPDATE tracks SET isFavorite = NOT isFavorite WHERE mediaStoreId = :id") suspend fun toggleFavorite(id: Long)
}
@Database(entities = [TrackEntity::class], version = 2, exportSchema = false)
abstract class AuroraDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE tracks ADD COLUMN albumId INTEGER NOT NULL DEFAULT 0")
            }
        }
        fun create(context: Context) = Room.databaseBuilder(context, AuroraDatabase::class.java, "aurora.db")
            .addMigrations(MIGRATION_1_2)
            .build()
    }
}
