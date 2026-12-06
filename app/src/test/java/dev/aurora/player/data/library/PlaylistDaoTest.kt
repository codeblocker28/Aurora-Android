package dev.aurora.player.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistDaoTest {
    @Test fun migrationPreservesTracksAndPlaylistEntriesSurviveReopen() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "playlist-migration-test.db"; context.deleteDatabase(name)
        context.openOrCreateDatabase(name, 0, null).use { db ->
            db.execSQL("CREATE TABLE tracks (mediaStoreId INTEGER NOT NULL PRIMARY KEY, uri TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, albumId INTEGER NOT NULL, durationMs INTEGER NOT NULL, mimeType TEXT, modifiedSeconds INTEGER NOT NULL, isFavorite INTEGER NOT NULL, lastPlayedAt INTEGER)")
            db.execSQL("INSERT INTO tracks VALUES (1, 'content://a', 'Song', 'Artist', 'Album', 2, 1000, 'audio/flac', 1, 1, 123)")
            db.version = 2
        }
        fun open() = Room.databaseBuilder(context, AuroraDatabase::class.java, name).addMigrations(AuroraDatabase.MIGRATION_2_3, AuroraDatabase.MIGRATION_3_4).build()
        var db = open(); val dao = db.playlistDao()
        assertEquals(1L, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM tracks WHERE isFavorite = 1 AND lastPlayedAt = 123").use { it.moveToFirst(); it.getLong(0) })
        assertNull(db.trackDao().find(1)?.bitDepth)
        db.trackDao().updateMetadata(1, 12345L, 96000, 24, 2, 987654L, "content://art/example", 3)
        db.trackDao().upsertLibrary(listOf(TrackEntity(1, "content://a", "Updated", "Artist", "Album", 2, 1000, "audio/flac", 2)))
        db.trackDao().markPlayed(1, 456)
        assertEquals(1L, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM tracks WHERE isFavorite = 1 AND lastPlayedAt = 456 AND title = 'Updated'").use { it.moveToFirst(); it.getLong(0) })
        val id = dao.insertPlaylist(PlaylistEntity(name = "Road")); dao.append(id, listOf(1, 1, 99))
        val original = dao.entries(id); assertEquals(listOf(1L, 1L, 99L), original.map { it.trackId })
        dao.move(id, original[2].id, -1); dao.remove(id, original[0].id); dao.rename(id, "Trip")
        db.close(); db = open()
        assertEquals(listOf(99L, 1L), db.playlistDao().entries(id).map { it.trackId })
        assertEquals(24, db.trackDao().find(1)?.bitDepth)
        assertEquals(96000, db.trackDao().find(1)?.sampleRateHz)
        assertEquals("content://art/example", db.trackDao().find(1)?.embeddedArtworkUri)
        db.playlistDao().delete(id); assertTrue(db.playlistDao().entries(id).isEmpty())
        db.close(); context.deleteDatabase(name); Unit
    }
    @Test fun folderTrackPromotionKeepsUserDataAndPlaylistIdentity() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AuroraDatabase::class.java).build()
        try {
            val dao = db.trackDao()
            val old = TrackEntity(-11, "content://docs/file", "Song", "Artist", "Album", durationMs = 1000, mimeType = "audio/flac", modifiedSeconds = 1, isFavorite = true, lastPlayedAt = 100)
            val indexed = old.copy(mediaStoreId = 42, uri = "content://media/42", albumId = 7, isFavorite = false, lastPlayedAt = 200)
            dao.upsertLibrary(listOf(old, indexed))
            dao.markPlayed(-11, 100); dao.markPlayed(42, 200)
            val playlist = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Favorites"))
            db.playlistDao().append(playlist, listOf(-11, -11))
            dao.promoteFolderTrack(-11, old.copy(mediaStoreId = 42))
            assertNull(dao.find(-11))
            val result = dao.find(42)!!
            assertTrue(result.isFavorite)
            assertEquals(200L, result.lastPlayedAt)
            assertEquals(7L, result.albumId)
            assertEquals(listOf(42L, 42L), db.playlistDao().entries(playlist).map { it.trackId })
        } finally { db.close() }
    }

}
