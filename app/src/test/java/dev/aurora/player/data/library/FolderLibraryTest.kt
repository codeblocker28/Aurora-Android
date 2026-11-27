package dev.aurora.player.data.library

import android.content.Context
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import org.robolectric.shadows.ShadowContentResolver
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FolderLibraryTest {
    @Test fun settingsAndFoldersPersistAndRevokedGrantIsReported() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("library_folders", Context.MODE_PRIVATE)
        prefs.edit().clear().putStringSet("trees", setOf("content://com.android.externalstorage.documents/tree/primary%3AMusic")).commit()
        val db = Room.inMemoryDatabaseBuilder(context, AuroraDatabase::class.java).build()
        try {
            val folders = FolderLibrary(context, db.trackDao())
            val options = FolderSettings(scanDevice = false, recursive = false, autoRefresh = true, minimumSeconds = 30)
            folders.configure(options)
            folders.recordDeviceIds(setOf(7L, 12L))
            val restored = FolderLibrary(context, db.trackDao())
            assertEquals(options, restored.settings.value)
            assertEquals(setOf(7L, 12L), restored.deviceIds.value)
            assertEquals(1, restored.folders.value.size)
            restored.scan()
            assertTrue(restored.status.value.contains("unavailable"))
            restored.remove(restored.folders.value.single())
            assertTrue(FolderLibrary(context, db.trackDao()).folders.value.isEmpty())
        } finally { db.close(); prefs.edit().clear().commit() }
    }
    @Test fun recursiveScanDeduplicatesOverlappingDocumentAndKeepsIndexedTrack() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("library_folders", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri): String? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
                val columns = projection ?: emptyArray()
                return MatrixCursor(columns).apply {
                    val parent = uri.pathSegments[uri.pathSegments.size - 2]
                    if (parent == "primary:Music") {
                        addRow(arrayOf("primary:Music/Sub", "Sub", DocumentsContract.Document.MIME_TYPE_DIR, 0L))
                        addRow(arrayOf("primary:Music/Track.flac", "Track.flac", "audio/flac", 1000L))
                    } else if (parent == "primary:Music/Sub") {
                        addRow(arrayOf("primary:Music/Track.flac", "Track.flac", "audio/flac", 1000L))
                    }
                }
            }
        }
        ShadowContentResolver.registerProviderInternal("com.android.externalstorage.documents", provider)
        val db = Room.inMemoryDatabaseBuilder(context, AuroraDatabase::class.java).build()
        try {
            val tree = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")
            val stable = Uri.parse("content://media/external/audio/media/42")
            val folders = FolderLibrary(context, db.trackDao(),
                { uri -> TrackEntity(-1, uri.toString(), "Track", "Artist", "Album", durationMs = 5000, mimeType = "audio/flac", modifiedSeconds = 0) },
                { _, _, _ -> 42L to stable })
            folders.add(tree)
            folders.scan()
            assertEquals(setOf(42L), folders.members.value)
            assertEquals(listOf(42L), db.trackDao().mediaStoreIds())
            assertEquals(stable.toString(), db.trackDao().find(42)?.uri)
            val nodes = folders.nodes.value[tree.toString()].orEmpty()
            assertEquals(setOf(42L), nodes.single { it.id == "primary:Music" }.trackIds)
            assertEquals("primary:Music", nodes.single { it.id == "primary:Music/Sub" }.parent)
            assertEquals(setOf(42L), nodes.single { it.id == "primary:Music/Sub" }.trackIds)
            assertEquals(nodes, FolderLibrary(context, db.trackDao()).nodes.value[tree.toString()])
            assertTrue(folders.status.value.contains("2 folder files"))
            folders.configure(folders.settings.value.copy(scanDevice = false))
            org.robolectric.Shadows.shadowOf(context as android.app.Application).denyPermissions(android.Manifest.permission.READ_MEDIA_AUDIO)
            val offline = FolderLibrary(context, db.trackDao(), { uri -> TrackEntity(-1, uri.toString(), "Track", "Artist", "Album", durationMs = 5000, mimeType = "audio/flac", modifiedSeconds = 0) })
            offline.scan()
            assertEquals(setOf(42L), offline.members.value)
            assertTrue(db.trackDao().find(42)!!.uri.startsWith("content://com.android.externalstorage.documents/"))
            assertTrue(offline.status.value.contains("2 folder files"))
        } finally { db.close(); prefs.edit().clear().commit() }
    }

}
