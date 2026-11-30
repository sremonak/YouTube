@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidButton as Button
import com.vidora.app.ui.theme.LiquidTextButton as TextButton
import com.vidora.app.ui.theme.LiquidOutlinedCard as OutlinedCard
import com.vidora.app.ui.theme.LiquidOutlinedTextField as OutlinedTextField

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.data.*
import com.vidora.app.download.*
import com.vidora.app.ui.DownloadSheet
import com.vidora.app.ui.Routes
import com.vidora.app.ui.theme.GlassAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
private fun HubCard(title: String, description: String, action: () -> Unit) {
    OutlinedCard(onClick = action, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(description, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
fun ListeningHubScreen(nav: NavHostController) {
    Column(Modifier.fillMaxSize()) {
        PersonalHeader("Listening hub", nav)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("A space for podcasts, listening sessions and safe library snapshots.") }
            item { HubCard("Podcasts", "Subscribe with an RSS feed · find, play and download episodes") { nav.navigate(Routes.PODCASTS) } }
            item { HubCard("Download scheduler", "Choose a time, unmetered network and charging conditions") { nav.navigate(Routes.SCHEDULER) } }
            item { HubCard("Audio profiles", "Music · Podcast · Study") { nav.navigate(Routes.AUDIO_PROFILES) } }
            item { HubCard("Saved queues", "Named sessions with item order and playback position") { nav.navigate(Routes.SAVED_QUEUES) } }
            item { HubCard("Backup snapshots", "Dated copies in a folder you choose · preview before restore") { nav.navigate(Routes.SNAPSHOTS) } }
        }
    }
}

@Composable
fun PodcastsScreen(nav: NavHostController) {
    val data by Graph.library.data.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var url by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<PodcastSubscription?>(null) }
    var download by remember { mutableStateOf<VideoItem?>(null) }
    fun load(feedUrl: String) {
        if (busy) return
        busy = true
        scope.launch(Dispatchers.Main.immediate) {
            try { val feed = PodcastNetwork.load(feedUrl.trim()); Graph.library.savePodcast(feed); message = "Updated ${feed.title} · ${feed.episodes.size} episodes"; url = "" }
            catch (c: CancellationException) { throw c }
            catch (e: Exception) { message = e.message ?: "Could not load feed" }
            finally { busy = false }
        }
    }
    val episodes = remember(data.podcasts, query) {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        data.podcasts.flatMap { feed -> feed.episodes.map { feed to it } }.filter { (f, e) -> words.all { it in "${f.title} ${e.title} ${e.description}".lowercase() } }
    }
    Column(Modifier.fillMaxSize()) {
        PersonalHeader("Podcasts", nav)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Native publisher RSS feeds, separate from YouTube. HTTPS public audio only. Subscribe to a publisher's feed, not a website or episode page.", style = MaterialTheme.typography.bodyMedium) }
            item { OutlinedTextField(url, { url = it }, label = { Text("HTTPS RSS feed URL") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { keyboard?.hide(); focus.clearFocus(); load(url) }), modifier = Modifier.fillMaxWidth()) }
            item { Button(onClick = { load(url) }, enabled = !busy && url.isNotBlank()) { Text(if (busy) "Loading feed…" else "Subscribe / update") } }
            if (message.isNotBlank()) item { Text(message, color = MaterialTheme.colorScheme.primary) }
            items(data.podcasts, key = { it.url }) { feed ->
                OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                    Text(feed.title, style = MaterialTheme.typography.titleMedium)
                    Text("${feed.episodes.size} episodes · " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(feed.updatedAt)), style = MaterialTheme.typography.bodySmall)
                    Row { TextButton(onClick = { load(feed.url) }, enabled = !busy) { Text("Refresh") }; TextButton(onClick = { remove = feed }) { Text("Unsubscribe") } }
                } }
            }
            item { OutlinedTextField(query, { query = it }, label = { Text("Search subscribed episodes") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); focus.clearFocus() }), modifier = Modifier.fillMaxWidth()) }
            item { Text("${episodes.size} episodes", style = MaterialTheme.typography.titleMedium) }
            if (episodes.isEmpty()) item { Text(if (data.podcasts.isEmpty()) "Add a feed to start your podcast library." else "No matching episodes. Try another search.") }
            items(episodes, key = { (f, e) -> f.url + "|" + e.audioUrl }) { (feed, episode) ->
                OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(episode.title, style = MaterialTheme.typography.titleMedium)
                    Text(feed.title + if (episode.date.isBlank()) "" else " · ${episode.date}", style = MaterialTheme.typography.labelMedium)
                    if (episode.description.isNotBlank()) Text(episode.description, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Row {
                        TextButton(onClick = {
                            val video = episode.video(feed.title)
                            Graph.player.play(video, episodes.map { (f, e) -> e.video(f.title) }.distinctBy { it.url }.take(200).let { q -> if (q.any { it.url == video.url }) q else listOf(video) }, audioOnlyOverride = true)
                            nav.navigate(Routes.PLAYER)
                        }) { Text("Play") }
                        TextButton(onClick = { Graph.player.enqueue(episode.video(feed.title)) }) { Text("Queue") }
                        TextButton(onClick = { download = episode.video(feed.title) }) { Text("Download") }
                    }
                } }
            }
        }
    }
    remove?.let { feed -> GlassAlertDialog(onDismissRequest = { remove = null }, title = { Text("Unsubscribe from ${feed.title}?") }, text = { Text("Removes this feed's cached episodes. Downloads and saved queues are kept.") }, confirmButton = { TextButton(onClick = { Graph.library.removePodcast(feed.url); remove = null }) { Text("Unsubscribe") } }, dismissButton = { TextButton(onClick = { remove = null }) { Text("Cancel") } }) }
    download?.let { video -> DownloadSheet(video, { download = null }, alwaysShowOptions = true) }
}

