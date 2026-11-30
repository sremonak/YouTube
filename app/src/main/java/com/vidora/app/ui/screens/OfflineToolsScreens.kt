@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidButton as Button
import com.vidora.app.ui.theme.LiquidTextButton as TextButton
import com.vidora.app.ui.theme.LiquidIconButton as IconButton
import com.vidora.app.ui.theme.LiquidOutlinedCard as OutlinedCard
import com.vidora.app.ui.theme.LiquidOutlinedTextField as OutlinedTextField

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import com.vidora.app.ui.icons.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.data.*
import com.vidora.app.ui.Routes
import com.vidora.app.ui.theme.GlassAlertDialog
import kotlinx.coroutines.*
import java.time.LocalDate

@Composable
internal fun ToolPage(title: String, nav: NavHostController, help: String, content: LazyListScope.() -> Unit) {
    var info by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PersonalHeader(title, nav) }
            IconButton(onClick = { info = true }) { Icon(Icons.Rounded.Info, "Tool information") }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
    if (info) GlassAlertDialog(onDismissRequest = { info = false }, title = { Text(title) }, text = { Text(help, modifier = Modifier.verticalScroll(rememberScrollState())) }, confirmButton = { TextButton(onClick = { info = false }) { Text("Done") } })
}

@Composable
internal fun ToolField(label: String, value: String, change: (String) -> Unit, limit: Int = 120, multiline: Boolean = false) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(value, { change(it.take(limit)) }, label = { Text(label) }, singleLine = !multiline, minLines = if (multiline) 3 else 1,
        maxLines = if (multiline) 8 else 1, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus() }), modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun ToolOutput(text: String, name: String = "Orvixa.txt", mime: String = "text/plain") {
    val context = LocalContext.current
    val export = rememberToolExport(mime)
    Column(Modifier.fillMaxWidth()) {
    SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) }
    Row {
        TextButton(onClick = {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Orvixa", text))
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
        }) { Text("Copy") }
        TextButton(onClick = {
            try { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share text")) }
            catch (_: Exception) { Toast.makeText(context, "No sharing app available", Toast.LENGTH_SHORT).show() }
        }) { Text("Share") }
        TextButton(onClick = { export(name, text) }) { Text("Export") }
    }
    }
}

@Composable
internal fun rememberToolExport(mime: String = "text/plain"): (String, String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var staged by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        val reference = staged
        staged = null
        if (reference != null) {
            exporting = true
            scope.launch(Dispatchers.Main.immediate) {
                try {
                    ToolExports.finish(context, reference, uri)
                    if (uri != null) Toast.makeText(context, "Exported", Toast.LENGTH_SHORT).show()
                } catch (c: CancellationException) { throw c }
                catch (e: Exception) { Toast.makeText(context, e.message ?: "Export failed", Toast.LENGTH_LONG).show() }
                finally { exporting = false }
            }
        }
    }
    return { name, text -> if (!exporting && staged == null) {
        exporting = true
        scope.launch(Dispatchers.Main.immediate) {
            try { staged = ToolExports.stage(context, text); launcher.launch(name) }
            catch (c: CancellationException) { throw c }
            catch (e: Exception) {
                staged?.let { runCatching { ToolExports.finish(context, it, null) } }; staged = null
                Toast.makeText(context, e.message ?: "Could not prepare export", Toast.LENGTH_LONG).show()
            } finally { exporting = false }
        }
    } }

}

