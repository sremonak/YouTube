package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidIconButton as IconButton
import com.vidora.app.ui.theme.LiquidFilterChip as FilterChip
import com.vidora.app.ui.theme.LiquidTextField as TextField

import androidx.compose.ui.res.stringResource
import com.vidora.app.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import com.vidora.app.ui.icons.ArrowDropDown
import androidx.compose.foundation.layout.Box
import com.vidora.app.ui.icons.Mic
import com.vidora.app.ui.icons.ArrowBack
import com.vidora.app.ui.icons.Close
import com.vidora.app.ui.icons.History
import com.vidora.app.ui.icons.NorthWest
import com.vidora.app.ui.icons.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.data.Entry
import com.vidora.app.data.SearchFilter
import com.vidora.app.data.VideoSource
import com.vidora.app.ui.Paged
import com.vidora.app.ui.components.EntryGrid
import com.vidora.app.ui.components.VideoActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(nav: NavHostController, actions: VideoActions, initialQuery: String, initialSource: VideoSource = VideoSource.ALL) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var saveSearch by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var confirmSearchClear by remember { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf(initialQuery) }
    var submitted by rememberSaveable { mutableStateOf(initialQuery) }
    var source by rememberSaveable { mutableStateOf(initialSource) }
    var filter by rememberSaveable { mutableStateOf(SearchFilter.ALL) }
    var durationF by rememberSaveable { mutableStateOf(com.vidora.app.data.DurationFilter.ANY) }
    var dateF by rememberSaveable { mutableStateOf(com.vidora.app.data.DateFilter.ANY) }
    var hideLive by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf(initialQuery.isBlank()) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val library by Graph.library.data.collectAsState()
    val settings by Graph.settings.flow.collectAsState(initial = null)

    val privateMode = settings?.incognito != false
    val keepSearch = settings?.saveSearchHistory == true
    val paged = remember(submitted, filter, source, privateMode, keepSearch) {
        com.vidora.app.ui.UiCache.progressive("search:$privateMode:$keepSearch:${source.name}:${filter.name}:$submitted", persist = !privateMode && keepSearch) {
            Graph.discovery.searchUpdates(submitted, source, filter)
        }
    }
    androidx.compose.runtime.DisposableEffect(paged) { onDispose { paged.cancelPending() } }
    LaunchedEffect(paged) { if (submitted.isNotBlank()) paged.ensureLoaded() }
    LaunchedEffect(Unit) { if (editing) focusRequester.requestFocus() }
    LaunchedEffect(text, editing, privateMode) {
        if (privateMode) { suggestions = emptyList(); return@LaunchedEffect }
        if (!editing) return@LaunchedEffect
        delay(220)
        suggestions = Graph.repository.suggestions(text)
    }

    fun submit(q: String) {
        if (q.isBlank()) return
        text = q
        submitted = q
        editing = false
        focus.clearFocus()
        keyboard?.hide()
        scope.launchSafe {
            Graph.settings.flow.first().let { if (it.saveSearchHistory && !it.incognito) Graph.library.addSearch(q) }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { r ->
        r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { submit(it) }
    }
    fun startVoice() {
        val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search Orvixa")
        runCatching { voice.launch(intent) }
            .onFailure { android.widget.Toast.makeText(context, "Voice search isn't available on this device", android.widget.Toast.LENGTH_SHORT).show() }
    }

    com.vidora.app.ui.theme.GlassPage(header = {
        Row(Modifier.statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            TextField(
                value = text,
                onValueChange = { text = it; editing = true },
                placeholder = { Text(stringResource(R.string.ui_search_videos_channels_music)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (text.isNotEmpty()) IconButton(onClick = { text = ""; editing = true; focusRequester.requestFocus() }) {
                        Icon(Icons.Rounded.Close, "Clear")
                    } else IconButton(onClick = { startVoice() }) {
                        Icon(Icons.Rounded.Mic, "Voice search")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                shape = RoundedCornerShape(28.dp),
                colors = if (com.vidora.app.ui.theme.LocalGlass.current.enabled) TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                ) else TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f).padding(end = 8.dp).focusRequester(focusRequester)
            )
        }
        if (!privateMode) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
            com.vidora.app.ui.theme.LiquidTextButton(onClick = { showSaved = true }) { Text("Saved searches (${library.savedSearches.size})") }
            if (!editing && submitted.isNotBlank()) com.vidora.app.ui.theme.LiquidTextButton(onClick = { saveSearch = true }) { Text("Save search") }
        }
        if (!editing) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(VideoSource.entries) { provider ->
                        FilterChip(selected = provider == source, onClick = { source = provider }, label = { Text(provider.label) })
                    }
                }
                val count = (if (filter != SearchFilter.ALL) 1 else 0) + (if (durationF != com.vidora.app.data.DurationFilter.ANY) 1 else 0) +
                    (if (dateF != com.vidora.app.data.DateFilter.ANY) 1 else 0) + (if (hideLive) 1 else 0)
                com.vidora.app.ui.theme.LiquidTextButton(onClick = { showFilters = true }) { Text(if (count > 0) "Filters ($count)" else "Filters") }
            }
        }
    }) {
        if (editing) {
            val history = if (privateMode || !keepSearch) emptyList() else (if (text.isBlank()) library.searchHistory else library.searchHistory.filter { it.contains(text, true) }).take(6)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = com.vidora.app.ui.theme.topChromePadding(), bottom = com.vidora.app.ui.theme.bottomChromePadding())) {
                if (!privateMode && keepSearch && library.searchHistory.isNotEmpty()) item {
                    com.vidora.app.ui.theme.LiquidTextButton(onClick = { confirmSearchClear = true }) { Text("Clear search history") }
                }
                items(history.distinct(), key = { "h$it" }) { q ->
                    SuggestionRow(q, isHistory = true, onClick = { submit(q) }, onFill = { text = q }, onRemove = { Graph.library.removeSearch(q) })
                }
                items(suggestions.distinct().filter { s -> history.none { it.equals(s, true) } }, key = { "s$it" }) { q ->
                    SuggestionRow(q, isHistory = false, onClick = { submit(q) }, onFill = { text = "$q " })
                }
            }
        } else {
            EntryGrid(
                paged = paged, actions = actions,
                header = {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Search uses your exact query, not Home's country bias.", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        com.vidora.app.ui.components.ProviderStatus(paged)
                    }
                },
                filter = { e ->
                    !(settings?.hideShorts == true && e is Entry.Video && e.video.isShort) &&
                        (e !is Entry.Video || com.vidora.app.data.SearchRefine.matches(e.video, durationF, dateF, hideLive))
                }
            )
        }
    }
    if (saveSearch && !privateMode) com.vidora.app.ui.components.NameDialog("Save search", submitted.take(80), "Save", { saveSearch = false }) { name ->
        if (Graph.settingsState.value.incognito.not()) Graph.library.saveSearch(com.vidora.app.data.SavedSearch(
            java.util.UUID.randomUUID().toString(), name, submitted, source.name, filter.name, durationF.name, dateF.name, hideLive))
        saveSearch = false
    }
    if (showSaved && !privateMode) com.vidora.app.ui.theme.GlassBottomSheet(onDismissRequest = { showSaved = false }) {
        com.vidora.app.ui.theme.SheetHeading("Saved searches", "Query, provider and filters · stored only on this device")
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (library.savedSearches.isEmpty()) item { Text("No saved searches yet. Run a search, then choose Save search.", Modifier.padding(24.dp)) }
            items(library.savedSearches, key = { it.id }) { saved ->
                com.vidora.app.ui.theme.LiquidListItem(
                    headlineContent = { Text(saved.label) },
                    supportingContent = { Text("${saved.query} · ${saved.resolvedSource.label} · ${saved.resolvedFilter.label} · ${saved.resolvedDuration.label} · ${saved.resolvedDate.label}${if (saved.hideLive) " · Hide live" else ""}") },
                    trailingContent = { IconButton(onClick = { if (!Graph.settingsState.value.incognito) Graph.library.removeSavedSearch(saved.id) }) { Icon(Icons.Rounded.Close, "Delete saved search") } },
                    modifier = Modifier.clickable {
                        if (!Graph.settingsState.value.incognito) {
                            source = saved.resolvedSource; filter = saved.resolvedFilter; durationF = saved.resolvedDuration
                            dateF = saved.resolvedDate; hideLive = saved.hideLive; submit(saved.query); showSaved = false
                        }
                    })
            }
        }
    }
    if (confirmSearchClear) com.vidora.app.ui.theme.GlassAlertDialog(
        onDismissRequest = { confirmSearchClear = false }, title = { Text("Clear search history?") },
        text = { Text("Removes automatic search history on this device only. Saved searches, watch history and your YouTube account are not changed.") },
        confirmButton = { com.vidora.app.ui.theme.LiquidTextButton(onClick = { Graph.library.clearSearchHistory(); confirmSearchClear = false }) { Text("Clear") } },
        dismissButton = { com.vidora.app.ui.theme.LiquidTextButton(onClick = { confirmSearchClear = false }) { Text("Cancel") } })

    if (showFilters) com.vidora.app.ui.theme.GlassBottomSheet(onDismissRequest = { showFilters = false }) {
        com.vidora.app.ui.theme.SheetHeading("Search filters", "Only affects these search results")
        Column(Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 24.dp)) {
            SearchFilter.entries.forEach { f -> FilterChip(selected = f == filter, onClick = { filter = f }, label = { Text(f.label) }) }
            if (filter == SearchFilter.ALL || filter == SearchFilter.VIDEOS) {
                RefineChip(durationF.label, durationF != com.vidora.app.data.DurationFilter.ANY, com.vidora.app.data.DurationFilter.entries.map { it.label }) { durationF = com.vidora.app.data.DurationFilter.entries[it] }
                RefineChip(dateF.label, dateF != com.vidora.app.data.DateFilter.ANY, com.vidora.app.data.DateFilter.entries.map { it.label }) { dateF = com.vidora.app.data.DateFilter.entries[it] }
                FilterChip(selected = hideLive, onClick = { hideLive = !hideLive }, label = { Text("Hide live") })
            }
            com.vidora.app.ui.theme.LiquidTextButton(onClick = {
                filter = SearchFilter.ALL; durationF = com.vidora.app.data.DurationFilter.ANY
                dateF = com.vidora.app.data.DateFilter.ANY; hideLive = false; source = VideoSource.ALL
            }) { Text("Clear all filters") }
            com.vidora.app.ui.theme.LiquidButton(onClick = { showFilters = false }, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) { Text("Show results") }
        }
    }

}

@Composable
private fun RefineChip(label: String, active: Boolean, options: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = active, onClick = { open = true }, label = { Text(label) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null) }
        )
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(o) }, onClick = { onPick(i); open = false })
            }
        }
    }
}

@Composable
private fun SuggestionRow(text: String, isHistory: Boolean, onClick: () -> Unit, onFill: () -> Unit, onRemove: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (isHistory) Icons.Rounded.History else Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "Remove") }
        IconButton(onClick = onFill) { Icon(Icons.Rounded.NorthWest, "Fill") }
    }
}
