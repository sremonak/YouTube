package com.vidora.app

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.FileProvider
import androidx.core.view.WindowInsetsCompat
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import androidx.test.platform.app.InstrumentationRegistry
import com.vidora.app.data.*
import com.vidora.app.download.*
import com.vidora.app.ui.Routes
import com.vidora.app.ui.screens.*
import com.vidora.app.ui.theme.VidoraTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.security.MessageDigest

/** Offline APIs and actual Compose interactions. No paid services, remote models or test-only data hooks. */
class FreeToolsGateTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var originalLibrary: String
    private lateinit var originalSettings: AppSettings
    private var originalDownloads = emptyList<DownloadRecord>()
    @Before fun prepare() = runBlocking<Unit> {
        originalLibrary = Graph.library.exportJson(); originalSettings = Graph.settings.flow.first(); originalDownloads = Graph.downloads.items.value
        Graph.settings.update { it.copy(incognito = false, autoUpdateCheck = false, sponsorBlock = false, stableVolume = false, prefetchNext = false, persistQueue = false, glassUi = false) }
        instrumentation.runOnMainSync { Graph.player.stop() }
        Graph.library.importJson("{}")
        originalDownloads.forEach { Graph.downloads.remove(it.id) }
    }
    @After fun cleanup() = runBlocking<Unit> {
        instrumentation.runOnMainSync { Graph.player.stop() }
        Graph.library.importJson(originalLibrary)
        Graph.downloads.items.value.forEach { Graph.downloads.remove(it.id) }; originalDownloads.forEach { Graph.downloads.upsert(it) }
        Graph.settings.update { originalSettings }
    }
    private fun screen(glass: Boolean = false, content: @Composable (NavHostController) -> Unit) {
        compose.setContent { VidoraTheme(AppSettings(glassUi = glass, dynamicColor = false)) {
            val nav = rememberNavController()
            NavHost(nav, startDestination = "fixture") {
                composable("fixture") { content(nav) }
                composable(Routes.PLAYER) { Text("Player destination") }
                composable(Routes.PROMPTER) { TeleprompterScreen(nav) }
            }
        } }
    }
    private fun enter(label: String, value: String) {
        compose.onNodeWithText(label).performScrollTo().performTextReplacement(value)
        compose.onNodeWithText(label).performImeAction()
        compose.waitUntil(5000) {
            var hidden = false
            instrumentation.runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
                val view = activity?.window?.decorView
                val insets = view?.rootWindowInsets
                hidden = insets == null || !WindowInsetsCompat.toWindowInsetsCompat(insets, view).isVisible(WindowInsetsCompat.Type.ime())
            }
            hidden
        }
        compose.waitForIdle()
    }
    private fun snapshot(name: String) {
        compose.waitForIdle()
        instrumentation.uiAutomation.executeShellCommand("mkdir -p /sdcard/Download/vidora-ui-snapshots").use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
        instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/Download/vidora-ui-snapshots/$name.png").use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    }
    private fun fixture(name: String, asset: String): File = File(context.cacheDir, name).apply {
        instrumentation.context.assets.open(asset).use { input -> outputStream().use { input.copyTo(it) } }
    }
    @Test fun workbenchNavigatesToRealScriptEditorAndPersistsToLibraryBackup() {
        screen(glass = true) { OfflineToolsScreen(it) }
        snapshot("free-tools-overview")
        compose.onNodeWithText("Teleprompter").performClick()
        enter("Script title", "Opening speech"); enter("Script", "Welcome to the free offline workshop.")
        compose.onNodeWithText("Save script").performScrollTo().performClick()
        assertEquals("Opening speech", Graph.library.data.value.creatorTools.scripts.single().title)
        val backup = Graph.library.exportJson()
        assertTrue(Graph.library.importJson(backup))
        assertEquals("Welcome to the free offline workshop.", Graph.library.data.value.creatorTools.scripts.single().text)
    }
    @Test fun teleprompterReallyScrollsAndMirrorDoesNotModifyTheScript() {
        val text = (1..100).joinToString("\n\n") { "Paragraph $it. Read clearly at your own pace." }
        Graph.library.editCreatorTools { it.copy(scripts = listOf(PrompterScript(title = "A calm opening", text = text))) }
        screen { TeleprompterScreen(it) }
        compose.onNodeWithText("Load").performScrollTo().performClick()
        compose.onNodeWithText("Read script").performScrollTo().performClick()
        compose.onNodeWithText("Mirror").performClick(); compose.onNodeWithText("Unmirror").performClick()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Start scrolling").performClick()
        compose.mainClock.advanceTimeBy(2000)
        compose.onNodeWithText("Pause scrolling").performClick()
        compose.mainClock.autoAdvance = true
        assertTrue(compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().any { it.config[SemanticsProperties.VerticalScrollAxisRange].value() > 0f })
        assertEquals(text, Graph.library.data.value.creatorTools.scripts.single().text)
        snapshot("free-teleprompter")
        compose.onNodeWithText("Close").performClick()
    }
    @Test fun inspectorReadsRealVideoTracksAndHashesChosenFileWithoutMutation() = runBlocking<Unit> {
        val file = fixture("inspect-fixture.mp4", "synthetic-long.mp4")
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val before = file.readBytes()
        val report = MediaInspection.inspect(context, uri)
        assertTrue(report, report.contains("video/avc")); assertTrue(report, report.contains("Track 1")); assertTrue(report, report.contains("Duration (ms):"))
        assertEquals(MessageDigest.getInstance("SHA-256").digest(before).joinToString("") { "%02x".format(it) }, MediaInspection.sha256(context, uri))
        assertArrayEquals(before, file.readBytes())
        screen { MediaInspectorScreen(it) }
        compose.onNodeWithText("Choose media").assertIsDisplayed()
    }
    @Test fun stagedExportsWriteRealUtf8AndCancellationRemovesOnlyPrivateStaging() = runBlocking<Unit> {
        val text = "Orvixa · বাংলা · exact 0.30"
        val reference = ToolExports.stage(context, text)
        val target = File(context.cacheDir, "tool-export-result.txt")
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", target)
        ToolExports.finish(context, reference, uri)
        assertEquals(text, target.readText())
        assertFalse(File(File(context.cacheDir, "tool-exports"), reference).exists())
        val cancelled = ToolExports.stage(context, "Cancelled")
        ToolExports.finish(context, cancelled, null)
        assertFalse(File(File(context.cacheDir, "tool-exports"), cancelled).exists())
        assertEquals(text, target.readText())
    }
    @Test fun journalPlaysItsRealRecordingAndDeletingOnlyRemovesTheEntry() {
        val file = fixture("journal-fixture.wav", "music-tone.wav")
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val entry = VideoJournalEntry(title = "Practice session", date = "2026-11-21", note = "My first recording", mediaUri = uri.toString(), audio = true)
        Graph.library.editCreatorTools { it.copy(journal = listOf(entry)) }
        screen { VideoJournalScreen(it) }
        compose.onNodeWithText("Play recording").performScrollTo().performClick()
        compose.waitUntil(10000) { Graph.player.state.value.isPlaying || Graph.player.state.value.error != null }
        assertNull(Graph.player.state.value.error); assertTrue(Graph.player.state.value.audioOnly)
        assertTrue(file.exists())
        Graph.library.editCreatorTools { it.copy(journal = emptyList()) }
        assertTrue(file.exists())
    }
    @Test fun journalFormValidatesDatesAndSavesDatedNotes() {
        screen { VideoJournalScreen(it) }
        enter("Entry title", "A quiet afternoon"); enter("Date YYYY-MM-DD", "2026-11-21"); enter("Journal note", "A local note, with no upload.")
        compose.onNodeWithText("Save entry").performScrollTo().performClick()
        assertEquals("2026-11-21", Graph.library.data.value.creatorTools.journal.single().date)
        compose.onAllNodesWithText("A local note, with no upload.").onLast().performScrollTo()
        snapshot("free-video-journal")
    }
    @Test fun licenceRegisterStoresPermissionEvidenceAndShowsExpiryWithoutVerificationClaims() {
        screen { LicenceRegisterScreen(it) }
        compose.onNodeWithText("New record").performClick()
        enter("Media title", "Piano recording"); enter("Rights holder", "Original musician")
        enter("Licence / permitted use", "Written permission for this project")
        enter("Expiry YYYY-MM-DD (optional)", "2000-01-01"); enter("Evidence / notes", "Permission email retained by me")
        compose.onNodeWithText("Save record").assertIsDisplayed().performClick()
        snapshot("free-licence-save-result")
        assertEquals("Saving the form must create a record", 1, Graph.library.data.value.creatorTools.licences.size)
        assertEquals("Permission email retained by me", Graph.library.data.value.creatorTools.licences.single().evidence)
        compose.onNodeWithText("Expired · 2000-01-01").performScrollTo().assertIsDisplayed()
        snapshot("free-licence-register")
    }
    @Test fun budgetAddsDecimalExpensesExactlyAndCsvMatchesTheActualLedger() {
        screen(glass = true) { ProductionBudgetScreen(it) }
        enter("Project name", "Weekend film"); enter("Budget limit", "10.00")
        compose.onNodeWithText("Create budget").performScrollTo().performClick()
        enter("Expense name", "Travel"); enter("Amount", "0.10")
        compose.onNodeWithText("Add expense").performScrollTo().performClick()
        enter("Expense name", "Props"); enter("Amount", "0.20")
        compose.onNodeWithText("Add expense").performScrollTo().performClick()
        val budget = Graph.library.data.value.creatorTools.budgets.single()
        assertEquals(30L, budget.spentMinor); assertEquals(970L, budget.remainingMinor)
        assertTrue(budget.csv().contains("0.30"))
        compose.onNodeWithText("Spent BDT 0.30\nRemaining BDT 9.70").performScrollTo().assertIsDisplayed()
        snapshot("free-production-budget")
    }
    @Test fun citationFormGeneratesAnActualShareableSourceReference() {
        screen(glass = true) { CitationScreen(it) }
        enter("Title", "Open learning"); enter("Creator", "Example teacher"); enter("Source URL", "https://example.org/lesson")
        enter("Year (optional)", "2026"); enter("Timestamp HH:MM:SS (optional)", "00:01:20")
        compose.onNodeWithText("Generate citation").performScrollTo().performClick()
        compose.onNodeWithText("Citation preview").assertIsDisplayed()
        snapshot("free-source-citation")
        compose.onNodeWithText("Open learning — Example teacher (2026) (at 00:01:20)", substring = true).assertIsDisplayed()
    }
    @Test fun incognitoPreventsSavingScriptsButDoesNotBlockEphemeralReading() = runBlocking<Unit> {
        Graph.settings.update { it.copy(incognito = true) }
        compose.waitUntil(5000) { Graph.settingsState.value.incognito }
        screen { TeleprompterScreen(it) }
        enter("Script title", "Private"); enter("Script", "Do not persist")
        compose.onNodeWithText("Save script").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Read script").assertIsEnabled()
        assertTrue(Graph.library.data.value.creatorTools.scripts.isEmpty())
    }
    @Test fun downloadsDefaultIsCompactButSummaryAndFiltersRemainAvailable() {
        val record = DownloadRecord("compact-audio", VideoItem("https://example.org/audio", "A favourite recording"), DownloadKind.AUDIO,
            qualityLabel = "Original", fileName = "recording.mp3", status = DownloadStatus.COMPLETED, totalBytes = 5242880)
        Graph.downloads.upsert(record)
        screen(glass = true) { DownloadsScreen(it) }
        compose.onNodeWithText("Batch actions").assertDoesNotExist()
        compose.onNodeWithText("Reset filters").assertDoesNotExist()
        snapshot("free-clean-downloads")
        compose.onNodeWithContentDescription("Download summary").performClick()
        compose.onNodeWithText("1 completed files", substring = true).assertExists()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Download options").performClick()
        compose.onNodeWithText("All statuses").assertIsDisplayed()
    }
}
