package com.vidora.app

import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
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

/** Local release evidence. Does not claim that a third-party publisher is always reachable. */
class ListeningHubGateTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var library: String
    private lateinit var settings: AppSettings
    private var downloads = emptyList<DownloadRecord>()
    private val feed = PodcastParser.parse("""<rss><channel><title>Orvixa learning</title><item><title>Quiet learning episode</title><description>Offline gate fixture</description><enclosure url="https://example.org/hub-a.mp3" type="audio/mpeg"/></item><item><title>Second episode</title><enclosure url="https://example.org/hub-b.mp3" type="audio/mpeg"/></item></channel></rss>""", "https://example.org/rss")
    @Before fun prepare() = runBlocking {
        library = Graph.library.exportJson(); settings = Graph.settings.flow.first(); downloads = Graph.downloads.items.value
        Graph.settings.update { it.copy(incognito = false, autoUpdateCheck = false, sponsorBlock = false, stableVolume = false, prefetchNext = false, persistQueue = false, glassUi = false) }
        instrumentation.runOnMainSync { Graph.player.stop() }
        Graph.library.importJson("{}")
        downloads.forEach { Graph.downloads.remove(it.id) }
    }
    @After fun cleanup() = runBlocking {
        instrumentation.runOnMainSync { Graph.player.stop() }
        Graph.downloads.items.value.forEach { Downloads.cancel(context, it.id); Graph.downloads.remove(it.id) }
        downloads.forEach { Graph.downloads.upsert(it) }
        Graph.library.importJson(library); Graph.settings.update { settings }
    }
    private fun screen(content: @Composable (NavHostController) -> Unit) {
        compose.setContent { VidoraTheme(AppSettings(dynamicColor = false, glassUi = false)) {
            val nav = rememberNavController()
            NavHost(nav, startDestination = "fixture") {
                composable("fixture") { content(nav) }
                composable(Routes.PLAYER) { Text("Player destination") }
                composable(Routes.PODCASTS) { PodcastsScreen(nav) }
            }
        } }
    }
    private fun snapshot(name: String) {
        compose.waitForIdle()
        instrumentation.uiAutomation.executeShellCommand("mkdir -p /sdcard/Download/vidora-ui-snapshots").use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
        instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/Download/vidora-ui-snapshots/$name.png").use {
            java.io.FileInputStream(it.fileDescriptor).readBytes()
        }
    }
    @Test fun hubNavigatesToNativePodcastSearchAndUnsubscribeNeedsConfirmation() {
        Graph.library.savePodcast(feed)
        screen { ListeningHubScreen(it) }
        snapshot("hub-overview")
        compose.onNodeWithText("Podcasts").performClick()
        compose.onNodeWithText("Search subscribed episodes").performScrollTo().performTextInput("Quiet")
        compose.onNodeWithText("Search subscribed episodes").performImeAction()
        compose.onNodeWithText("Quiet learning episode").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Second episode").assertDoesNotExist()
        snapshot("hub-podcasts")
        compose.onNodeWithText("Unsubscribe").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, Graph.library.data.value.podcasts.size)
    }
    @Test fun schedulerCreatesRealDeferredWorkAndCancellationStopsPendingRequest() = runBlocking {
        val video = feed.episodes.first().video(feed.title)
        val a = PodcastAudio.details(video.url).audioStreams.single()
        val future = System.currentTimeMillis() + 86400000
        Downloads.enqueue(context, video, DownloadChoice.Audio(a, 0), DownloadSchedule(future, true, true))
        val record = Graph.downloads.items.value.single()
        val manager = WorkManager.getInstance(context)
        val infos = manager.getWorkInfosForUniqueWork(record.id).get()
        assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
        assertEquals(future, record.scheduledAt); assertTrue(record.scheduledWifiOnly); assertTrue(record.requiresCharging)
        screen { DownloadSchedulerScreen(it) }
        compose.onNodeWithText("Cancel pending download").assertIsDisplayed()
        snapshot("hub-scheduler")
        compose.onNodeWithText("Cancel pending download").performClick()
        assertEquals(DownloadStatus.CANCELLED, Graph.downloads.get(record.id)?.status)
        assertEquals(WorkInfo.State.CANCELLED, manager.getWorkInfosForUniqueWork(record.id).get().single().state)
    }
    @Test fun nativePodcastDownloadSheetShowsScrollableTimeAndConstraintControls() {
        val video = feed.episodes.first().video(feed.title)
        screen { com.vidora.app.ui.DownloadSheet(video, {}, alwaysShowOptions = true) }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Choose start time").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Only while charging").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Download Original · MP3").performScrollTo().assertIsDisplayed()
        snapshot("hub-download-options")
    }
    @Test fun audioProfileActuallyUpdatesPlayerAndPersistedSettings() = runBlocking {
        screen { AudioProfilesScreen(it) }
        compose.onNodeWithText("Podcast").performClick()
        compose.waitUntil(5000) { Graph.player.state.value.speed == 1.2f }
        val s = Graph.settings.flow.first { ListeningProfile.PODCAST.matches(it) }
        assertTrue(s.skipSilence); assertTrue(s.eqEnabled)
        instrumentation.runOnMainSync {
            assertEquals(1.2f, Graph.player.exoPlayer.playbackParameters.speed, 0.001f)
            assertTrue(Graph.player.exoPlayer.skipSilenceEnabled)
        }
        compose.onNodeWithText("Podcast applied").assertIsDisplayed()
        compose.onNodeWithText("Could not save audio profile").assertDoesNotExist()
        snapshot("hub-audio-profiles")
    }
    @Test fun namedQueueRestoresCurrentEpisodeAndPositionFromDownloadedNativeAudio() {
        val media = File(context.cacheDir, "hub-audio.wav")
        instrumentation.context.assets.open("music-tone.wav").use { input -> media.outputStream().use { input.copyTo(it) } }
        val videos = feed.episodes.map { it.video(feed.title) }
        videos.forEachIndexed { index, v -> Graph.downloads.upsert(DownloadRecord("hub-file-$index", v, DownloadKind.AUDIO, qualityLabel = "Original", fileName = "a.wav", uri = media.toURI().toString(), status = DownloadStatus.COMPLETED)) }
        Graph.library.saveQueue(SavedQueue(name = "Evening podcast", items = videos, index = 1, positionMs = 1000, audioOnly = true))
        screen { SavedQueuesScreen(it) }
        snapshot("hub-saved-queues")
        compose.onNodeWithText("Resume").performClick()
        compose.waitUntil(10000) { Graph.player.state.value.isPlaying }
        assertEquals(videos[1].url, Graph.player.state.value.current?.url)
        assertEquals(videos, Graph.player.state.value.queue)
        instrumentation.runOnMainSync { assertTrue(Graph.player.exoPlayer.currentPosition >= 1000) }
    }
    @Test fun snapshotPreviewDoesNotRestoreUntilExplicitlyAppliedAndRejectsUnknownVersions() {
        Graph.library.savePodcast(feed)
        val encoded = SnapshotCodec.encode(Graph.library.data.value)
        Graph.library.importJson("{}")
        val preview = SnapshotCodec.preview(encoded)
        assertTrue(Graph.library.data.value.podcasts.isEmpty())
        assertTrue(runCatching { SnapshotCodec.preview(encoded.replace("\"version\":1", "\"version\":90")) }.isFailure)
        Graph.library.restoreSnapshot(preview)
        assertEquals(feed, Graph.library.data.value.podcasts.single())
        screen { SnapshotsScreen(it) }
        compose.onNodeWithText("Choose backup folder").assertIsDisplayed()
        snapshot("hub-backup-snapshots")
    }
    @Test fun developerPhotoAndBothContactsRenderWithoutAnyLiveProfile() {
        var opened = ""
        screen { androidx.compose.foundation.lazy.LazyColumn { item { DeveloperCard(null) { opened = it } } } }
        compose.onNodeWithContentDescription("Developer photo").assertIsDisplayed()
        compose.onNodeWithText("Shahriar Rahman").assertIsDisplayed()
        compose.onNodeWithText("01874292574").performScrollTo().performClick()
        assertEquals("https://wa.me/8801874292574", opened)
        compose.onNodeWithText("mdsahriar934@gmail.com").performScrollTo().performClick()
        assertEquals("mailto:mdsahriar934@gmail.com", opened)
        snapshot("hub-about-developer")
    }
}