@Composable
fun AudioProfilesScreen(nav: NavHostController) {
    val settings by Graph.settings.flow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        PersonalHeader("Audio profiles", nav)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Text("Apply a coordinated speed, equalizer and silence setting to the current player and future playback. You can still adjust each setting manually. EQ depends on device support; Bluetooth/offload paths may bypass it.") }
            items(ListeningProfile.entries) { p ->
                HubCard(p.label + if (p.matches(settings)) " · selected" else "", p.description) {
                    scope.launch(Dispatchers.Main.immediate) {
                        try { Graph.settings.update(p::apply); Graph.player.setSpeed(p.speed); status = "${p.label} applied" }
                        catch (c: CancellationException) { throw c }
                        catch (_: Exception) { status = "Could not save audio profile" }
                    }
                }
            }
            item { Text("Current: ${settings.defaultSpeed}× default · silence skipping ${if (settings.skipSilence) "on" else "off"}", style = MaterialTheme.typography.bodyMedium) }
            if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

@Composable
fun DownloadSchedulerScreen(nav: NavHostController) {
    val data by Graph.library.data.collectAsStateWithLifecycle()
    val downloads by Graph.downloads.items.collectAsStateWithLifecycle()
    var target by remember { mutableStateOf<VideoItem?>(null) }
    val recent = (data.history.map { it.video } + data.watchLater + data.favorites + data.podcasts.flatMap { f -> f.episodes.take(20).map { it.video(f.title) } }).distinctBy { it.url }.filter { !it.url.startsWith("content:") && !it.isLive }.take(100)
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        PersonalHeader("Download scheduler", nav)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Choose a recent or saved item below. For other videos, open Download and choose the start time in the quality sheet. Pending work survives restarts; Android decides the exact start.") }
            item { Text("Pending downloads", style = MaterialTheme.typography.titleMedium) }
            val pending = downloads.filter { it.status == DownloadStatus.QUEUED }
            if (pending.isEmpty()) item { Text("No pending downloads") }
            items(pending, key = { it.id }) { record ->
                OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                    Text(record.video.title)
                    Text(if (record.scheduledAt > 0) java.text.DateFormat.getDateTimeInstance().format(java.util.Date(record.scheduledAt)) else "As soon as Android allows")
                    Text("${if (record.scheduledWifiOnly || Graph.settingsState.value.downloadWifiOnly) "Unmetered network" else "Any connected network"}${if (record.requiresCharging) " · charging" else ""}", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { Downloads.cancel(context, record.id) }) { Text("Cancel pending download") }
                } }
            }
            item { Text("Schedule an item", style = MaterialTheme.typography.titleMedium) }
            if (recent.isEmpty()) item { Text("Play or save a video, or subscribe to a podcast first.") }
            items(recent, key = { it.url }) { video -> HubCard(video.title, video.uploader ?: video.platform) { target = video } }
        }
    }
    target?.let { DownloadSheet(it, { target = null }, alwaysShowOptions = true) }
}

