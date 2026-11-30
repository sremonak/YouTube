package com.vidora.app

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState as collectAsStateForGate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import androidx.test.platform.app.InstrumentationRegistry
import com.vidora.app.data.*
import com.vidora.app.download.*
import com.vidora.app.player.PlayerUiState
import com.vidora.app.ui.Routes
import com.vidora.app.ui.components.VideoActions
import com.vidora.app.ui.screens.*
import com.vidora.app.ui.theme.VidoraTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Actual Compose interactions + local persistence/player APIs; no private YouTube claims. */
class CollectionUpgradeGateTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var originalLibrary: String
    private lateinit var originalSettings: AppSettings
    private var originalDownloads = emptyList<DownloadRecord>()
    private val alpha = VideoItem("https://www.youtube.com/watch?v=abcdefghijk", "Alpha piano lesson", uploader = "Calm creator", duration = 40)
    private val beta = alpha.copy(url = "https://www.youtube.com/watch?v=bcdefghijkl", title = "Beta guitar lesson", duration = 600)
    private val gamma = alpha.copy(url = "https://www.youtube.com/watch?v=cdefghijklm", title = "Gamma documentary", duration = 1400)
    private val actions = VideoActions({}, {}, {}, {})

    @Before fun prepare() = runBlocking {
        originalLibrary = Graph.library.exportJson()
        originalSettings = Graph.settings.flow.first()
        originalDownloads = Graph.downloads.items.value
        Graph.settings.update { it.copy(incognito = false, autoRegionByIp = false, autoUpdateCheck = false,
            sponsorBlock = false, stableVolume = false, prefetchNext = false, persistQueue = false, saveHistory = false, saveSearchHistory = true, shortsFit = false, glassUi = false) }
        instrumentation.runOnMainSync { Graph.player.stop() }
        Graph.library.importJson("{}")
        originalDownloads.forEach { Graph.downloads.remove(it.id) }
        val media = File(context.cacheDir, "collection-long.mp4")
        instrumentation.context.assets.open("synthetic-long.mp4").use { input -> media.outputStream().use { input.copyTo(it) } }
        Graph.streamOverride = { url ->
            val item = listOf(alpha, beta, gamma).first { it.url == url }
            StreamDetails(item, "Offline collection fixture", -1, -1,
                listOf(VideoOption(media.toURI().toString(), 999, 90, 15, "90p", "video/mp4", "mp4", "avc1.42E01E", false, 0, media.length())),
                emptyList(), null, null, emptyList(), emptyList(), emptyList(), null)
        }
    }
    @After fun cleanup() = runBlocking {
        instrumentation.runOnMainSync { Graph.player.stop() }
        Graph.library.importJson(originalLibrary)
        Graph.downloads.items.value.forEach { Graph.downloads.remove(it.id) }
        originalDownloads.forEach { Graph.downloads.upsert(it) }
        Graph.streamOverride = null
        Graph.discoveryOverride = null
        Graph.settings.update { originalSettings }
    }
    private fun screen(glass: Boolean = false, content: @Composable (NavHostController) -> Unit) {
        compose.setContent {
            VidoraTheme(AppSettings(dynamicColor = false, glassUi = glass)) {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "fixture") {
                    composable("fixture") { content(nav) }
                    composable(Routes.PLAYER) { Text("Player destination") }
                    composable(Routes.LOCAL_PLAYLIST) { LocalPlaylistScreen(nav, actions, it.arguments?.getString("id").orEmpty()) }
                }
            }
        }
    }
    private fun snapshot(name: String) {
        compose.waitForIdle()
        fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command).use {
            java.io.FileInputStream(it.fileDescriptor).bufferedReader().readText()
        }
        shell("mkdir -p /sdcard/Download/vidora-ui-snapshots")
        shell("screencap -p /sdcard/Download/vidora-ui-snapshots/$name.png")
        assertTrue(shell("ls /sdcard/Download/vidora-ui-snapshots/$name.png").trim().endsWith("/$name.png"))
    }

    @Test fun libraryFiltersSelectMatchingAndConfirmationNeverRemoveOtherCollections() {
        val id = Graph.library.createPlaylistFrom("Kept playlist", listOf(alpha, beta))
        Graph.library.toggleWatchLater(alpha); Graph.library.toggleWatchLater(beta); Graph.library.toggleWatchLater(gamma)
        Graph.library.addHistory(alpha)
        screen { ManagedLibraryScreen(it, actions, "later") }
        compose.onNodeWithText("Search this collection").performTextReplacement("alpha calm")
        compose.onNodeWithText("1 matching videos").assertIsDisplayed()
        compose.onNodeWithText("Select").performClick()
        compose.onNodeWithText("Select matching").performClick()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        snapshot("upgrade-library")
        compose.onNodeWithText("Actions").performClick()
        compose.onNodeWithText("Remove locally").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(3, Graph.library.data.value.watchLater.size)
        compose.onNodeWithText("Actions").performClick()
        compose.onNodeWithText("Remove locally").performClick()
        compose.onNodeWithText("Remove locally").performClick()
        compose.waitUntil(5000) { Graph.library.data.value.watchLater.size == 2 }
        assertTrue(Graph.library.data.value.watchLater.none { it.url == alpha.url })
        assertEquals(2, Graph.library.playlist(id)!!.videos.size)
        assertEquals(1, Graph.library.data.value.history.size)
    }

    @Test fun bookmarkCreationPrivacyRenameAndBackupRoundTrip() {
        screen { BookmarkSheet(PlayerUiState(current = alpha), {}) }
        compose.onNodeWithText("Save current moment").performClick()
        compose.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("Important intro")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5000) { Graph.library.data.value.bookmarks.size == 1 }
        val bookmark = Graph.library.data.value.bookmarks.single()
        assertEquals("Important intro", bookmark.label)
        assertTrue(Graph.library.data.value.history.isEmpty())
        val backup = Graph.library.exportJson()
        Graph.library.removeBookmark(bookmark.id)
        assertTrue(Graph.library.importJson(backup))
        Graph.library.renameBookmark(bookmark.id, "Renamed intro")
        compose.onNodeWithText("Renamed intro").assertIsDisplayed()
        runBlocking { Graph.settings.update { it.copy(incognito = true) } }
        compose.onNodeWithText("Bookmarks are hidden and cannot be saved in incognito.").assertIsDisplayed()
        compose.onNodeWithText("Save current moment").assertDoesNotExist()
        assertEquals(1, Graph.library.data.value.bookmarks.size)
    }

    @Test fun savedMomentStartsAtRequestedTimeAndQueueToolsKeepCurrentPlayback() {
        screen { Text("Player fixture") }
        instrumentation.runOnMainSync { Graph.player.play(alpha, listOf(alpha, beta, gamma), startPositionMs = 12_000) }
        compose.waitUntil(20_000) { Graph.player.state.value.isPlaying }
        instrumentation.runOnMainSync {
            assertTrue("Requested timestamp was lost to automatic resume", Graph.player.exoPlayer.currentPosition >= 11_500)
            Graph.player.moveQueueItem(0, 1)
            assertEquals(alpha.url, Graph.player.state.value.current?.url)
            assertEquals(1, Graph.player.state.value.queueIndex)
            Graph.player.shuffleUpcoming()
            Graph.player.clearUpcoming()
            assertEquals(listOf(beta.url, alpha.url), Graph.player.state.value.queue.map { it.url })
            assertTrue(Graph.player.exoPlayer.isPlaying)
            Graph.player.enqueueAll(listOf(beta, gamma, gamma))
            assertEquals(3, Graph.player.state.value.queue.size)
        }
    }

    @Test fun downloadsSearchAndBatchCancelProtectCompletedFiles() {
        fun record(id: String, status: DownloadStatus, kind: DownloadKind = DownloadKind.VIDEO) =
            DownloadRecord(id, alpha, kind, qualityLabel = "720p", fileName = "$id.mp4", status = status, totalBytes = 1024)
        Graph.downloads.upsert(record("fixture-completed", DownloadStatus.COMPLETED, DownloadKind.AUDIO))
        Graph.downloads.upsert(record("fixture-active", DownloadStatus.QUEUED))
        Graph.downloads.upsert(record("fixture-failed", DownloadStatus.FAILED))
        screen { DownloadsScreen(it) }
        compose.onNodeWithText("Search downloads").performTextReplacement("fixture-active")
        compose.onNodeWithText("Search downloads").performImeAction()
        compose.onNodeWithTag("download-details-fixture-active", useUnmergedTree = true).assertWidthIsAtLeast(140.dp)
        snapshot("upgrade-downloads")
        compose.onNodeWithContentDescription("Download options").performClick()
        compose.onNodeWithText("Batch actions").performClick()
        compose.onNodeWithText("Cancel matching active").performClick()
        compose.onNodeWithText("Keep downloading").performClick()
        assertEquals(DownloadStatus.QUEUED, Graph.downloads.get("fixture-active")!!.status)
        compose.onNodeWithContentDescription("Download options").performClick()
        compose.onNodeWithText("Batch actions").performClick()
        compose.onNodeWithText("Cancel matching active").performClick()
        compose.onNodeWithText("Cancel downloads").performClick()
        compose.waitUntil(5000) { Graph.downloads.get("fixture-active")?.status == DownloadStatus.CANCELLED }
        assertEquals(DownloadStatus.COMPLETED, Graph.downloads.get("fixture-completed")!!.status)
        assertEquals(DownloadStatus.FAILED, Graph.downloads.get("fixture-failed")!!.status)
        Downloads.cancel(context, "fixture-completed")
        assertEquals(DownloadStatus.COMPLETED, Graph.downloads.get("fixture-completed")!!.status)
        compose.onNodeWithText("Reset filters").performClick()
        compose.onNodeWithContentDescription("Download options").performClick()
        compose.onNodeWithText("All statuses").performClick()
        compose.onNodeWithText("Completed").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Audio · 720p · ${com.vidora.app.util.Format.bytes(1024)}").assertExists()
    }

    @Test fun playlistSearchAndDuplicateDoNotMutateTheOriginal() {
        val id = Graph.library.createPlaylistFrom("Original playlist", listOf(beta, alpha, gamma))
        screen { LocalPlaylistScreen(it, actions, id) }
        compose.onNodeWithText("Search this collection").performTextReplacement("alpha")
        compose.onNodeWithText("1 matching videos").assertIsDisplayed()
        compose.onNodeWithText("Playlist tools").performClick()
        compose.onNodeWithText("Duplicate playlist").performClick()
        compose.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("Independent copy")
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(5000) { Graph.library.data.value.playlists.size == 2 }
        val copy = Graph.library.data.value.playlists.first { it.id != id }
        assertEquals(listOf(beta, alpha, gamma), copy.videos)
        Graph.library.reorderPlaylist(copy.id, CollectionOrder.TITLE)
        Graph.library.removeFromPlaylist(copy.id, beta.url)
        assertEquals(listOf(beta, alpha, gamma), Graph.library.playlist(id)!!.videos)
        assertEquals(listOf(alpha, gamma), Graph.library.playlist(copy.id)!!.videos)
    }

    @Test fun searchHistoryClearRequiresConfirmationAndLeavesWatchHistory() {
        Graph.library.addSearch("A saved search"); Graph.library.addHistory(alpha)
        screen { SearchScreen(it, actions, "") }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Clear search history").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Clear search history").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, Graph.library.data.value.searchHistory.size)
        compose.onNodeWithText("Clear search history").performClick()
        compose.onNodeWithText("Clear").performClick()
        compose.waitUntil(5000) { Graph.library.data.value.searchHistory.isEmpty() }
        assertEquals(1, Graph.library.data.value.history.size)
    }
    @Test fun orvixaBrandKeepsLauncherAliasesAndMigratesOnlyTheDefaultName() {
        assertEquals("Orvixa", context.applicationInfo.loadLabel(context.packageManager).toString())
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_ACTIVITIES or android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS)
        val aliases = info.activities.orEmpty().filter { it.name.contains(".alias.L_") }
        assertEquals(24, aliases.size)
        assertEquals("Orvixa", aliases.first { it.name.endsWith("L_classic_vidora") }.loadLabel(context.packageManager).toString())
        assertTrue(context.getString(R.string.widget_label).startsWith("Orvixa"))
        runBlocking {
            Graph.settings.update { it.copy(displayName = "Vidora") }
            assertEquals("Orvixa", Graph.settings.flow.first().displayName)
            Graph.settings.update { it.copy(displayName = "My theatre") }
            assertEquals("My theatre", Graph.settings.flow.first().displayName)
        }
    }

    @Test fun studyNoteCanBeEditedSearchedAndBackedUpWithoutChangingTimestamp() {
        val id = Graph.library.saveBookmark(alpha, 12_345, "Opening example")
        screen { BookmarksScreen(it) }
        compose.onNodeWithText("Moment actions").performClick()
        compose.onNodeWithText("Edit note").performClick()
        compose.onNodeWithText("Notes for this moment").performTextReplacement("Quadratic equations: revisit this example")
        compose.onNodeWithText("Save note").performClick()
        compose.waitUntil(5000) { Graph.library.data.value.bookmarks.single().note.isNotBlank() }
        compose.onNodeWithText("Search saved moments").performTextReplacement("quadratic example")
        compose.onNodeWithText("Opening example").assertIsDisplayed()
        assertEquals(12_345L, Graph.library.data.value.bookmarks.single().positionMs)
        val backup = Graph.library.exportJson()
        Graph.library.updateBookmarkNote(id, "")
        assertTrue(Graph.library.importJson(backup))
        assertTrue(Graph.library.data.value.bookmarks.single().note.contains("Quadratic"))
        snapshot("orvixa-study-notes")
    }

    @Test fun playlistPinAppearsInQuickAccessAndSurvivesBackup() {
        val id = Graph.library.createPlaylistFrom("Practice playlist", listOf(alpha, beta))
        var library by androidx.compose.runtime.mutableStateOf(false)
        screen { if (library) LibraryScreen(it, actions) else LocalPlaylistScreen(it, actions, id) }
        compose.onNodeWithText("Playlist tools").performClick()
        compose.onNodeWithText("Pin to Quick access").performClick()
        compose.waitUntil(5000) { Graph.library.playlist(id)!!.pinned }
        val backup = Graph.library.exportJson()
        Graph.library.togglePlaylistPin(id)
        Graph.library.importJson(backup)
        assertTrue(Graph.library.playlist(id)!!.pinned)
        compose.runOnIdle { library = true }
        compose.onNodeWithText("Quick access").assertIsDisplayed()
        compose.onAllNodesWithText("Practice playlist").onFirst().assertIsDisplayed()
        snapshot("orvixa-quick-access")
    }

    @Test fun customSleepDurationIsValidatedExtendableAndSurvivesLocalPlayback() {
        var open by androidx.compose.runtime.mutableStateOf(true)
        screen { if (open) CustomSleepDialog({ open = false }) { Graph.player.setSleepTimer(it); open = false } else Text("Timer set") }
        compose.onNodeWithText("Minutes (1–240)").performTextReplacement("0")
        compose.onNodeWithText("Start timer").assertIsNotEnabled()
        compose.onNodeWithText("Minutes (1–240)").performTextReplacement("17")
        compose.onNodeWithText("Start timer").assertIsEnabled().performClick()
        instrumentation.runOnMainSync {
            val deadline = Graph.player.state.value.sleepTimerElapsedAt
            assertTrue(deadline > android.os.SystemClock.elapsedRealtime() + 16 * 60_000)
            assertTrue(Graph.player.extendSleepTimer(5))
            assertTrue(Graph.player.state.value.sleepTimerElapsedAt >= deadline + 5 * 60_000 - 1000)
            val extended = Graph.player.state.value.sleepTimerElapsedAt
            Graph.player.playLocal(alpha, android.net.Uri.fromFile(File(context.cacheDir, "collection-long.mp4")), false)
            assertEquals(extended, Graph.player.state.value.sleepTimerElapsedAt)
            Graph.player.setSleepTimer(0)
            assertEquals(0L, Graph.player.state.value.sleepTimerElapsedAt)
            assertFalse(Graph.player.extendSleepTimer(5))
        }
    }

    @Test fun sectionRepeatReallySeeksBackAndClearsOutsideTheRangeOrOnAnotherVideo() {
        screen { Text("Offline A–B fixture") }
        instrumentation.runOnMainSync { Graph.player.play(alpha) }
        compose.waitUntil(20_000) { Graph.player.state.value.isPlaying }
        val loops = java.util.concurrent.atomic.AtomicInteger()
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo, reason: Int) {
                if (reason == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK && newPosition.positionMs in 11_900L..12_100L) loops.incrementAndGet()
            }
        }
        try {
            instrumentation.runOnMainSync {
                Graph.player.exoPlayer.pause()
                Graph.player.seekTo(12_000)
                assertTrue(Graph.player.setSectionStart())
                Graph.player.seekTo(14_000)
                Graph.player.exoPlayer.addListener(listener)
                assertTrue(Graph.player.setSectionEnd())
                Graph.player.exoPlayer.play()
            }
            compose.waitUntil(12_000) { loops.get() >= 2 }
            instrumentation.runOnMainSync {
                assertEquals(alpha.url, Graph.player.state.value.current?.url)
                Graph.player.seekTo(25_000)
                assertEquals(-1L, Graph.player.state.value.sectionEndMs)
                assertTrue(Graph.player.setSectionStart())
                Graph.player.seekTo(27_000)
                assertTrue(Graph.player.setSectionEnd())
                Graph.player.play(beta)
                assertEquals(-1L, Graph.player.state.value.sectionStartMs)
            }
        } finally { instrumentation.runOnMainSync { Graph.player.exoPlayer.removeListener(listener) } }
    }


    @Test fun portablePlaylistPreviewDoesNotMutateUntilConfirmedAndKeepsOriginals() {
        val original = Graph.library.createPlaylistFrom("Original", listOf(gamma))
        val file = PlaylistFiles.decode(PlaylistFiles.encode(LocalPlaylist("source", "Imported lessons", listOf(alpha, beta))))
        screen {
            var visible by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            if (visible) PlaylistImportPreview(file, { visible = false }) {
                Graph.library.createPlaylistFrom(file.name, PlaylistFiles.videos(file)); visible = false
            }
            else androidx.compose.material3.TextButton(onClick = { visible = true }) { Text("Preview again") }
        }
        compose.onNodeWithText("Create playlist").assertIsDisplayed()
        assertEquals(1, Graph.library.data.value.playlists.size)
        snapshot("orvixa-playlist-preview")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, Graph.library.data.value.playlists.size)
        compose.onNodeWithText("Preview again").performClick()
        compose.onNodeWithText("Create playlist").performClick()
        compose.waitUntil(5000) { Graph.library.data.value.playlists.size == 2 }
        assertEquals(listOf(gamma), Graph.library.playlist(original)!!.videos)
        assertEquals(listOf(alpha, beta), Graph.library.data.value.playlists.last().videos)
    }

    @Test fun savedSearchRestoresProviderAndFiltersAndRemainsSeparateFromHistory() {
        val requested = java.util.concurrent.CopyOnWriteArrayList<String>()
        Graph.discoveryOverride = DiscoveryRepository(
            youtubeSearch = { _, _ -> error("Wrong provider") }, peerSearch = { error("Wrong provider") },
            commonsSearch = { q -> requested += q; PageResult(listOf(Entry.Video(alpha), Entry.Video(gamma))) })
        Graph.library.saveSearch(SavedSearch("study", "Long Commons lessons", "orvixa-filter-fixture", "COMMONS", "VIDEOS", "LONG", "ANY", true))
        Graph.library.addSearch("Disposable history")
        screen { SearchScreen(it, actions, "") }
        compose.onNodeWithText("Saved searches (1)").performClick()
        snapshot("orvixa-saved-searches")
        compose.onNodeWithText("Long Commons lessons").performClick()
        compose.waitUntil(10000) { requested.isNotEmpty() }
        assertEquals("orvixa-filter-fixture", requested.first())
        compose.onNodeWithText("Filters (3)").assertIsDisplayed()
        compose.waitUntil(5000) { compose.onAllNodesWithText(gamma.title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(alpha.title).assertDoesNotExist()
        Graph.library.clearSearchHistory()
        assertEquals(1, Graph.library.data.value.savedSearches.size)
        runBlocking { Graph.settings.update { it.copy(incognito = true) } }
        compose.onNodeWithText("Saved searches (1)").assertDoesNotExist()
    }

    @Test fun explicitSpeedMemoryAppliesOnlyToItsVideoAndIsIgnoredInPrivateMode() {
        instrumentation.runOnMainSync { Graph.player.play(alpha, listOf(alpha, beta)) }
        compose.waitUntil(10000) { Graph.player.state.value.details != null }
        screen {
            val state by Graph.player.state.collectAsStateForGate()
            SpeedSheet(state.speed, {})
        }
        compose.onNode(isToggleable()).performClick()
        compose.waitUntil(5000) { Graph.library.data.value.videoSpeeds.size == 1 }
        compose.onNodeWithText("1.5x").performScrollTo().performClick()
        compose.waitUntil(5000) { Graph.library.data.value.videoSpeeds.single().speed == 1.5f }
        snapshot("orvixa-video-speed")
        instrumentation.runOnMainSync { Graph.player.play(beta, listOf(alpha, beta)) }
        compose.waitUntil(10000) { Graph.player.state.value.details != null }
        assertEquals(1f, Graph.player.state.value.speed)
        instrumentation.runOnMainSync { Graph.player.play(alpha, listOf(alpha, beta)) }
        compose.waitUntil(10000) { Graph.player.state.value.details != null }
        assertEquals(1.5f, Graph.player.state.value.speed)
        runBlocking { Graph.settings.update { it.copy(incognito = true) } }
        compose.waitUntil(5000) { Graph.player.state.value.speed == 1f }
        instrumentation.runOnMainSync { Graph.player.setSpeed(2f) }
        assertEquals(1.5f, Graph.library.data.value.videoSpeeds.single().speed)
        compose.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test fun transcriptSearchUsesActualCueTimestampsToSeekTheOfflinePlayer() {
        instrumentation.runOnMainSync { Graph.player.play(alpha) }
        compose.waitUntil(10000) { Graph.player.state.value.details != null }
        val track = SubtitleOption("https://example.com/fixture.vtt", "en", "English", false, "text/vtt")
        val text = "WEBVTT\n\n00:00:12.345 --> 00:00:14.000\nQuadratic example\n\n00:00:25.000 --> 00:00:28.000\nFinal practice"
        screen {
            val state by Graph.player.state.collectAsStateForGate()
            TranscriptSheet(state.copy(details = state.details?.copy(subtitles = listOf(track))), {}, { TranscriptParser.parse(text) })
        }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Quadratic example").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Find in transcript").performTextReplacement("quadratic")
        compose.onNodeWithText("Final practice").assertDoesNotExist()
        compose.onNodeWithText("Find in transcript").performImeAction()
        compose.onNodeWithText("Quadratic example").assertIsDisplayed()
        snapshot("orvixa-transcript")
        compose.onNodeWithText("Quadratic example").performClick()
        instrumentation.runOnMainSync {
            assertTrue("Timestamp seeks the actual player", Graph.player.exoPlayer.currentPosition in 12345..15500)
        }
    }

    @Test fun musicSearchUsesMusicSongsAndActuallyPlaysAudioWithAQueue() {
        // Independent URLs prevent a previous video's cached extraction from replacing this audio fixture.
        val firstSong = alpha.copy(url = "https://www.youtube.com/watch?v=musictone01", title = "Fixture music one", duration = 12)
        val secondSong = beta.copy(url = "https://www.youtube.com/watch?v=musictone02", title = "Fixture music two", duration = 12)
        val requested = java.util.concurrent.CopyOnWriteArrayList<Pair<String, SearchFilter>>()
        Graph.discoveryOverride = DiscoveryRepository(youtubeSearch = { query, filter ->
            requested += query to filter
            PageResult(listOf(Entry.Video(firstSong), Entry.Video(secondSong)))
        }, peerSearch = { error("Music must use YouTube") }, commonsSearch = { error("Music must use YouTube") })
        val tone = File(context.cacheDir, "music-tone.wav")
        instrumentation.context.assets.open("music-tone.wav").use { input -> tone.outputStream().use { input.copyTo(it) } }
        Graph.streamOverride = { url -> StreamDetails(if (url == firstSong.url) firstSong else secondSong, "Generated audio fixture", -1, -1,
            emptyList(), listOf(AudioOption(tone.toURI().toString(), 999, 128, "audio/wav", "wav", "pcm", null, tone.length())),
            null, null, emptyList(), emptyList(), emptyList(), null) }
        screen(glass = true) { MusicScreen(it, actions) }
        compose.waitUntil(5000) { compose.onAllNodesWithText(firstSong.title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("music-search").performTextReplacement("piano fixture music")
        compose.onNodeWithTag("music-search").performImeAction()
        compose.waitUntil(5000) { requested.any { it.first == "piano fixture music" } }
        assertTrue(requested.all { it.second == SearchFilter.MUSIC })
        compose.waitUntil(5000) { compose.onAllNodesWithText(firstSong.title).fetchSemanticsNodes().isNotEmpty() }
        snapshot("personal-music")
        compose.onNodeWithContentDescription("Play songs").performClick()
        compose.waitUntil(10000) { Graph.player.state.value.error != null || (Graph.player.state.value.isPlaying && Graph.player.state.value.audio != null) }
        assertNull("Music playback error", Graph.player.state.value.error)
        instrumentation.runOnMainSync {
            assertTrue(Graph.player.state.value.audioOnly)
            assertNotNull("The real player selected an audio decoder", Graph.player.exoPlayer.audioFormat)
            assertEquals(2, Graph.player.state.value.queue.size)
            Graph.player.playNext()
        }
        compose.waitUntil(10000) { Graph.player.state.value.current?.url == secondSong.url && Graph.player.state.value.isPlaying }
        assertNull(Graph.player.state.value.error)
    }

    @Test fun chosenDeviceFilePlaysResumesAndForgettingNeverDeletesTheSource() {
        val file = File(context.cacheDir, "collection-long.mp4")
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val entry = DeviceMediaFiles.single(context, uri)
        Graph.library.addDeviceMedia(listOf(entry))
        screen { DeviceLibraryScreen(it) }
        compose.onNodeWithText("Search device media").performTextReplacement("collection")
        compose.onNodeWithText("Search device media").performImeAction()
        compose.onNodeWithText(entry.name).assertIsDisplayed()
        snapshot("personal-device-media")
        compose.onNodeWithText(entry.name).performClick()
        compose.waitUntil(10000) { Graph.player.state.value.localFile && Graph.player.state.value.isPlaying }
        instrumentation.runOnMainSync { Graph.player.seekTo(12345); Graph.player.stop() }
        assertTrue(Graph.library.data.value.devicePositions.single().positionMs >= 12345)
        instrumentation.runOnMainSync { Graph.player.play(entry.video) }
        compose.waitUntil(10000) { Graph.player.state.value.isPlaying }
        instrumentation.runOnMainSync { assertTrue(Graph.player.exoPlayer.currentPosition >= 12345) }
        Graph.library.removeDeviceMedia(entry.uri)
        assertTrue(file.exists())
        assertTrue(Graph.library.data.value.deviceMedia.isEmpty())
    }

    @Test fun subtitleFileControlsChangeRealTimingAndClearOnTheNextVideo() {
        instrumentation.runOnMainSync { Graph.player.play(alpha) }
        compose.waitUntil(10000) { Graph.player.state.value.details != null }
        val cues = TranscriptParser.parse("WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nA real timed line")
        instrumentation.runOnMainSync { Graph.player.setExternalCaptions("Fixture subtitles.srt", cues) }
        screen {
            val state by Graph.player.state.collectAsStateForGate()
            ExternalCaptionSheet(state, {})
        }
        compose.onNodeWithText("+500 ms").performClick()
        assertEquals(500L, Graph.player.state.value.externalCaptionOffsetMs)
        compose.onNodeWithText("−500 ms").performClick()
        assertEquals(0L, Graph.player.state.value.externalCaptionOffsetMs)
        compose.onNodeWithText("+500 ms").performClick()
        compose.onNodeWithText("Reset").performClick()
        assertEquals(0L, Graph.player.state.value.externalCaptionOffsetMs)
        snapshot("personal-subtitle-timing")
        instrumentation.runOnMainSync { Graph.player.play(beta) }
        assertNull(Graph.player.state.value.externalCaptionName)
        assertTrue(Graph.player.state.value.externalCaptionCues.isEmpty())
    }

    @Test fun statisticsMeasureActualPlaybackAndPrivatePlaybackDoesNotChangeTotals() {
        runBlocking { Graph.settings.update { it.copy(saveHistory = true) }; Graph.player.awaitSettings() }
        val file = File(context.cacheDir, "collection-long.mp4")
        val local = VideoItem("content://fixture/statistics", "Measured local playback", platform = "Device")
        instrumentation.runOnMainSync { Graph.player.playLocal(local, android.net.Uri.fromFile(file), false) }
        compose.waitUntil(10000) { Graph.player.state.value.isPlaying }
        assertTrue("History must exist before testing that statistics cleanup preserves it", Graph.library.data.value.history.isNotEmpty())
        val start = android.os.SystemClock.elapsedRealtime()
        compose.waitUntil(5000) { android.os.SystemClock.elapsedRealtime() - start >= 2200 }
        instrumentation.runOnMainSync { Graph.player.togglePlay() }
        val recorded = Graph.library.data.value.listeningDays.sumOf { it.videoMs + it.audioMs }
        assertTrue("Measured elapsed playback was flushed", recorded in 500..7000)
        screen { ListeningDashboardScreen(it) }
        compose.onNodeWithText("90 days").performScrollTo().performClick()
        val periodBounds = compose.onNodeWithText("90 days").fetchSemanticsNode().boundsInRoot
        assertTrue("Period chip must remain one line on compact phones", periodBounds.height <= 48 * context.resources.displayMetrics.density + 1)
        compose.onNodeWithText("7 days").performScrollTo().performClick()
        snapshot("personal-listening-totals")
        runBlocking { Graph.settings.update { it.copy(incognito = true) }; Graph.player.awaitSettings() }
        compose.waitForIdle()
        instrumentation.runOnMainSync { Graph.player.togglePlay() }
        val privateStart = android.os.SystemClock.elapsedRealtime()
        compose.waitUntil(5000) { android.os.SystemClock.elapsedRealtime() - privateStart >= 1200 }
        instrumentation.runOnMainSync { Graph.player.togglePlay() }
        assertEquals(recorded, Graph.library.data.value.listeningDays.sumOf { it.videoMs + it.audioMs })
        runBlocking { Graph.settings.update { it.copy(incognito = false) }; Graph.player.awaitSettings() }
        compose.onNodeWithText("Clear playback statistics").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertFalse(Graph.library.data.value.listeningDays.isEmpty())
        compose.onNodeWithText("Clear playback statistics").performClick()
        compose.onNodeWithText("Clear totals").performClick()
        assertTrue(Graph.library.data.value.listeningDays.isEmpty())
        assertTrue(Graph.library.data.value.history.isNotEmpty())
    }

    @Test fun smartPlaylistRuleDialogCreatesLiveMatchesWithoutCopyingSavedVideos() {
        Graph.library.toggleFavorite(alpha); Graph.library.toggleFavorite(beta)
        screen { SmartPlaylistsScreen(it) }
        compose.onNodeWithText("Create rule").performClick()
        compose.onNodeWithText("Rule name").performTextReplacement("Long lessons")
        compose.onNodeWithText("Minimum minutes (0–600)").performTextReplacement("5")
        compose.onNodeWithText("Save rule").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText(beta.title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(alpha.title).assertDoesNotExist()
        assertTrue(Graph.library.data.value.playlists.isEmpty())
        snapshot("personal-smart-playlist")
        Graph.library.toggleFavorite(beta)
        compose.waitUntil(5000) { compose.onAllNodesWithText(beta.title).fetchSemanticsNodes().isEmpty() }
        assertEquals(1, Graph.library.data.value.smartPlaylists.size)
    }

    @Test fun storagePreviewCancelAndDeleteKeepUnselectedFilesAndActiveDownloads() {
        val first = File(context.cacheDir, "managed-a.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val second = File(context.cacheDir, "managed-b.mp4").apply { writeBytes(byteArrayOf(4, 5)) }
        fun record(id: String, file: File, video: VideoItem) = DownloadRecord(id, video, DownloadKind.VIDEO, qualityLabel = "Fixture", fileName = file.name,
            status = DownloadStatus.COMPLETED, uri = file.toURI().toString())
        Graph.downloads.upsert(record("managed-a", first, alpha.copy(title = "Managed A")))
        Graph.downloads.upsert(record("managed-b", second, beta.copy(title = "Managed B")))
        Graph.downloads.upsert(record("active-kept", second, gamma).copy(status = DownloadStatus.RUNNING))
        screen { StorageManagerScreen(it) }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Managed A").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Managed A").performClick()
        compose.onNodeWithText("Review deletion (1)").performClick()
        snapshot("personal-storage-preview")
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(first.exists()); assertTrue(second.exists())
        compose.onNodeWithText("Review deletion (1)").performClick()
        compose.onNodeWithText("Delete files").performClick()
        compose.waitUntil(5000) { Graph.downloads.get("managed-a") == null }
        assertFalse(first.exists()); assertTrue(second.exists())
        assertNotNull(Graph.downloads.get("managed-b")); assertNotNull(Graph.downloads.get("active-kept"))
        assertFalse(Storage.deleteChecked(context, record("denied", first, alpha).copy(uri = "content://invalid.provider/missing")))
    }
}
