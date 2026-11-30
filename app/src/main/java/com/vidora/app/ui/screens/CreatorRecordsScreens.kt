package com.vidora.app.ui.screens

import com.vidora.app.ui.theme.LiquidButton as Button
import com.vidora.app.ui.theme.LiquidTextButton as TextButton
import com.vidora.app.ui.theme.LiquidOutlinedCard as OutlinedCard

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vidora.app.Graph
import com.vidora.app.data.*
import com.vidora.app.ui.Routes
import com.vidora.app.ui.theme.GlassAlertDialog
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Composable
fun VideoJournalScreen(nav: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val library by Graph.library.data.collectAsStateWithLifecycle()
    val settings by Graph.settingsState.collectAsStateWithLifecycle()
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var note by rememberSaveable { mutableStateOf("") }
    var uri by rememberSaveable { mutableStateOf("") }
    var audio by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<VideoJournalEntry?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selected ->
        if (selected != null) {
            try {
                context.contentResolver.takePersistableUriPermission(selected, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                uri = selected.toString(); audio = context.contentResolver.getType(selected)?.startsWith("audio/") == true
                status = "Recording attached"
            } catch (_: Exception) { status = "Cannot retain access. Choose a file from a document provider that supports persistent access." }
        }
    }
    ToolPage("Video journal", nav, "Keep dated notes with a local audio/video attachment. Recordings are not copied, uploaded or recorded by this tool. Deleting an entry never deletes its recording. Backups contain notes and URI references, not media bytes or permissions; choose the file again if access is lost. Journal content is not separately encrypted.") {
        item { ToolField("Entry title", title, { title = it }) }
        item { ToolField("Date YYYY-MM-DD", date, { date = it }, 10) }
        item { ToolField("Journal note", note, { note = it }, 12000, true) }
        item { Row {
            TextButton(onClick = { picker.launch(arrayOf("video/*", "audio/*")) }) { Text(if (uri.isBlank()) "Attach recording" else "Replace recording") }
            if (uri.isNotBlank()) TextButton(onClick = { uri = ""; audio = false }) { Text("Detach") }
        } }
        item { Row {
            Button(onClick = {
                try {
                    val entry = VideoJournalEntry(id ?: java.util.UUID.randomUUID().toString(), title, date, note, uri, audio).checked()
                    Graph.library.editCreatorTools { it.copy(journal = listOf(entry) + it.journal.filterNot { old -> old.id == entry.id }) }
                    id = entry.id; status = "Journal entry saved"
                } catch (e: Exception) { status = e.message ?: "Check the journal fields" }
            }, enabled = !settings.incognito && title.isNotBlank()) { Text("Save entry") }
            TextButton(onClick = { id = null; title = ""; note = ""; uri = ""; audio = false; date = LocalDate.now().toString(); status = "" }) { Text("New entry") }
        } }
        if (settings.incognito) item { Text("Incognito · saving disabled") }
        if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.primary) }
        items(library.creatorTools.journal.sortedByDescending { it.date }, key = { it.id }) { entry ->
            OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium)
                Text(entry.date, style = MaterialTheme.typography.labelMedium)
                if (entry.note.isNotBlank()) Text(entry.note, maxLines = 5, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Row {
                    if (entry.mediaUri.isNotBlank()) TextButton(onClick = {
                        scope.launch(Dispatchers.Main.immediate) {
                            try {
                                withContext(Dispatchers.IO) { (context.contentResolver.openAssetFileDescriptor(Uri.parse(entry.mediaUri), "r") ?: error("No recording")).close() }
                                Graph.player.playLocal(VideoItem(entry.mediaUri, entry.title, platform = "Journal"), Uri.parse(entry.mediaUri), entry.audio)
                                nav.navigate(Routes.PLAYER)
                            } catch (c: CancellationException) { throw c }
                            catch (_: Exception) { status = "Recording unavailable. Edit this entry and choose the file again." }
                        }
                    }) { Text("Play recording") }
                    TextButton(onClick = { id = entry.id; title = entry.title; date = entry.date; note = entry.note; uri = entry.mediaUri; audio = entry.audio; status = "Entry loaded above" }) { Text("Edit") }
                    TextButton(onClick = { deleting = entry }, enabled = !settings.incognito) { Text("Delete") }
                }
            } }
        }
    }
    deleting?.let { entry -> GlassAlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete journal entry?") }, text = { Text("${entry.title}\nThe recording is kept.") }, confirmButton = { TextButton(onClick = {
        Graph.library.editCreatorTools { it.copy(journal = it.journal.filterNot { old -> old.id == entry.id }) }; if (id == entry.id) id = null; deleting = null
    }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }) }
}

