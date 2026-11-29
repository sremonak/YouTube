package com.vidora.app

import com.vidora.app.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress

class DiscoveryStudyUpgradeTest {
    private val captions = """WEBVTT

NOTE not a cue
00:00:01.000 --> 00:00:02.000
Do not display this note

cue-one
00:00:12.345 --> 00:00:14.500 align:start
<v Teacher><b>Quadratic</b> &amp; equations &#65; &#x1F600;</v>
Second line

2
00:01:02,000 --> 00:01:03,000
Practice

00:00:09.000 --> 00:00:08.000
Invalid order

00:00:99.000 --> 00:01:40.000
Invalid second

STYLE
::cue { color: red }
"""
    @Test fun actualVttAndSrtKeepRealTimesDecodeEntitiesAndSkipMetadata() {
        val cues = TranscriptParser.parse(captions)
        assertEquals(2, cues.size)
        assertEquals(12345L, cues.first().startMs)
        assertEquals(14500L, cues.first().endMs)
        assertEquals("Quadratic & equations A 😀\nSecond line", cues.first().text)
        assertTrue(TranscriptParser.matches(cues.first(), "  EQUATIONS quadratic "))
        assertFalse(TranscriptParser.matches(cues.first(), "missing"))
        assertEquals(62000L, cues.last().startMs)
        assertTrue(TranscriptParser.parse("No captions available").isEmpty())
        assertTrue(TranscriptParser.parse("<html>Login</html>").isEmpty())
    }
    @Test fun captionInputAndCueCountsAreBounded() {
        assertTrue(runCatching { TranscriptParser.parse("x".repeat(TranscriptParser.MAX_BYTES + 1)) }.isFailure)
        val tooMany = (0..TranscriptParser.MAX_CUES).joinToString("\n\n") { "00:00:01.000 --> 00:00:02.000\nCue $it" }
        assertTrue(runCatching { TranscriptParser.parse(tooMany) }.isFailure)
    }
    @Test fun transcriptRepositoryUsesOnlyChosenTrackAndPropagatesCancellation() = runBlocking {
        val requested = mutableListOf<String>()
        val repo = TranscriptRepository { url -> requested += url; captions }
        val track = SubtitleOption("https://example.com/captions.vtt", "en", "English", false, "text/vtt")
        assertEquals(2, repo.load(track).size)
        assertEquals(listOf(track.url), requested)
        assertTrue(runCatching { repo.load(track.copy(url = "file:///private/captions")) }.isFailure)
        assertEquals(1, requested.size)
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val slow = TranscriptRepository {
            try { started.complete(Unit); awaitCancellation() } finally { cancelled.complete(Unit) }
        }
        val job = launch { slow.load(track) }
        started.await(); job.cancelAndJoin()
        assertTrue(cancelled.isCompleted)
    }
    @Test fun captionPolicyRejectsPrivateAddressesCredentialsAndCleartext() {
        listOf("127.0.0.1", "0.0.0.0", "10.1.1.1", "192.168.1.1", "169.254.1.1", "::1", "fc00::1").forEach {
            assertFalse(it, TranscriptHttp.permittedAddress(InetAddress.getByName(it)))
        }
        assertTrue(TranscriptHttp.permittedAddress(InetAddress.getByName("8.8.8.8")))
        assertFalse(TranscriptHttp.permittedUrl("http://example.com/captions"))
        assertFalse(TranscriptHttp.permittedUrl("https://user:pass@example.com/captions"))
    }
    @Test fun playlistRoundTripIncludesOrderButExcludesPersonalFields() {
        val first = VideoItem("https://www.youtube.com/watch?v=abcdefghijk", "First", uploader = "Teacher", duration = 60)
        val second = first.copy(url = "https://commons.wikimedia.org/video", title = "Second", platform = "Commons")
        val original = LocalPlaylist("private-id", "Practice", listOf(second, first), pinned = true)
        val text = PlaylistFiles.encode(original)
        assertFalse(text.contains("private-id")); assertFalse(text.contains("pinned")); assertFalse(text.contains("history"))
        val decoded = PlaylistFiles.decode(text)
        assertEquals("Practice", decoded.name)
        assertEquals(listOf(second, first), PlaylistFiles.videos(decoded))
        assertEquals(2, PlaylistFiles.decode(text.replace("\"version\": 1", "\"future\": true, \"version\": 1")).videos.size)
        assertEquals(2, PlaylistFiles.videos(decoded.copy(videos = decoded.videos + decoded.videos.first())).size)
    }
    @Test fun malformedUnsupportedOversizedAndUnsafePlaylistFilesAreRejected() {
        val item = PlaylistFileVideo("https://example.com/video", "Title")
        val valid = PlaylistFile(PlaylistFiles.FORMAT, 1, "Test", listOf(item))
        val json = Json { encodeDefaults = true }
        listOf(valid.copy(format = "library"), valid.copy(version = 99), valid.copy(name = " "),
            valid.copy(videos = List(1001) { item }), valid.copy(videos = listOf(item.copy(url = "file:///etc/passwd"))),
            valid.copy(videos = listOf(item.copy(url = "javascript:alert(1)"))),
            valid.copy(videos = listOf(item.copy(duration = -1)))).forEach {
            assertTrue(runCatching { PlaylistFiles.decode(json.encodeToString(PlaylistFile.serializer(), it)) }.isFailure)
        }
        assertTrue(runCatching { PlaylistFiles.decode("{}") }.isFailure)
        assertTrue(runCatching { PlaylistFiles.decode("x".repeat(PlaylistFiles.MAX_BYTES + 1)) }.isFailure)
    }
    @Test fun savedSearchAndSpeedBackupsAreAdditiveAndUnknownEnumsFallBack() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(LibraryData.serializer(), "{}")
        assertTrue(old.savedSearches.isEmpty()); assertTrue(old.videoSpeeds.isEmpty())
        val preset = SavedSearch("s", "Lessons", "piano", "COMMONS", "VIDEOS", "LONG", "WEEK", true)
        val data = old.copy(savedSearches = listOf(preset), videoSpeeds = listOf(VideoSpeed("video", 1.5f)))
        assertEquals(data, json.decodeFromString(LibraryData.serializer(), json.encodeToString(LibraryData.serializer(), data)))
        assertEquals(VideoSource.ALL, preset.copy(source = "future").resolvedSource)
        assertEquals(DurationFilter.ANY, preset.copy(duration = "future").resolvedDuration)
        assertEquals(DateFilter.ANY, preset.copy(date = "future").resolvedDate)
    }
    @Test fun speedMemoryIsOptInVideoScopedAndIgnoredInIncognito() {
        val entries = listOf(VideoSpeed("one", 1.75f), VideoSpeed("broken", 99f))
        assertEquals(1.75f, VideoSpeedMemory.next(entries, "one", null, 1f, 1f, false))
        assertEquals(1f, VideoSpeedMemory.next(entries, "two", "one", 1.75f, 1f, false))
        assertEquals(1.25f, VideoSpeedMemory.next(entries, "two", null, 1.25f, 1f, false))
        assertEquals(1f, VideoSpeedMemory.next(entries, "one", null, 1.25f, 1f, true))
        assertNull(VideoSpeedMemory.saved(entries, "broken"))
        assertFalse(VideoSpeedMemory.valid(Float.NaN)); assertFalse(VideoSpeedMemory.valid(Float.POSITIVE_INFINITY))
    }
}
