package com.fatih.photoeditor.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.fatih.photoeditor.data.GalleryPhoto
import com.fatih.photoeditor.ui.EditorUiState
import com.fatih.photoeditor.ui.theme.PP

@Composable
fun GalleryScreen(
    state: EditorUiState,
    onBack: () -> Unit,
    onPickPhoto: () -> Unit,
    onRequestAccess: () -> Unit,
    onSelectAlbum: (String?) -> Unit,
    onOpenPhoto: (GalleryPhoto) -> Unit,
) {
    val albums = remember(state.photos) {
        state.photos.groupingBy { it.album }.eachCount().toList().sortedByDescending { it.second }
    }
    val visible = remember(state.photos, state.selectedAlbum) {
        val a = state.selectedAlbum
        if (a == null) state.photos else state.photos.filter { it.album == a }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("Gallery", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onPickPhoto) { Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Photo Picker") }
        }

        if (!state.hasAccess) {
            Column(
                Modifier.fillMaxSize().padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Photo access is needed to browse your albums.", color = PP.TextDim, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onRequestAccess) { Text("Allow access") }
                OutlinedButton(onClick = onPickPhoto) { Text("Use Photo Picker instead") }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = state.selectedAlbum == null,
                        onClick = { onSelectAlbum(null) },
                        label = { Text("All · ${state.photos.size}") },
                    )
                }
                items(albums, key = { it.first }) { (album, count) ->
                    FilterChip(
                        selected = state.selectedAlbum == album,
                        onClick = { onSelectAlbum(album) },
                        label = { Text("$album · $count") },
                    )
                }
            }
            if (visible.isEmpty()) {
                Text("No photos found.", color = PP.TextDim, modifier = Modifier.padding(24.dp))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(visible, key = { it.uri.toString() }) { photo ->
                        AsyncImage(
                            model = photo.uri,
                            contentDescription = photo.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(PP.Panel)
                                .clickable { onOpenPhoto(photo) },
                        )
                    }
                }
            }
        }
    }
}