@Composable
fun LicenceRegisterScreen(nav: NavHostController) {
    val library by Graph.library.data.collectAsStateWithLifecycle()
    val settings by Graph.settingsState.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var creator by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    var terms by rememberSaveable { mutableStateOf("") }
    var expires by rememberSaveable { mutableStateOf("") }
    var evidence by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<MediaLicence?>(null) }
    val export = rememberToolExport("application/json")
    ToolPage("Licence register", nav, "Record permissions you obtained from the rights holder, their source and any expiry date. This is a personal register, not legal advice, a licence issuer or a verification service. Dates reflect the device clock; no expiry notifications are scheduled. Records are included in library snapshots and can be exported explicitly.") {
        item { Button(onClick = {
            id = null; title = ""; creator = ""; source = ""; terms = ""; expires = ""; evidence = ""; error = ""; editing = true
        }, enabled = !settings.incognito) { Text("New record") } }
        if (settings.incognito) item { Text("Incognito · changes disabled") }
        if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.primary) }
        if (library.creatorTools.licences.isEmpty()) item { Text("No permission records yet", style = MaterialTheme.typography.bodyMedium) }
        if (library.creatorTools.licences.isNotEmpty()) item { TextButton(onClick = {
            export("Orvixa-licences.json", Json.encodeToString(CreatorToolsData.serializer(), CreatorToolsData(licences = library.creatorTools.licences)))
        }) { Text("Export register") } }
        items(library.creatorTools.licences, key = { it.id }) { record ->
            OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                Text(record.title, style = MaterialTheme.typography.titleMedium)
                Text(record.status(), color = if (record.status().startsWith("Expired")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(record.terms, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Row {
                    TextButton(onClick = { id = record.id; title = record.title; creator = record.creator; source = record.source; terms = record.terms; expires = record.expires; evidence = record.evidence; error = ""; editing = true }, enabled = !settings.incognito) { Text("Edit") }
                    TextButton(onClick = { deleting = record }, enabled = !settings.incognito) { Text("Delete") }
                }
            } }
        }
    }
    if (editing) GlassAlertDialog(onDismissRequest = { editing = false }, title = { Text("Licence details") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolField("Media title", title, { title = it })
            ToolField("Rights holder", creator, { creator = it }, 300)
            ToolField("Permission source", source, { source = it }, 2000)
            ToolField("Licence / permitted use", terms, { terms = it }, 4000, true)
            ToolField("Expiry YYYY-MM-DD (optional)", expires, { expires = it }, 10)
            ToolField("Evidence / notes", evidence, { evidence = it }, 8000, true)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } }, confirmButton = { TextButton(onClick = {
            try {
                val record = MediaLicence(id ?: java.util.UUID.randomUUID().toString(), title, creator, source, terms, expires, evidence).checked()
                Graph.library.editCreatorTools { it.copy(licences = listOf(record) + it.licences.filterNot { old -> old.id == record.id }) }
                status = "Licence record saved"; editing = false
            } catch (e: Exception) { error = e.message ?: "Check the licence fields" }
        }, enabled = !settings.incognito && title.isNotBlank() && terms.isNotBlank()) { Text("Save record") } },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } })
    deleting?.let { record -> GlassAlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete licence record?") }, text = { Text(record.title) }, confirmButton = { TextButton(onClick = {
        Graph.library.editCreatorTools { it.copy(licences = it.licences.filterNot { old -> old.id == record.id }) }; deleting = null
    }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }) }
}

