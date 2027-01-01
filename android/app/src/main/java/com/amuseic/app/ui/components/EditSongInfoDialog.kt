package com.amuseic.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amuseic.app.bridge.SongTagsUi
import java.io.File

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditSongInfoDialog(
    tags: SongTagsUi?,
    loading: Boolean,
    saving: Boolean,
    error: String,
    customLyrics: String = "",
    customLyricsLoading: Boolean = false,
    customLyricsSaving: Boolean = false,
    artworkUploading: Boolean = false,
    onLoadCustomLyrics: () -> Unit = {},
    onSaveCustomLyrics: (String) -> Unit = {},
    onUploadArtwork: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (SongTagsUi) -> Unit,
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) } // 0=Details, 1=Lyrics, 2=Cover
    var title by remember(tags) { mutableStateOf(tags?.title.orEmpty()) }
    var artist by remember(tags) { mutableStateOf(tags?.artist.orEmpty()) }
    var album by remember(tags) { mutableStateOf(tags?.album.orEmpty()) }
    var albumArtist by remember(tags) { mutableStateOf(tags?.albumArtist.orEmpty()) }
    var genre by remember(tags) { mutableStateOf(tags?.genre.orEmpty()) }
    var composer by remember(tags) { mutableStateOf(tags?.composer.orEmpty()) }
    var comment by remember(tags) { mutableStateOf(tags?.comment.orEmpty()) }
    var year by remember(tags) { mutableStateOf(tags?.year?.takeIf { it > 0 }?.toString().orEmpty()) }
    var trackNumber by remember(tags) { mutableStateOf(tags?.trackNumber?.takeIf { it > 0 }?.toString().orEmpty()) }
    var trackCount by remember(tags) { mutableStateOf(tags?.trackCount?.takeIf { it > 0 }?.toString().orEmpty()) }
    var discNumber by remember(tags) { mutableStateOf(tags?.discNumber?.takeIf { it > 0 }?.toString().orEmpty()) }
    var discCount by remember(tags) { mutableStateOf(tags?.discCount?.takeIf { it > 0 }?.toString().orEmpty()) }
    var compilation by remember(tags) { mutableStateOf(tags?.compilation ?: false) }

    var lyricsDraft by remember(customLyrics) { mutableStateOf(customLyrics) }
    var lyricsRequested by remember { mutableStateOf(false) }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var selectedImagePath by remember { mutableStateOf("") }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            selectedImageUri = uri
            runCatching {
                val outFile = File(context.cacheDir, "amuseic_cover_${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                if (outFile.exists() && outFile.length() > 0L) {
                    selectedImagePath = outFile.absolutePath
                }
            }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 1 && !lyricsRequested) {
            lyricsRequested = true
            onLoadCustomLyrics()
        }
    }

    val anyBusy = saving || customLyricsSaving || artworkUploading

    AlertDialog(
        onDismissRequest = { if (!anyBusy) onDismiss() },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Edit Song Info",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
                ExpressiveConnectedButtonGroup(
                    options = listOf(0 to "Details", 1 to "Lyrics", 2 to "Cover"),
                    selected = activeTab,
                    onSelect = { activeTab = it },
                    height = 38.dp,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (error.isNotBlank()) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                when (activeTab) {
                    0 -> {
                        if (loading && tags == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                ExpressiveLoadingIndicator(modifier = Modifier.size(36.dp), contained = true)
                            }
                        } else if (tags != null) {
                            OutlinedButton(
                                onClick = {
                                    title = toTitleCase(title)
                                    artist = toTitleCase(artist)
                                    album = toTitleCase(album)
                                    albumArtist = toTitleCase(albumArtist)
                                },
                                enabled = !saving,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Apply Title Case")
                            }
                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it },
                                label = { Text("Song Title") },
                                singleLine = true,
                                enabled = !saving,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = artist,
                                onValueChange = { artist = it },
                                label = { Text("Artist") },
                                singleLine = true,
                                enabled = !saving,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = album,
                                onValueChange = { album = it },
                                label = { Text("Album") },
                                singleLine = true,
                                enabled = !saving,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = albumArtist,
                                onValueChange = { albumArtist = it },
                                label = { Text("Album Artist") },
                                singleLine = true,
                                enabled = !saving,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = genre,
                                    onValueChange = { genre = it },
                                    label = { Text("Genre") },
                                    singleLine = true,
                                    enabled = !saving,
                                    modifier = Modifier.weight(1.4f),
                                )
                                OutlinedTextField(
                                    value = year,
                                    onValueChange = { year = it.filter(Char::isDigit).take(4) },
                                    label = { Text("Year") },
                                    singleLine = true,
                                    enabled = !saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(0.8f),
                                )
                            }
                            OutlinedTextField(
                                value = composer,
                                onValueChange = { composer = it },
                                label = { Text("Composer") },
                                singleLine = true,
                                enabled = !saving,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = trackNumber,
                                    onValueChange = { trackNumber = it.filter(Char::isDigit).take(4) },
                                    label = { Text("Track #") },
                                    singleLine = true,
                                    enabled = !saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = trackCount,
                                    onValueChange = { trackCount = it.filter(Char::isDigit).take(4) },
                                    label = { Text("of Tracks") },
                                    singleLine = true,
                                    enabled = !saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = discNumber,
                                    onValueChange = { discNumber = it.filter(Char::isDigit).take(3) },
                                    label = { Text("Disc #") },
                                    singleLine = true,
                                    enabled = !saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = discCount,
                                    onValueChange = { discCount = it.filter(Char::isDigit).take(3) },
                                    label = { Text("of Discs") },
                                    singleLine = true,
                                    enabled = !saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            OutlinedTextField(
                                value = comment,
                                onValueChange = { comment = it },
                                label = { Text("Comment") },
                                maxLines = 3,
                                enabled = !saving,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Compilation",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                ExpressiveSwitch(
                                    checked = compilation,
                                    onCheckedChange = { compilation = it },
                                    enabled = !saving,
                                )
                            }
                        }
                    }

                    1 -> {
                        if (customLyricsLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                ExpressiveLoadingIndicator(modifier = Modifier.size(36.dp), contained = true)
                            }
                        } else {
                            Text(
                                text = "Custom Lyrics (synced to iCloud Music Library)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = lyricsDraft,
                                onValueChange = { lyricsDraft = it },
                                label = { Text("Lyrics") },
                                minLines = 8,
                                maxLines = 16,
                                enabled = !customLyricsSaving,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    2 -> {
                        Text(
                            text = "Upload custom cover artwork for this library song.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (selectedImageUri != null) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                AsyncImage(
                                    model = selectedImageUri,
                                    contentDescription = "Selected artwork",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(180.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        OutlinedButton(
                            onClick = { imagePickerLauncher.launch("image/*") },
                            enabled = !artworkUploading,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (selectedImageUri == null) "Choose Image" else "Choose Different Image")
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (activeTab) {
                0 -> {
                    Button(
                        onClick = {
                            onSave(
                                SongTagsUi(
                                    title = title.trim(),
                                    artist = artist.trim(),
                                    album = album.trim(),
                                    albumArtist = albumArtist.trim(),
                                    genre = genre.trim(),
                                    composer = composer.trim(),
                                    comment = comment.trim(),
                                    year = year.toIntOrNull() ?: 0,
                                    trackNumber = trackNumber.toIntOrNull() ?: 0,
                                    trackCount = trackCount.toIntOrNull() ?: 0,
                                    discNumber = discNumber.toIntOrNull() ?: 0,
                                    discCount = discCount.toIntOrNull() ?: 0,
                                    compilation = compilation,
                                ),
                            )
                        },
                        enabled = !loading && !saving && tags != null,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(if (saving) "Saving..." else "Save")
                    }
                }
                1 -> {
                    Button(
                        onClick = { onSaveCustomLyrics(lyricsDraft) },
                        enabled = !customLyricsLoading && !customLyricsSaving,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(if (customLyricsSaving) "Saving..." else "Save Lyrics")
                    }
                }
                2 -> {
                    Button(
                        onClick = { onUploadArtwork(selectedImagePath) },
                        enabled = selectedImagePath.isNotBlank() && !artworkUploading,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(if (artworkUploading) "Uploading..." else "Upload Cover")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !anyBusy,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Cancel")
            }
        },
    )
}

private fun toTitleCase(input: String): String {
    val smallWords = setOf("a", "an", "and", "as", "at", "but", "by", "for", "if", "in", "nor", "of", "on", "or", "per", "the", "to", "vs", "via")
    val words = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.mapIndexed { idx, w ->
        val lower = w.lowercase()
        if (idx > 0 && idx < words.lastIndex && lower in smallWords) {
            lower
        } else {
            lower.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
        }
    }.joinToString(" ")
}