@Composable
fun SavedQueuesScreen(nav: NavHostController) {
    val library by Graph.library.data.collectAsStateWithLifecycle()
    val player by Graph.player.state.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<SavedQueue?>(null) }
    fun save(existing: SavedQueue? = null) {
        try {
            check(!Graph.settingsState.value.incognito) { "Turn off incognito before saving a queue" }
            val current = player.current ?: error("Start playback first")
            val queue = player.queue.take(200)
            val index = queue.indexOfFirst { it.url == current.url }
            require(index >= 0) { "Current item is outside the first 200 queue entries" }
            Graph.library.saveQueue(SavedQueue(existing?.id ?: java.util.UUID.randomUUID().toString(), existing?.name ?: name.trim(), queue, index, Graph.player.exoPlayer.currentPosition.coerceAtLeast(0), player.audioOnly))
            status = "Queue and playback position saved"; name = ""
        } catch (e: Exception) { status = e.message ?: "Could not save queue" }
    }
    Column(Modifier.fillMaxSize()) {
        PersonalHeader("Saved queues", nav)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Separate from playlists: each named snapshot stores up to 200 items, their order, the current item and its position. Save again to capture your latest listening progress.") }
            item { OutlinedTextField(name, { name = it.take(80) }, label = { Text("New queue name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { Button(onClick = { save() }, enabled = player.current != null && name.isNotBlank() && !Graph.settingsState.value.incognito) { Text("Save current queue") } }
            if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.primary) }
            if (library.savedQueues.isEmpty()) item { Text("No saved queues yet. Start playback, then save a named session here.") }
            items(library.savedQueues, key = { it.id }) { queue ->
                OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                    Text(queue.name, style = MaterialTheme.typography.titleMedium)
                    Text("${queue.items.size} items · ${queue.index + 1}/${queue.items.size} · ${com.vidora.app.util.Format.duration(queue.positionMs / 1000)}")
                    Text(queue.items.getOrNull(queue.index)?.title.orEmpty(), maxLines = 2)
                    Row {
                        TextButton(onClick = { queue.items.getOrNull(queue.index)?.let { Graph.player.play(it, queue.items, queue.positionMs, queue.audioOnly); nav.navigate(Routes.PLAYER) } }) { Text("Resume") }
                        TextButton(onClick = { selected = if (selected == queue.id) null else queue.id; name = queue.name }) { Text("Edit") }
                        TextButton(onClick = { deleting = queue }) { Text("Delete") }
                    }
                    if (selected == queue.id) {
                        TextButton(onClick = { save(queue) }, enabled = player.current != null && !Graph.settingsState.value.incognito) { Text("Replace with current player queue") }
                        TextButton(onClick = {
                            try { Graph.library.saveQueue(queue.copy(name = name, updatedAt = System.currentTimeMillis()).checked()); status = "Queue renamed" }
                            catch (e: Exception) { status = e.message.orEmpty() }
                        }, enabled = name.isNotBlank()) { Text("Rename using name above") }
                        queue.items.forEachIndexed { index, video ->
                            Text("${index + 1}. ${video.title}${if (index == queue.index) " · current" else ""}", maxLines = 2)
                            Row {
                                TextButton(onClick = {
                                    val items = queue.items.toMutableList(); val v = items.removeAt(index); items.add(index - 1, v)
                                    val current = queue.items[queue.index].url
                                    Graph.library.saveQueue(queue.copy(items = items, index = items.indexOfFirst { it.url == current }))
                                }, enabled = index > 0) { Text("Up") }
                                TextButton(onClick = {
                                    val items = queue.items.toMutableList(); val v = items.removeAt(index); items.add(index + 1, v)
                                    val current = queue.items[queue.index].url
                                    Graph.library.saveQueue(queue.copy(items = items, index = items.indexOfFirst { it.url == current }))
                                }, enabled = index < queue.items.lastIndex) { Text("Down") }
                                TextButton(onClick = {
                                    val items = queue.items.filterIndexed { i, _ -> i != index }
                                    val current = queue.items[queue.index].url
                                    Graph.library.saveQueue(queue.copy(items = items, index = items.indexOfFirst { it.url == current }.coerceAtLeast(0), positionMs = if (index == queue.index) 0 else queue.positionMs))
                                }, enabled = queue.items.size > 1) { Text("Remove") }
                            }
                        }
                    }
                } }
            }
        }
    }
    deleting?.let { q -> GlassAlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${q.name}?") }, text = { Text("Only this saved queue is removed. Playback and downloaded files stay unchanged.") }, confirmButton = { TextButton(onClick = { Graph.library.deleteQueue(q.id); deleting = null }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }) }
}