@Composable
fun ProductionBudgetScreen(nav: NavHostController) {
    val library by Graph.library.data.collectAsStateWithLifecycle()
    val settings by Graph.settingsState.collectAsStateWithLifecycle()
    var title by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf("BDT") }
    var limit by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var label by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<ProductionBudget?>(null) }
    var removeExpense by remember { mutableStateOf<Pair<String, String>?>(null) }
    val export = rememberToolExport("text/csv")
    val project = library.creatorTools.budgets.firstOrNull { it.id == selected }
    fun update(project: ProductionBudget) { Graph.library.editCreatorTools { it.copy(budgets = it.budgets.map { old -> if (old.id == project.id) project.checked() else old }) } }
    ToolPage("Production budget", nav, "A local planning ledger only. The app never takes payments, buys anything, connects to a bank or converts currencies. Amounts use two decimal places and exact integer arithmetic; the three-letter currency is a label. All entries are included in library snapshots. CSV export is explicit.") {
        if (project == null) {
            item { ToolField("Project name", title, { title = it }) }
            item { ToolField("Currency label", currency, { currency = it.uppercase(java.util.Locale.ROOT) }, 3) }
            item { ToolField("Budget limit", limit, { limit = it }, 12) }
            item { Button(onClick = {
                try {
                    val record = ProductionBudget(title = title, currency = currency, limitMinor = Money.parse(limit)).checked()
                    Graph.library.editCreatorTools { it.copy(budgets = listOf(record) + it.budgets) }
                    selected = record.id; title = ""; limit = ""; status = "Budget created"
                } catch (e: Exception) { status = e.message ?: "Check the project details" }
            }, enabled = !settings.incognito && title.isNotBlank() && limit.isNotBlank()) { Text("Create budget") } }
            items(library.creatorTools.budgets, key = { it.id }) { budget ->
                OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                    Text(budget.title, style = MaterialTheme.typography.titleMedium)
                    Text("${budget.currency} ${Money.format(budget.spentMinor)} / ${Money.format(budget.limitMinor)}")
                    Row {
                        TextButton(onClick = { selected = budget.id; label = ""; amount = ""; status = "" }) { Text("Open budget") }
                        TextButton(onClick = { deleting = budget }, enabled = !settings.incognito) { Text("Delete") }
                    }
                } }
            }
        } else {
            item { TextButton(onClick = { selected = null; status = "" }) { Text("All budgets") } }
            item { Text(project.title, style = MaterialTheme.typography.headlineSmall) }
            item { Text("Spent ${project.currency} ${Money.format(project.spentMinor)}\nRemaining ${project.currency} ${Money.format(project.remainingMinor)}",
                color = if (project.remainingMinor < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
            item { ToolField("Expense name", label, { label = it }) }
            item { ToolField("Amount", amount, { amount = it }, 12) }
            item { Row {
                Button(onClick = {
                    try {
                        val expense = BudgetExpense(label = label.trim(), minor = Money.parse(amount)).checked()
                        Graph.library.editCreatorTools { data -> data.copy(budgets = data.budgets.map { old -> if (old.id == project.id) old.copy(expenses = old.expenses + expense) else old }) }
                        label = ""; amount = ""; status = "Expense added"
                    } catch (e: Exception) { status = e.message ?: "Check the expense" }
                }, enabled = !settings.incognito && label.isNotBlank() && amount.isNotBlank()) { Text("Add expense") }
                TextButton(onClick = { export("Orvixa-budget.csv", project.csv()) }) { Text("Export CSV") }
            } }
            items(project.expenses, key = { it.id }) { expense ->
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) { Text(expense.label); Text("${project.currency} ${Money.format(expense.minor)}", style = MaterialTheme.typography.labelMedium) }
                    TextButton(onClick = { removeExpense = project.id to expense.id }, enabled = !settings.incognito) { Text("Remove") }
                }
            }
        }
        if (settings.incognito) item { Text("Incognito · changes disabled") }
        if (status.isNotBlank()) item { Text(status, color = MaterialTheme.colorScheme.primary) }
    }
    removeExpense?.let { (budgetId, expenseId) -> GlassAlertDialog(onDismissRequest = { removeExpense = null }, title = { Text("Remove expense?") }, text = { Text("This changes your local ledger only; no financial transaction is made.") },
        confirmButton = { TextButton(onClick = {
            library.creatorTools.budgets.firstOrNull { it.id == budgetId }?.let { p -> update(p.copy(expenses = p.expenses.filterNot { it.id == expenseId })) }; removeExpense = null
        }) { Text("Remove") } }, dismissButton = { TextButton(onClick = { removeExpense = null }) { Text("Cancel") } }) }
    deleting?.let { projectToDelete -> GlassAlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete budget and expenses?") }, text = { Text(projectToDelete.title) }, confirmButton = { TextButton(onClick = {
        Graph.library.editCreatorTools { it.copy(budgets = it.budgets.filterNot { old -> old.id == projectToDelete.id }) }; deleting = null
    }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }) }
}
