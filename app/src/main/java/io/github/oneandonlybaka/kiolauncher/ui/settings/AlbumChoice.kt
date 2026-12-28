// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.photos.PhotoAlbum
import io.github.oneandonlybaka.kiolauncher.photos.PhotoUploads
import io.github.oneandonlybaka.kiolauncher.setup.PhotoPage

/** Looks through Home Assistant's media for a folder with photos. Not a dialog: that would lie above the lock screen. */
@Composable
internal fun AlbumChoice(album: PhotoAlbum, onCancel: () -> Unit, onUse: (String) -> Unit) {
    // The folders on the way here; the first is the list of all sources.
    var way by remember { mutableStateOf(listOf("")) }
    var opened by remember { mutableStateOf<PhotoAlbum.Opened?>(null) }
    val inSight = remember { BringIntoViewRequester() }
    LaunchedEffect(way) {
        opened = null
        opened = album.open(way.last())
        // Below the edge of a small display nothing would seem to have happened.
        inSight.bringIntoView()
    }
    val page = opened?.page
    val id = way.last()
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().bringIntoViewRequester(inSight)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (id.isEmpty()) "Home Assistant" else page?.title.orEmpty(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val now = opened
            when {
                now == null -> Hint(stringResource(R.string.music_loading))
                page == null -> Text(PhotoPage.problem(LocalContext.current, now.failure), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                else -> {
                    if (id.isNotEmpty()) Hint(stringResource(R.string.photo_album_count, page.photos))
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                        items(page.folders) { folder ->
                            Text(
                                folder.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth().clickable { way = way + folder.id }.padding(vertical = 14.dp),
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (page != null && id.isNotEmpty()) {
                    Button(onClick = {
                        album.remember(id, page.title)
                        onUse(id)
                    }) { Text(stringResource(R.string.photo_album_use)) }
                }
                if (way.size > 1) OutlinedButton(onClick = { way = way.dropLast(1) }) { Text(stringResource(R.string.back)) }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

/** Deletes the uploaded photos once it was asked whether it should. */
@Composable
internal fun DeleteUploads(uploads: PhotoUploads, count: Int) {
    var asking by remember { mutableStateOf(false) }
    if (!asking) {
        TextButton(onClick = { asking = true }) { Text(stringResource(R.string.photo_uploads_delete)) }
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.photo_uploads_delete_question, count),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = { uploads.deleteAll() }) { Text(stringResource(R.string.photo_delete_all)) }
        TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) }
    }
}