@Composable
fun OfflineToolsScreen(nav: NavHostController) {
    val tools = listOf(
        Triple("Teleprompter", "Read your script at your pace", Routes.PROMPTER),
        Triple("Media inspector", "Tracks, metadata & SHA-256", Routes.INSPECTOR),
        Triple("Video journal", "Dated notes with a chosen local recording", Routes.JOURNAL),
        Triple("Source citation", "Reviewable text references", Routes.CITATION),
        Triple("Licence register", "Record permissions and expiry dates", Routes.LICENCES),
        Triple("Production budget", "Plan costs without making payments", Routes.BUDGET))
    ToolPage("Offline tools", nav, "These tools run on your device without paid APIs, subscriptions or an Orvixa server. Nothing is uploaded automatically. Explicit sharing/export uses your chosen app/provider, which may have its own data charges. Saved records are included in library snapshots; media bytes and document permissions are not. Incognito disables saving new records.") {
        items(tools, key = { it.third }) { (title, subtitle, route) ->
            OutlinedCard(onClick = { nav.navigate(route) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun MediaInspectorScreen(nav: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var result by remember { mutableStateOf("") }
    var digest by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun inspect(selected: Uri) {
        job?.cancel(); uri = selected; result = ""; digest = ""; status = ""; busy = true
        job = scope.launch(Dispatchers.Main.immediate) {
            try { result = MediaInspection.inspect(context, selected) }
            catch (c: CancellationException) { throw c }
            catch (_: Exception) { status = "Cannot inspect this file. It may be unsupported, damaged or no longer accessible." }
            finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::inspect) }
    ToolPage("Media inspector", nav, "Only the file you choose is read; it is never modified or uploaded. Decoder names describe reported device capabilities, not benchmark results. Optional SHA-256 hashing reads the entire file (up to 512 MiB) and does not prove that a file is safe. Cloud document providers may need a network connection.") {
        item { Button(onClick = { picker.launch(arrayOf("video/*", "audio/*")) }, enabled = !busy) { Text("Choose media") } }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.error) }
        if (result.isNotBlank()) {
            item { ToolOutput(result + if (digest.isBlank()) "" else "\n\nSHA-256: $digest", "Orvixa-media-report.txt") }
            item { TextButton(onClick = {
                val selected = uri ?: return@TextButton
                busy = true; status = ""
                job = scope.launch(Dispatchers.Main.immediate) {
                    try { digest = MediaInspection.sha256(context, selected) }
                    catch (c: CancellationException) { throw c }
                    catch (e: Exception) { status = e.message ?: "Could not hash file" }
                    finally { busy = false }
                }
            }, enabled = !busy) { Text("Calculate SHA-256") } }
        }
    }
}

@Composable
fun CitationScreen(nav: NavHostController) {
    var title by rememberSaveable { mutableStateOf("") }
    var creator by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    var year by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf("") }
    var style by rememberSaveable { mutableStateOf("Plain text") }
    var result by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    ToolPage("Source citation", nav, "Creates a reference draft from information you enter, not an academic verification service. APA-style output is a convenience template; review publisher details and your institution's requirements. No source is fetched. Sharing or exporting is always explicit.") {
        item { TextButton(onClick = {
            val item = Graph.player.state.value.current
            if (item == null) error = "Start playback or enter source details below"
            else {
                title = item.title.take(120); creator = item.uploader.orEmpty().take(300)
                source = if (item.url.startsWith(PodcastAudio.PREFIX)) runCatching { PodcastAudio.url(item.url) }.getOrDefault("") else item.url.takeIf { it.startsWith("https://") || it.startsWith("http://") }.orEmpty()
                time = ToolText.time(Graph.player.exoPlayer.currentPosition); result = ""; error = ""
            }
        }) { Text("Use current playback") } }
        item { ToolField("Title", title, { title = it; result = "" }) }
        item { ToolField("Creator", creator, { creator = it; result = "" }, 300) }
        item { ToolField("Source URL", source, { source = it; result = "" }, 2000) }
        item { ToolField("Year (optional)", year, { year = it; result = "" }, 4) }
        item { ToolField("Timestamp HH:MM:SS (optional)", time, { time = it; result = "" }, 12) }
        item { com.vidora.app.ui.components.ChoiceMenu(style, listOf("Plain text", "APA-style", "Markdown")) { style = listOf("Plain text", "APA-style", "Markdown")[it]; result = "" } }
        item { Button(onClick = {
            try { result = VideoCitation(title, creator, source, year, time, LocalDate.now().toString()).render(style); error = "" }
            catch (e: Exception) { error = e.message ?: "Check the source details"; result = "" }
        }) { Text("Generate citation") } }
        if (error.isNotBlank()) item { Text(error, color = MaterialTheme.colorScheme.error) }
    }
    if (result.isNotBlank()) GlassAlertDialog(onDismissRequest = { result = "" }, title = { Text("Citation preview") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { ToolOutput(result, "Orvixa-citation.txt") } },
        confirmButton = { TextButton(onClick = { result = "" }) { Text("Done") } })
}
