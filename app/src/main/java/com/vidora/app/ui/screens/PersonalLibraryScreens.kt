package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidSwitch as Switch

import com.vidora.app.ui.theme.LiquidTextButton as TextButton
import com.vidora.app.ui.theme.LiquidIconButton as IconButton
import com.vidora.app.ui.theme.LiquidFilterChip as FilterChip
import com.vidora.app.ui.theme.LiquidOutlinedTextField as OutlinedTextField
import com.vidora.app.ui.theme.LiquidListItem as ListItem
import com.vidora.app.ui.theme.LiquidTopAppBar as TopAppBar

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.vidora.app.ui.icons.ArrowBack
import com.vidora.app.ui.icons.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.data.*
import com.vidora.app.download.*
import com.vidora.app.player.MediaCache
import com.vidora.app.ui.Routes
import com.vidora.app.ui.theme.GlassAlertDialog
import com.vidora.app.util.Format
import kotlinx.coroutines.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonalHeader(title: String, nav: NavHostController) {
    TopAppBar(title = { Text(title) }, navigationIcon = {
        IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
    }, colors = com.vidora.app.ui.theme.glassBarColors())
}

@Composable
fun DeviceLibraryScreen(nav: NavHostController) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val library by Graph.library.data.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var folders by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Only files and folders you choose. Forgetting an entry never deletes its source file.") }
    fun task(work: () -> Unit) {
        if (busy) return
        busy = true
        scope.launch(Dispatchers.Main.immediate) {
            try { runInterruptible(Dispatchers.IO) { work() }; message = "Media index updated. Folder scans are limited to 1,000 files; this device index keeps up to 2,000." }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Could not read this selection. Choose a smaller folder or reselect it to restore permission." }
            finally { busy = false }
        }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) task {
            val entries = uris.take(1000).map { uri ->
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                DeviceMediaFiles.single(context, uri)
            }
            Graph.library.addDeviceMedia(entries)
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) task {
            require(library.deviceFolders.size < 20 || uri.toString() in library.deviceFolders)
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Graph.library.replaceDeviceFolder(uri.toString(), DeviceMediaFiles.folder(context, uri))
        }
    }
    val visible = library.deviceMedia.filter { PersonalLibrary.matchesName(it, query, kind == 1) && (kind != 2 || !it.audio) }.sortedBy { it.name.lowercase() }
    com.vidora.app.ui.theme.GlassPage(header = {
        PersonalHeader("On this device", nav)
        OutlinedTextField(query, { query = it.take(300) }, label = { Text("Search device media") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        Row(Modifier.padding(horizontal = 12.dp)) {
            listOf("All", "Audio", "Video").forEachIndexed { index, label -> FilterChip(selected = kind == index, onClick = { kind = index }, label = { Text(label) }, modifier = Modifier.padding(end = 8.dp)) }
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton(enabled = !busy, onClick = { files.launch(arrayOf("audio/*", "video/*")) }) { Text("Add files") }
            TextButton(enabled = !busy, onClick = { folder.launch(null) }) { Text("Add folder") }
            TextButton(enabled = !busy, onClick = { folders = true }) { Text("Folders") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }) {
        LazyColumn(contentPadding = PaddingValues(top = com.vidora.app.ui.theme.topChromePadding(), bottom = com.vidora.app.ui.theme.bottomChromePadding())) {
            item { Text(message, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
            if (visible.isEmpty()) item { Text("No matching media. Add files or choose a folder.", Modifier.padding(24.dp)) }
            items(visible, key = { it.uri }) { media ->
                val position = library.devicePositions.firstOrNull { it.uri == media.uri }?.positionMs ?: 0
                ListItem(headlineContent = { Text(media.name) },
                    supportingContent = { Text("${if (media.audio) "Audio" else "Video"} · ${Format.bytes(media.bytes)}${if (position > 0) " · Resume ${Format.duration(position / 1000)}" else ""}") },
                    trailingContent = { IconButton(onClick = { Graph.library.removeDeviceMedia(media.uri) }) { Icon(Icons.Rounded.Close, "Forget media entry") } },
                    modifier = Modifier.clickable {
                        Graph.player.play(media.video, visible.map { it.video })
                        nav.navigate(Routes.PLAYER)
                    })
            }
        }
    }
    if (folders) GlassAlertDialog(onDismissRequest = { folders = false }, title = { Text("Selected folders") },
        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            if (library.deviceFolders.isEmpty()) Text("No folders selected")
            library.deviceFolders.forEach { uri ->
                Text(Storage.folderLabel(uri))
                Row {
                    TextButton(enabled = !busy, onClick = { folders = false; task { Graph.library.replaceDeviceFolder(uri, DeviceMediaFiles.folder(context, Uri.parse(uri))) } }) { Text("Rescan") }
                    TextButton(onClick = { Graph.library.forgetDeviceFolder(uri) }) { Text("Forget folder") }
                }
            }
        } }, confirmButton = { TextButton(onClick = { folders = false }) { Text("Done") } })
}

@Composable
fun SmartPlaylistsScreen(nav: NavHostController) {
    val library by Graph.library.data.collectAsState()
    val settings by Graph.settingsState.collectAsState()
    val downloads by Graph.downloads.items.collectAsState()
    val completed = downloads.filter { it.status == DownloadStatus.COMPLETED && it.uri != null }
    var editing by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val rule = library.smartPlaylists.firstOrNull { it.id == selected }
    val videos = if (settings.incognito || rule == null) emptyList() else PersonalLibrary.smartVideos(rule, library, completed.map { it.video })
    fun play(video: VideoItem) {
        val offline = completed.firstOrNull { it.video.url == video.url }
        if (offline != null) Graph.player.playLocal(video, Uri.parse(offline.uri), offline.kind == DownloadKind.AUDIO, videos)
        else Graph.player.play(video, videos)
        nav.navigate(Routes.PLAYER)
    }
    com.vidora.app.ui.theme.GlassPage(header = {
        PersonalHeader("Smart playlists", nav)
        Row(Modifier.padding(horizontal = 12.dp)) {
            TextButton(enabled = !settings.incognito && library.smartPlaylists.size < 50, onClick = { editing = true }) { Text("Create rule") }
            if (rule != null && !settings.incognito) TextButton(onClick = { deleting = rule.id }) { Text("Delete rule") }
        }
    }) {
        LazyColumn(contentPadding = PaddingValues(top = com.vidora.app.ui.theme.topChromePadding(), bottom = com.vidora.app.ui.theme.bottomChromePadding())) {
            item { Text(if (settings.incognito) "Smart playlists are hidden in incognito." else "Dynamic matches from liked videos, Watch later, local playlists and completed downloads. No automatic downloads or copies.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
            if (!settings.incognito) {
                items(library.smartPlaylists, key = { it.id }) { preset ->
                    ListItem(headlineContent = { Text(preset.name) }, supportingContent = { Text("${preset.creator.ifBlank { "All creators" }} · ${preset.minimumMinutes}+ min${if (preset.unwatchedOnly) " · Not in device history" else ""}${if (preset.downloadedOnly) " · Downloaded" else ""}") },
                        modifier = Modifier.clickable { selected = preset.id })
                }
                if (rule != null) {
                    item { Text("${rule.name} · Matches: ${videos.size}", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) }
                    if (videos.isNotEmpty()) item { TextButton(onClick = { play(videos.first()) }) { Text("Play matching") } }
                    items(videos, key = { "v:${it.url}" }) { video ->
                        ListItem(headlineContent = { Text(video.title) }, supportingContent = { Text(video.uploader.orEmpty()) }, modifier = Modifier.clickable { play(video) })
                    }
                }
            }
        }
    }
    if (editing && !settings.incognito) SmartRuleDialog({ editing = false }) { ruleToSave ->
        if (!Graph.settingsState.value.incognito) { Graph.library.saveSmartPlaylist(ruleToSave); selected = ruleToSave.id }
        editing = false
    }
    if (deleting != null) GlassAlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this rule?") },
        text = { Text("Videos, original playlists and downloads are kept.") },
        confirmButton = { TextButton(onClick = { Graph.library.deleteSmartPlaylist(deleting!!); selected = null; deleting = null }) { Text("Delete rule") } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
}

@Composable
internal fun SmartRuleDialog(dismiss: () -> Unit, save: (SmartPlaylist) -> Unit) {
    var name by remember { mutableStateOf("") }
    var creator by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("0") }
    var unseen by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    val minimum = minutes.toIntOrNull()
    GlassAlertDialog(onDismissRequest = dismiss, title = { Text("New smart playlist") }, text = {
        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            OutlinedTextField(name, { name = it.take(80) }, label = { Text("Rule name") }, singleLine = true)
            OutlinedTextField(creator, { creator = it.take(200) }, label = { Text("Creator contains (optional)") }, singleLine = true)
            OutlinedTextField(minutes, { minutes = it.take(3) }, label = { Text("Minimum minutes (0–600)") }, singleLine = true, isError = minimum == null || minimum !in 0..600)
            ListItem(headlineContent = { Text("Not in device history") }, trailingContent = { Switch(unseen, { unseen = it }) })
            ListItem(headlineContent = { Text("Completed downloads only") }, trailingContent = { Switch(offline, { offline = it }) })
        }
    }, confirmButton = { TextButton(enabled = name.isNotBlank() && minimum != null && minimum in 0..600, onClick = {
        save(SmartPlaylist(java.util.UUID.randomUUID().toString(), name, creator, minimum ?: 0, unseen, offline))
    }) { Text("Save rule") } }, dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable
fun ListeningDashboardScreen(nav: NavHostController) {
    val library by Graph.library.data.collectAsState()
    val settings by Graph.settingsState.collectAsState()
    var count by rememberSaveable { mutableIntStateOf(7) }
    var clear by remember { mutableStateOf(false) }
    val days = if (settings.incognito) emptyList() else PersonalLibrary.recentDays(library.listeningDays, count)
    fun duration(ms: Long) = "${ms / 3_600_000}h ${(ms / 60_000) % 60}m ${(ms / 1000) % 60}s"
    com.vidora.app.ui.theme.GlassPage(header = {
        PersonalHeader("Watch & listening time", nav)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf(1, 7, 30, 90)) { n -> FilterChip(count == n, { count = n }, label = { Text(if (n == 1) "Today" else "$n days") }) }
        }
    }) {
        LazyColumn(contentPadding = PaddingValues(top = com.vidora.app.ui.theme.topChromePadding(), bottom = com.vidora.app.ui.theme.bottomChromePadding())) {
            item { Text("Measured device playback since this feature was enabled, not old history or video lengths. Pauses, buffering, background process gaps and incognito are excluded. Speed and seeking do not inflate time. Up to 90 days, local only.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
            item { ListItem(headlineContent = { Text("Record playback time") }, supportingContent = { Text(if (settings.incognito) "Unavailable in incognito" else if (!settings.saveHistory) "Paused: device watch history is off" else "Controlled locally; no server reporting") },
                trailingContent = { Switch(checked = library.listeningEnabled && !settings.incognito, enabled = !settings.incognito,
                    onCheckedChange = { Graph.player.setListeningTracking(it) }) }) }
            if (!settings.incognito) {
                item { Text("Video: ${duration(days.sumOf { it.videoMs })}\nAudio: ${duration(days.sumOf { it.audioMs })}", Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge) }
                if (days.isEmpty()) item { Text("No measured playback yet. Play media with device watch history and recording enabled.", Modifier.padding(16.dp)) }
                items(days, key = { it.date }) { day -> ListItem(headlineContent = { Text(day.date) }, supportingContent = { Text("Video ${duration(day.videoMs)} · Audio ${duration(day.audioMs)}") }) }
                item { TextButton(onClick = { clear = true }) { Text("Clear playback statistics") } }
            }
        }
    }
    if (clear) GlassAlertDialog(onDismissRequest = { clear = false }, title = { Text("Clear playback statistics?") },
        text = { Text("Only measured daily totals are removed. Watch history, saved items and files are not changed.") },
        confirmButton = { TextButton(onClick = { Graph.player.clearListeningStatistics(); clear = false }) { Text("Clear totals") } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("Cancel") } })
}