@Composable
fun SnapshotsScreen(nav: NavHostController) {
    val context = LocalContext.current
    val store = remember { LibrarySnapshots(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var folder by remember { mutableStateOf(store.folder) }
    var files by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<SnapshotPreview?>(null) }
    fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch(Dispatchers.Main.immediate) {
            try { block() }
            catch (c: CancellationException) { throw c }
            catch (e: Exception) { status = e.message ?: "Snapshot operation failed" }
            finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) task {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            store.folder = uri.toString(); folder = store.folder; files = store.list(); status = "Backup folder selected"
        }
    }
    LaunchedEffect(folder) { if (folder.isNotBlank()) task { files = store.list() } }
    Column(Modifier.fillMaxSize()) {
        PersonalHeader("Backup snapshots", nav)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Keep dated copies of your library in a folder you control. Snapshots contain personal history and are not encrypted; choose a private location. No audio/video files or login credentials are copied.") }
            item { Button(onClick = { picker.launch(null) }, enabled = !busy) { Text(if (folder.isBlank()) "Choose backup folder" else "Change backup folder") } }
            if (folder.isNotBlank()) item { Text(android.net.Uri.decode(folder), style = MaterialTheme.typography.bodySmall) }
            item { Row {
                TextButton(onClick = { task { status = "Saved " + store.create(Graph.library.data.value); files = store.list() } }, enabled = !busy && folder.isNotBlank() && !Graph.settingsState.value.incognito) { Text("Create snapshot") }
                TextButton(onClick = { task { files = store.list(); status = "Folder refreshed" } }, enabled = !busy && folder.isNotBlank()) { Text("Refresh") }
            } }
            if (Graph.settingsState.value.incognito) item { Text("Snapshot creation is disabled in incognito.") }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.primary) }
            if (files.isEmpty()) item { Text("No dated snapshots in this folder yet.") }
            items(files, key = { it.uri.toString() }) { file -> HubCard(file.name ?: "Snapshot", "Tap to inspect · nothing is restored yet") { task { preview = store.preview(file.uri) } } }
        }
    }
    preview?.let { p -> GlassAlertDialog(onDismissRequest = { preview = null }, title = { Text("Restore this snapshot?") }, text = { Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(p.snapshot.createdAt)) + "\n\n" + p.summary, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { Graph.library.restoreSnapshot(p); preview = null; status = "Library restored. Existing playback and files were not changed." }) { Text("Replace library") } }, dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } }) }
}
