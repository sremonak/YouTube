package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidTextButton as TextButton

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vidora.app.Graph
import com.vidora.app.data.*
import com.vidora.app.player.PlayerUiState
import com.vidora.app.ui.theme.GlassBottomSheet
import com.vidora.app.ui.theme.SheetHeading
import kotlinx.coroutines.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExternalCaptionSheet(state: PlayerUiState, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val video = state.current?.url
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Choose UTF-8 SRT or WebVTT. Captions stay in memory for this video only. Maximum 1 MiB.") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch(Dispatchers.Main.immediate) {
            busy = true
            try {
                val cues = runInterruptible(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.use { BackupFiles.readText(it, TranscriptParser.MAX_BYTES) } ?: error("Cannot read")
                    TranscriptParser.parse(text).also { require(it.isNotEmpty()) }
                }
                if (Graph.player.state.value.current?.url == video) { Graph.player.setExternalCaptions("External subtitle", cues); message = "Loaded ${cues.size} timed captions" }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Could not load timed captions. Choose a readable UTF-8 .srt or .vtt file (maximum 1 MiB)." }
            finally { busy = false }
        }
    }
    GlassBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SheetHeading("Subtitle file & timing", "Works with online and device video")
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(16.dp)) {
            item { Text(message, style = MaterialTheme.typography.bodySmall) }
            item { TextButton(enabled = !busy, onClick = { picker.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream")) }) { Text("Choose subtitle file") } }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (state.externalCaptionName != null) {
                item { Text("${state.externalCaptionName} · Cues: ${state.externalCaptionCues.size}") }
                item { Text("Delay: ${state.externalCaptionOffsetMs} ms", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium) }
                item { Text("Positive delay shows captions later; negative shows them earlier. Range ±60 seconds.", style = MaterialTheme.typography.bodySmall) }
                item { Row {
                    TextButton(onClick = { Graph.player.setExternalCaptionOffset(state.externalCaptionOffsetMs - 500) }) { Text("−500 ms") }
                    TextButton(onClick = { Graph.player.setExternalCaptionOffset(0) }) { Text("Reset") }
                    TextButton(onClick = { Graph.player.setExternalCaptionOffset(state.externalCaptionOffsetMs + 500) }) { Text("+500 ms") }
                } }
                item { TextButton(onClick = { Graph.player.setExternalCaptions(null); message = "External subtitles removed" }) { Text("Remove subtitle file") } }
            }
        }
    }
}

@Composable
internal fun BoxScope.ExternalCaptionOverlay(state: PlayerUiState, scale: Float) {
    var text by remember(state.current?.url, state.externalCaptionCues) { mutableStateOf("") }
    LaunchedEffect(state.current?.url, state.externalCaptionCues, state.externalCaptionOffsetMs) {
        while (isActive && state.externalCaptionName != null) {
            text = ExternalCaptionTiming.at(state.externalCaptionCues, Graph.player.exoPlayer.currentPosition, state.externalCaptionOffsetMs)
            delay(150)
        }
    }
    if (state.externalCaptionName != null && text.isNotBlank()) Text(text,
        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 28.dp)
            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(6.dp)).padding(6.dp),
        color = Color.White, textAlign = TextAlign.Center,
        fontSize = (16f * scale).sp, maxLines = 5)
}
