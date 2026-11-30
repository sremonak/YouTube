package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidTextButton as TextButton

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.data.*
import com.vidora.app.ui.Routes
import com.vidora.app.ui.theme.GlassAlertDialog
import kotlinx.coroutines.*

/** Document access is user-selected, bounded and off-main; importing only appends a new playlist. */
@Composable
internal fun PlaylistFileControls(nav: NavHostController, playlist: LocalPlaylist? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PlaylistFile?>(null) }
    var exportText by remember { mutableStateOf<String?>(null) }
    fun failure() = Toast.makeText(context, "Could not use this playlist file. Choose Orvixa JSON, at most 1 MiB and 1,000 videos.", Toast.LENGTH_LONG).show()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = exportText
        exportText = null
        if (uri != null && text != null) scope.launch {
            busy = true
            try {
                runInterruptible(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot write")
                    output.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                Toast.makeText(context, "Playlist exported", Toast.LENGTH_SHORT).show()
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failure() }
            finally { busy = false }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                pending = runInterruptible(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.use { BackupFiles.readText(it, PlaylistFiles.MAX_BYTES) } ?: error("Cannot read")
                    PlaylistFiles.decode(text)
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failure() }
            finally { busy = false }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = !busy, onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Import playlist file") }
        if (playlist != null) TextButton(enabled = !busy, onClick = {
            scope.launch {
                busy = true
                try {
                    exportText = withContext(Dispatchers.Default) { PlaylistFiles.encode(playlist) }
                    export.launch("Orvixa-playlist.json")
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { failure() }
                finally { busy = false }
            }
        }) { Text("Export JSON") }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
    pending?.let { file -> PlaylistImportPreview(file, { pending = null }) {
        val id = Graph.library.createPlaylistFrom(file.name, PlaylistFiles.videos(file))
        pending = null
        nav.navigate(Routes.localPlaylist(id))
    } }
}

@Composable
internal fun PlaylistImportPreview(file: PlaylistFile, onDismiss: () -> Unit, onImport: () -> Unit) {
    GlassAlertDialog(onDismissRequest = onDismiss, title = { Text("Import “${file.name}”?") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text("${file.videos.size} videos · creates a new local playlist. Existing playlists, history and downloads stay unchanged. No video is downloaded.")
                Spacer(Modifier.height(12.dp))
                file.videos.take(20).forEach { video ->
                    Text(video.title.ifBlank { video.url }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
                    Text(video.url, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                }
                if (file.videos.size > 20) Text("And ${file.videos.size - 20} more…")
            }
        }, confirmButton = { TextButton(onClick = onImport) { Text("Create playlist") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
