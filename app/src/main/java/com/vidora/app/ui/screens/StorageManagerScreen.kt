package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidTextButton as TextButton
import com.vidora.app.ui.theme.LiquidListItem as ListItem

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.download.*
import com.vidora.app.player.MediaCache
import com.vidora.app.ui.theme.GlassAlertDialog
import com.vidora.app.util.Format
import kotlinx.coroutines.*
import java.io.File

internal data class StoragePreview(val record: DownloadRecord, val bytes: Long?)

/** Only app-managed completed downloads and MediaCache; never recursively deletes cacheDir or chosen media folders. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun StorageManagerScreen(nav: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val records by Graph.downloads.items.collectAsState()
    val candidates = records.filter { it.status == DownloadStatus.COMPLETED && it.uri != null }.take(500)
    var entries by remember { mutableStateOf<List<StoragePreview>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var clearCache by remember { mutableStateOf(false) }
    var cacheBytes by remember { mutableLongStateOf(MediaCache.usedBytes()) }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(candidates.map { it.id to it.uri }, revision) {
        entries = withContext(Dispatchers.IO) {
            candidates.map { record ->
                val bytes = runCatching {
                    val uri = Uri.parse(record.uri)
                    if (uri.scheme == "file") File(uri.path!!).takeIf { it.exists() }?.length()
                    else context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0).takeIf { it >= 0 } else null
                    }
                }.getOrNull()
                StoragePreview(record, bytes)
            }
        }
        selected = selected.intersect(candidates.map { it.id }.toSet())
        cacheBytes = withContext(Dispatchers.IO) { runCatching { MediaCache.get(context).cacheSpace }.getOrDefault(0L) }
    }
    val chosen = entries.filter { it.record.id in selected }
    com.vidora.app.ui.theme.GlassPage(header = {
        PersonalHeader("Storage manager", nav)
        Text("Playback cache: ${if (cacheBytes == 0L) "0 B" else Format.bytes(cacheBytes)}", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton(enabled = !busy, onClick = { clearCache = true }) { Text("Clear playback cache") }
            TextButton(enabled = !busy, onClick = { revision++ }) { Text("Refresh sizes") }
        }
        if (selected.isNotEmpty()) TextButton(enabled = !busy, onClick = { confirm = true }) { Text("Review deletion (${selected.size})") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }) {
        LazyColumn(contentPadding = PaddingValues(top = com.vidora.app.ui.theme.topChromePadding(), bottom = com.vidora.app.ui.theme.bottomChromePadding())) {
            item { Text("Select completed app downloads to review. Sizes are queried from files where available, not estimates. Active downloads, device-library source files, app data, image cache and update files are not cleaned. Up to 500 records per view.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
            if (entries.isEmpty()) item { Text("No completed download files to review.", Modifier.padding(24.dp)) }
            items(entries, key = { it.record.id }) { entry ->
                ListItem(headlineContent = { Text(entry.record.video.title) },
                    supportingContent = { Text("${entry.record.fileName}\n${entry.bytes?.let { Format.bytes(it) } ?: "Size unavailable — permission or file may be missing"}") },
                    leadingContent = { Checkbox(entry.record.id in selected, enabled = !busy, onCheckedChange = { checked -> selected = if (checked) selected + entry.record.id else selected - entry.record.id }) },
                    modifier = Modifier.clickable(enabled = !busy) { selected = if (entry.record.id in selected) selected - entry.record.id else selected + entry.record.id })
            }
        }
    }
    if (confirm) GlassAlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete download files (${chosen.size})?") },
        text = { Text(chosen.take(8).joinToString("\n") { it.record.fileName } +
            "\n\nKnown size: ${Format.bytes(chosen.sumOf { it.bytes ?: 0 })}. Unknown sizes are not included. This permanently deletes these files and their download entries. Active/playing or shared-with-unselected files are protected. Failed deletions keep their records.") },
        confirmButton = { TextButton(onClick = {
            val preview = chosen.toList(); confirm = false; busy = true
            scope.launch(Dispatchers.Main.immediate) {
                var deleted = 0
                try {
                    runInterruptible(Dispatchers.IO) {
                        preview.forEach { entry ->
                            val record = Graph.downloads.get(entry.record.id)
                            val player = Graph.player.state.value
                            val shared = Graph.downloads.items.value.any { it.id !in preview.map { p -> p.record.id } && it.uri == record?.uri }
                            if (record?.status != DownloadStatus.COMPLETED || record.uri != entry.record.uri || shared ||
                                player.localUri == record.uri || player.current?.url == record.video.url) false
                            else if (Storage.deleteChecked(context, record)) { Graph.downloads.remove(record.id); deleted++ }
                        }
                    }
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { /* Failed IO never removes a record; report partial completion below. */ }
                finally {
                    busy = false; selected = emptySet(); revision++
                    Toast.makeText(context, "Deleted $deleted of ${preview.size} files. Other files and refused deletions were kept.", Toast.LENGTH_LONG).show()
                }
            }
        }) { Text("Delete files") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    if (clearCache) GlassAlertDialog(onDismissRequest = { clearCache = false }, title = { Text("Stop playback and clear playback cache?") },
        text = { Text("${Format.bytes(cacheBytes)} of cached stream segments. Playback will stop. Downloads, device files, saved library and login data are kept. Cache can fill again during streaming.") },
        confirmButton = { TextButton(onClick = {
            clearCache = false; busy = true; Graph.player.stop()
            scope.launch(Dispatchers.Main.immediate) {
                var failed = false
                try { withContext(Dispatchers.IO) { MediaCache.clear(context) }; cacheBytes = MediaCache.usedBytes() }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { failed = true }
                finally { busy = false; Toast.makeText(context, if (!failed && cacheBytes == 0L) "Playback cache cleared" else "Some cache remains in use; retry when playback is stopped", Toast.LENGTH_LONG).show() }
            }
        }) { Text("Stop & clear cache") } }, dismissButton = { TextButton(onClick = { clearCache = false }) { Text("Cancel") } })
}
