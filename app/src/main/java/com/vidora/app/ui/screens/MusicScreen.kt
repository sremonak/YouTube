package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidTextButton as TextButton
import com.vidora.app.ui.theme.LiquidIconButton as IconButton
import com.vidora.app.ui.theme.LiquidFilterChip as FilterChip
import com.vidora.app.ui.theme.LiquidOutlinedTextField as OutlinedTextField
import com.vidora.app.ui.theme.LiquidDropdownMenu as DropdownMenu
import com.vidora.app.ui.theme.LiquidTopAppBar as TopAppBar

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import com.vidora.app.ui.icons.Download
import com.vidora.app.ui.icons.MoreVert
import com.vidora.app.ui.icons.PlayArrow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.data.*
import com.vidora.app.ui.Paged
import com.vidora.app.ui.Routes
import com.vidora.app.ui.components.EntryGrid
import com.vidora.app.ui.components.VideoActions
import com.vidora.app.ui.theme.GlassAlertDialog

/** A compact song surface; source/licence context stays available from About Music. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(nav: NavHostController, actions: VideoActions) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val settings by Graph.settingsState.collectAsState()
    val library by Graph.library.data.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("music") }
    var menu by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    val paged = remember(submitted) { Paged(scope) { Graph.discovery.search(submitted, VideoSource.YOUTUBE, SearchFilter.MUSIC) } }
    LaunchedEffect(paged) { paged.ensureLoaded() }
    DisposableEffect(paged) { onDispose { paged.cancelPending() } }
    val watched = if (settings.hideWatched) library.history.filter { it.video.duration > 0 && it.positionMs / 1000.0 >= it.video.duration * 0.9 }.mapTo(hashSetOf()) { it.video.url } else emptySet()
    val songs = paged.items.filter { ContentFilter.allows(it, settings, watched) }.filterIsInstance<Entry.Video>().map { it.video }.filterNot { it.isLive || it.isShort }
    fun play(video: VideoItem) {
        Graph.player.play(video, songs.ifEmpty { listOf(video) }, audioOnlyOverride = true)
        nav.navigate(Routes.PLAYER) { launchSingleTop = true }
    }
    com.vidora.app.ui.theme.GlassPage(header = {
        TopAppBar(title = { Text("Music") }, colors = com.vidora.app.ui.theme.glassBarColors(), actions = {
            IconButton(enabled = songs.isNotEmpty(), onClick = { play(songs.first()) }) { Icon(Icons.Rounded.PlayArrow, "Play songs") }
            IconButton(onClick = { nav.navigate(Routes.MUSIC_DOWNLOADS) }) { Icon(Icons.Rounded.Download, "Offline audio") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Music options") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Refresh") }, onClick = { menu = false; paged.load(refresh = true) })
                    DropdownMenuItem(text = { Text("Listening hub") }, onClick = { menu = false; nav.navigate(Routes.LISTENING_HUB) })
                    DropdownMenuItem(text = { Text("About Music") }, onClick = { menu = false; about = true })
                }
            }
        })
        OutlinedTextField(query, { query = it.take(300) }, placeholder = { Text("Songs or artists") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) { submitted = query.trim(); focus.clearFocus() } }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("music-search").semantics { contentDescription = "Search music" })
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("Discover" to "music", "Bangla" to "Bangla songs", "Hindi" to "Hindi songs", "English" to "English songs", "Instrumental" to "Instrumental music")) { (label, term) ->
                FilterChip(selected = submitted == term, onClick = { submitted = term; query = if (term == "music") "" else term; focus.clearFocus() }, label = { Text(label) })
            }
        }
    }) {
        EntryGrid(paged, VideoActions(::play, actions.openChannel, actions.openPlaylist, actions.download),
            filter = { it is Entry.Video && !it.video.isLive && !it.video.isShort })
    }
    if (about) GlassAlertDialog(onDismissRequest = { about = false }, title = { Text("About Music") },
        text = { Text("YouTube song search with audio-first playback. Orvixa is an independent client, not YouTube Premium or an official account Music-library service. Streaming uses your network connection and any provider/data charges still apply.") },
        confirmButton = { TextButton(onClick = { about = false }) { Text("Done") } })
}
