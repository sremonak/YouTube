package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidSlider as Slider

import com.vidora.app.ui.theme.LiquidButton as Button
import com.vidora.app.ui.theme.LiquidTextButton as TextButton
import com.vidora.app.ui.theme.LiquidOutlinedCard as OutlinedCard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.data.PrompterScript
import com.vidora.app.data.PrompterChunks
import com.vidora.app.ui.theme.GlassAlertDialog

@Composable
fun TeleprompterScreen(nav: NavHostController) {
    val library by Graph.library.data.collectAsStateWithLifecycle()
    val settings by Graph.settingsState.collectAsStateWithLifecycle()
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var reading by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<PrompterScript?>(null) }
    if (reading) {
        CompositionLocalProvider(com.vidora.app.ui.theme.LocalGlass provides com.vidora.app.ui.theme.GlassPrefs(false, null)) {
            PrompterReader(text, title.ifBlank { "Teleprompter" }) { reading = false }
        }
        return
    }
    ToolPage("Teleprompter", nav, "Write or load a saved script, then read it with adjustable speed, text size and mirrored text. This is a reading tool, not a camera recorder. Scrolling pauses when the app goes into the background. Scripts stay on this device and are included in your library snapshots. Saving is disabled in incognito.") {
        item { ToolField("Script title", title, { title = it }) }
        item { ToolField("Script", text, { text = it }, 50000, multiline = true) }
        item { Row {
            Button(onClick = { reading = true }, enabled = text.isNotBlank()) { Text("Read script") }
            TextButton(onClick = {
                try {
                    val script = PrompterScript(id = id ?: java.util.UUID.randomUUID().toString(), title = title, text = text).checked()
                    Graph.library.editCreatorTools { it.copy(scripts = listOf(script) + it.scripts.filterNot { old -> old.id == script.id }) }
                    id = script.id; status = "Script saved"
                } catch (e: Exception) { status = e.message ?: "Could not save script" }
            }, enabled = !settings.incognito && title.isNotBlank() && text.isNotBlank()) { Text("Save script") }
        } }
        item { TextButton(onClick = { id = null; title = ""; text = ""; status = "" }) { Text("New script") } }
        if (settings.incognito) item { Text("Incognito · saving disabled") }
        if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.primary) }
        items(library.creatorTools.scripts, key = { it.id }) { script ->
            OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                Text(script.title, style = MaterialTheme.typography.titleMedium)
                Text("${script.text.length} characters", style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(onClick = { id = script.id; title = script.title; text = script.text; status = "Loaded ${script.title}" }) { Text("Load") }
                    TextButton(onClick = { deleting = script }, enabled = !settings.incognito) { Text("Delete") }
                }
            } }
        }
    }
    deleting?.let { script -> GlassAlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete script?") }, text = { Text(script.title) },
        confirmButton = { TextButton(onClick = {
            Graph.library.editCreatorTools { it.copy(scripts = it.scripts.filterNot { old -> old.id == script.id }) }
            if (id == script.id) id = null
            deleting = null
        }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }) }
}

@Composable
internal fun PrompterReader(text: String, title: String, close: () -> Unit) {
    val scroll = rememberLazyListState()
    val chunks = remember(text) { PrompterChunks.split(text) }
    var playing by remember { mutableStateOf(false) }
    val dragged by scroll.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) playing = false }
    var mirror by rememberSaveable { mutableStateOf(false) }
    var font by rememberSaveable { mutableFloatStateOf(30f) }
    var speed by rememberSaveable { mutableFloatStateOf(28f) }
    val density = LocalDensity.current.density
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(view, lifecycle) {
        val original = view.keepScreenOn
        view.keepScreenOn = true
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) playing = false }
        lifecycle.addObserver(observer)
        onDispose { view.keepScreenOn = original; lifecycle.removeObserver(observer) }
    }
    BackHandler { close() }
    LaunchedEffect(playing) {
        if (playing) {
            if (!scroll.canScrollForward) scroll.scrollToItem(0)
            var previous = withFrameNanos { it }
            while (playing) {
                val now = withFrameNanos { it }
                val dt = ((now - previous) / 1_000_000_000f).coerceIn(0f, 0.1f)
                previous = now
                scroll.scrollBy(speed * density * dt)
                if (!scroll.canScrollForward) playing = false
            }
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = close) { Text("Close", color = Color.White) }
            Text(title, Modifier.weight(1f), maxLines = 1, color = Color.White)
            TextButton(onClick = { mirror = !mirror }) { Text(if (mirror) "Unmirror" else "Mirror", color = Color.White) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().testTag("prompter-reading-area")) {
            LazyColumn(state = scroll, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 40.dp)) {
                items(chunks.size) { index ->
                    Text(chunks[index], color = Color.White, fontSize = font.sp, lineHeight = (font * 1.6f).sp,
                        modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = if (mirror) -1f else 1f })
                }
            }
        }
        Button(onClick = { playing = !playing }, modifier = Modifier.fillMaxWidth()) { Text(if (playing) "Pause scrolling" else "Start scrolling") }
        Text("Text size · ${font.toInt()}", color = Color.White)
        Slider(font, { font = it }, valueRange = 18f..60f)
        Text("Scroll speed · ${speed.toInt()} dp/s", color = Color.White)
        Slider(speed, { speed = it }, valueRange = 8f..90f)
    }
}
