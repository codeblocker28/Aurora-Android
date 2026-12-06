package dev.aurora.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.aurora.player.data.library.TrackEntity

@Composable internal fun AddSongsDialog(tracks: List<TrackEntity>, shuffle: Boolean, dismiss: () -> Unit, add: (List<TrackEntity>) -> Unit) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Add songs") }, text = {
        Column {
            if (shuffle) Text("Turn off shuffle to edit the queue.")
            OutlinedTextField(query, { query = it }, label = { Text("Search music") }, singleLine = true)
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(LibraryDiscovery.search(tracks, query), key = { it.mediaStoreId }) { track ->
                    Row(Modifier.fillMaxWidth().clickable { selected = if (track.mediaStoreId in selected) selected - track.mediaStoreId else selected + track.mediaStoreId }) {
                        Checkbox(track.mediaStoreId in selected, onCheckedChange = { selected = if (it) selected + track.mediaStoreId else selected - track.mediaStoreId })
                        Column { Text(track.title, maxLines = 1); Text(track.artist, maxLines = 1, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { add(tracks.filter { it.mediaStoreId in selected }) }, enabled = selected.isNotEmpty() && !shuffle) { Text("Add") } }, dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
