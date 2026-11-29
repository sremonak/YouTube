package com.vidora.app

import com.vidora.app.data.*
import com.vidora.app.download.*
import com.vidora.app.util.DeveloperContact
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ListeningHubUpgradeTest {
    private val rss = """<rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel><title>Learning &amp; Music</title><item><title>Episode one</title><description><![CDATA[<p>A clear voice</p>]]></description><itunes:duration>01:02:03</itunes:duration><enclosure url="https://cdn.example.org/one.mp3?x=1&amp;y=2" type="audio/mpeg"/></item><item><title>Relative audio</title><enclosure url="/two.m4a" type="audio/mp4"/></item><item><title>Insecure</title><enclosure url="http://example.org/no.mp3" type="audio/mpeg"/></item><item><title>Video</title><enclosure url="https://example.org/no.mp4" type="video/mp4"/></item></channel></rss>"""
    @Test fun rssParsesNamespacesEntitiesDescriptionsAndAudioOnly() {
        val feed = PodcastParser.parse(rss, "https://example.org/feed.xml")
        assertEquals("Learning & Music", feed.title)
        assertEquals(2, feed.episodes.size)
        assertEquals(3723L, feed.episodes[0].duration)
        assertEquals("A clear voice", feed.episodes[0].description)
        assertEquals("https://example.org/two.m4a", feed.episodes[1].audioUrl)
        assertTrue(feed.episodes[0].audioUrl.contains("&y=2"))
    }
    @Test fun atomFeedAndDuplicateEnclosures() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom"><title>Atom</title><entry><title>A</title><link rel="enclosure" href="https://example.org/a.ogg" type="audio/ogg"/><published>2026-11-21</published></entry><entry><title>B</title><link rel="enclosure" href="https://example.org/a.ogg" type="audio/ogg"/></entry></feed>"""
        val f = PodcastParser.parse(xml, "https://example.org/feed")
        assertEquals(1, f.episodes.size); assertEquals("2026-11-21", f.episodes.single().date)
    }
    @Test fun rejectsDtdEntitiesOversizeEmptyAndHtml() {
        listOf("<!DOCTYPE rss [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><rss/>", "<html><body>site</body></html>", "<rss><channel/></rss>", "<rss>" + "<nested>".repeat(100) + "x" + "</nested>".repeat(100) + "</rss>", " ".repeat(PodcastParser.MAX_BYTES + 1)).forEach { bad ->
            assertTrue(runCatching { PodcastParser.parse(bad, "https://example.org/feed") }.isFailure)
        }
    }
    @Test fun canonicalAudioIdSurvivesUnsubscribeAndRejectsUnsafeSchemes() {
        val url = "https://cdn.example.org/audio.mp3?token=a%2Fb&episode=4"
        val id = PodcastAudio.id(url)
        assertEquals(url, PodcastAudio.url(id))
        assertEquals("audio/mpeg", PodcastAudio.details(id).audioStreams.single().mime)
        assertEquals("Original · MP3", Downloads.audioChoices(PodcastAudio.details(id)).single().label)
        assertEquals("MP3 audio", Downloads.audioChoices(PodcastAudio.details(id)).single().detail)
        listOf("http://example.org/a", "file:///tmp/a", "https://user:password@example.org/a").forEach { assertTrue(runCatching { PodcastAudio.id(it) }.isFailure) }
        assertTrue(runCatching { PodcastAudio.url("youtube:abc") }.isFailure)
        val m4a = PodcastAudio.id("https://cdn.example.org/episode?id=123", "audio/mp4")
        assertEquals("audio/mp4", PodcastAudio.details(m4a).audioStreams.single().mime)
        assertEquals("m4a", PodcastAudio.details(m4a).audioStreams.single().suffix)
    }
    @Test fun profilesSetSpeedEqAndSilenceWithoutChangingPrivacyOrLibrarySettings() {
        val start = AppSettings(incognito = true, saveHistory = false, defaultSpeed = 2f, volumeBoost = 1000, bassBoost = 500)
        ListeningProfile.entries.forEach { p ->
            val s = p.apply(start)
            assertTrue(p.matches(s)); assertEquals(p.speed, s.defaultSpeed); assertEquals(p.silence, s.skipSilence)
            assertEquals(5, s.eqBands.split(',').size); assertTrue(s.incognito); assertFalse(s.saveHistory)
            assertEquals(-1, s.eqPreset); assertEquals(0, s.volumeBoost)
        }
    }
    @Test fun namedQueuesAndPodcastsRoundTripInLegacyLibraryBackup() {
        val feed = PodcastParser.parse(rss, "https://example.org/feed")
        val queue = SavedQueue(name = "Evening", items = feed.episodes.map { it.video(feed.title) }, index = 1, positionMs = 42000, audioOnly = true).checked()
        val data = LibraryData(savedQueues = listOf(queue), podcasts = listOf(feed))
        val encoded = Json.encodeToString(LibraryData.serializer(), data)
        assertEquals(2, Regex("\"updatedAt\":").findAll(encoded).count())
        val restored = Json.decodeFromString(LibraryData.serializer(), encoded)
        assertEquals(data, restored); assertEquals(1, restored.savedQueues.single().index); assertEquals(42000L, restored.savedQueues.single().positionMs)
        assertTrue(Json.decodeFromString(LibraryData.serializer(), "{}").savedQueues.isEmpty())
    }
    @Test fun queueValidationRejectsEmptyBadIndexDuplicatesAndBlankName() {
        val v = VideoItem("https://example.org/a", "A")
        val q = SavedQueue(name = "Test", items = listOf(v), index = 0, positionMs = 0, audioOnly = false)
        assertEquals("Test", q.checked().name)
        listOf(q.copy(name = " "), q.copy(items = emptyList()), q.copy(index = 1), q.copy(positionMs = -1), q.copy(items = listOf(v, v))).forEach { assertTrue(runCatching { it.checked() }.isFailure) }
    }
    @Test fun snapshotPreviewIsNonMutatingVersionedAndIncludesNewCollections() {
        val feed = PodcastParser.parse(rss, "https://example.org/feed")
        val q = SavedQueue(name = "Speech", items = listOf(feed.episodes.first().video(feed.title)), index = 0, positionMs = 19000, audioOnly = true)
        val data = LibraryData(podcasts = listOf(feed), savedQueues = listOf(q))
        val text = SnapshotCodec.encode(data)
        assertEquals(data, SnapshotCodec.preview(text).snapshot.library)
        assertTrue(SnapshotCodec.preview(text).summary.contains("1 podcasts"))
        assertTrue(SnapshotCodec.preview(text).summary.contains("not included"))
        assertTrue(runCatching { SnapshotCodec.preview(text.replace("\"version\":1", "\"version\":99")) }.isFailure)
        assertTrue(runCatching { SnapshotCodec.preview("{}") }.isFailure)
        assertEquals(19000L, data.savedQueues.single().positionMs)
    }
    @Test fun schedulesSerializeWithoutLosingEarliestTimeOrConstraints() {
        val r = DownloadRecord("pending", VideoItem("https://example.org/v", "Video"), DownloadKind.AUDIO, qualityLabel = "original", fileName = "a.mp3", scheduledAt = 1893456000000L, scheduledWifiOnly = true, requiresCharging = true)
        val text = Json.encodeToString(DownloadRecord.serializer(), r)
        assertEquals(r, Json.decodeFromString(DownloadRecord.serializer(), text))
        assertTrue(DownloadDashboard.active(r.status))
        assertFalse(DownloadDashboard.active(r.copy(status = DownloadStatus.CANCELLED).status))
        val old = text.replace(",\"scheduledAt\":1893456000000", "").replace(",\"scheduledWifiOnly\":true", "").replace(",\"requiresCharging\":true", "")
        assertEquals(0L, Json.decodeFromString(DownloadRecord.serializer(), old).scheduledAt)
    }
    @Test fun publicContactDetailsMatchApprovedInternationalNumberAndEmail() {
        assertEquals("01874292574", DeveloperContact.PHONE)
        assertEquals("https://wa.me/8801874292574", DeveloperContact.WHATSAPP_URL)
        assertEquals("mailto:mdsahriar934@gmail.com", DeveloperContact.EMAIL_URL)
    }
}
