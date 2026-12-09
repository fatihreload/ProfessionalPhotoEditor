package com.fatih.photoeditor.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.fatih.photoeditor.data.GalleryPhoto
import com.fatih.photoeditor.ui.EditorUiState
import com.fatih.photoeditor.ui.components.isLandscape
import com.fatih.photoeditor.ui.theme.PP

@Composable
fun HomeScreen(
    state: EditorUiState,
    onOpenGallery: () -> Unit,
    onPickPhoto: () -> Unit,
    onRequestAccess: () -> Unit,
    onOpenPhoto: (GalleryPhoto) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(PP.Lime),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Crop, contentDescription = null, tint = PP.OnLime) }
            Column {
                Text("PROFESSIONAL", style = MaterialTheme.typography.labelMedium, color = PP.Lime)
                Text("Photo Editor", style = MaterialTheme.typography.headlineLarge)
            }
        }
        Text(
            "Non-destructive editing. Your original photo is never changed.",
            style = MaterialTheme.typography.bodyMedium,
            color = PP.TextDim,
        )

        if (isLandscape()) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ActionCard("Browse Gallery", "Recent photos & albums", Icons.Default.PhotoLibrary, true, onOpenGallery, Modifier.weight(1f))
                ActionCard("Photo Picker", "Import with the system picker", Icons.Default.AddPhotoAlternate, false, onPickPhoto, Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ActionCard("Browse Gallery", "Recent photos & albums", Icons.Default.PhotoLibrary, true, onOpenGallery, Modifier.fillMaxWidth())
                ActionCard("Photo Picker", "Import with the system picker", Icons.Default.AddPhotoAlternate, false, onPickPhoto, Modifier.fillMaxWidth())
            }
        }

        Text("RECENT", style = MaterialTheme.typography.labelMedium, color = PP.TextDim)
        when {
            !state.hasAccess -> Surface(color = PP.Panel, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Allow photo access to see your recent photos here.", style = MaterialTheme.typography.bodyMedium, color = PP.TextDim)
                    Button(onClick = onRequestAccess) { Text("Allow access") }
                }
            }
            state.photos.isEmpty() -> Text("No photos found on this device.", color = PP.TextDim, style = MaterialTheme.typography.bodyMedium)
            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.photos.take(15), key = { it.uri.toString() }) { photo ->
                    AsyncImage(
                        model = photo.uri,
                        contentDescription = photo.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(104.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(PP.Panel)
                            .clickable { onOpenPhoto(photo) },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (primary) PP.Lime else PP.Panel
    val content = if (primary) PP.OnLime else PP.Text
    Surface(onClick = onClick, color = container, contentColor = content, shape = MaterialTheme.shapes.extraLarge, modifier = modifier) {
        Row(Modifier.padding(22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.7f))
            }
        }
    }
}
