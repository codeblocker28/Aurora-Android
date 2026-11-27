package dev.aurora.player.ui

import dev.aurora.player.data.library.TrackEntity
import org.junit.Assert.*
import org.junit.Test

class LibraryDiscoveryTest {
    private fun track(id: Long, title: String, artist: String, album: String, duration: Long, modified: Long, albumId: Long = 0) = TrackEntity(id, "content://music/$id", title, artist, album, albumId, duration, "audio/flac", modified)
    @Test fun searchesAndGroupsLocalMetadata() {
        val tracks = listOf(track(1, "One", "Artist", "Album", 90, 1, 8), track(2, "Two", "artist", "Album", 30, 3, 8), track(3, "Three", "Else", "Other", 60, 2))
        assertEquals(2, LibraryDiscovery.search(tracks, "ALBUM").size)
        assertEquals(2, LibraryDiscovery.search(tracks, "artist").size)
        assertEquals(2, LibraryDiscovery.albums(tracks).size)
        assertEquals(2, LibraryDiscovery.artists(tracks).size)
        assertEquals(listOf(2L, 3L, 1L), LibraryDiscovery.sort(tracks, LibrarySort.DURATION).map { it.mediaStoreId })
        assertEquals(listOf(2L, 3L, 1L), LibraryDiscovery.sort(tracks, LibrarySort.MODIFIED).map { it.mediaStoreId })
    }
}
