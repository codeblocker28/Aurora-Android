package dev.aurora.player.ui

import dev.aurora.player.data.library.TrackEntity

internal enum class LibrarySort(val label: String) { TITLE("Title"), ARTIST("Artist"), ALBUM("Album"), DURATION("Duration"), MODIFIED("Recently modified") }
internal object LibraryDiscovery {
    fun search(tracks: List<TrackEntity>, query: String): List<TrackEntity> = tracks.filter {
        it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
    }
    fun sort(tracks: List<TrackEntity>, order: LibrarySort): List<TrackEntity> = when (order) {
        LibrarySort.TITLE -> tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        LibrarySort.ARTIST -> tracks.sortedWith(compareBy<TrackEntity, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        LibrarySort.ALBUM -> tracks.sortedWith(compareBy<TrackEntity, String>(String.CASE_INSENSITIVE_ORDER) { it.album }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        LibrarySort.DURATION -> tracks.sortedBy { it.durationMs }
        LibrarySort.MODIFIED -> tracks.sortedByDescending { it.modifiedSeconds }
    }
    fun albums(tracks: List<TrackEntity>) = tracks.groupBy { it.albumId.takeIf { id -> id > 0 }?.let { id -> "id:$id" } ?: "name:${it.album.lowercase()}:${it.artist.lowercase()}" }.values.toList()
    fun artists(tracks: List<TrackEntity>) = tracks.groupBy { it.artist.lowercase() }.values.toList()
}
