package com.vidora.app

import com.vidora.app.data.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PersonalLibraryUpgradeTest {
    private val alpha = VideoItem("https://example.org/alpha", "Lesson", uploader = "Music teacher", duration = 1200)
    private val beta = alpha.copy(url = "https://example.org/beta", duration = 60, uploader = "Other artist")
    @Test fun smartRulesUseSavedCandidatesDeduplicateAndUpdateWithoutMutatingSources() {
        val library = LibraryData(favorites = listOf(alpha, beta), watchLater = listOf(alpha),
            playlists = listOf(LocalPlaylist("p", "Original", listOf(beta))), history = listOf(HistoryEntry(beta, 1)))
        val rule = SmartPlaylist("s", "Long lessons", creator = "TEACHER", minimumMinutes = 10, unwatchedOnly = true, downloadedOnly = true)
        assertEquals(listOf(alpha), PersonalLibrary.smartVideos(rule, library, listOf(alpha, beta)))
        assertTrue(PersonalLibrary.smartVideos(rule, library, emptyList()).isEmpty())
        assertTrue(PersonalLibrary.smartVideos(rule, library.copy(history = library.history + HistoryEntry(alpha, 2)), listOf(alpha)).isEmpty())
        assertEquals(listOf(alpha, beta), library.favorites)
        assertEquals(listOf(beta), library.playlists.single().videos)
        assertEquals(listOf(alpha, beta), PersonalLibrary.smartVideos(rule.copy(creator = "", minimumMinutes = 0, unwatchedOnly = false, downloadedOnly = false), library, emptyList()))
    }
    @Test fun monotonicListeningClockNeverCountsPausesBufferingSeeksSpeedOrProcessGaps() {
        val clock = ListeningClock()
        assertEquals(0L, clock.sample(0, "one", true, true))
        assertEquals(500L, clock.sample(500, "one", true, true))
        // There is deliberately no media position or speed input to inflate measured time.
        assertEquals(500L, clock.sample(1000, "one", true, true))
        assertEquals(0L, clock.sample(1500, "one", false, true))
        assertEquals(0L, clock.sample(2000, "one", true, true))
        assertEquals(0L, clock.sample(9000, "one", true, true))
        assertEquals(0L, clock.sample(9500, "two", true, true))
        assertEquals(0L, clock.sample(10000, "two", true, false))
        assertEquals(0L, clock.sample(10500, "two", true, true))
        clock.reset()
        assertEquals(0L, clock.sample(11000, "two", true, true))
        assertEquals(0L, clock.sample(10900, "two", true, true))
    }
    @Test fun externalSubtitleOffsetMovesCaptionsInsteadOfSeekingTheVideo() {
        val cues = TranscriptParser.parse("1\n00:00:01,000 --> 00:00:03,000\nFirst\n\n2\n00:00:04,000 --> 00:00:06,000\nSecond")
        assertEquals("First", ExternalCaptionTiming.at(cues, 1500, 0))
        assertEquals("", ExternalCaptionTiming.at(cues, 1500, 1000))
        assertEquals("First", ExternalCaptionTiming.at(cues, 2500, 1000))
        assertEquals("Second", ExternalCaptionTiming.at(cues, 3500, -1000))
        assertEquals("", ExternalCaptionTiming.at(cues, 6000, 0))
        assertEquals("", ExternalCaptionTiming.at(emptyList(), 0, 0))
        assertEquals("First\nOverlap", ExternalCaptionTiming.at(listOf(cues.first(), cues.first().copy(text = "Overlap")), 1000, 0))
    }
    @Test fun measuredDailyRangesExcludeFutureMalformedAndExpiredDates() {
        val today = LocalDate.of(2026, 11, 21)
        val data = listOf(ListeningDay("2026-11-21", 1000), ListeningDay("2026-11-15", 2000),
            ListeningDay("2026-11-14", 3000), ListeningDay("2026-11-22", 4000), ListeningDay("broken", 5000))
        assertEquals(2, PersonalLibrary.recentDays(data, 7, today).size)
        assertEquals(1, PersonalLibrary.recentDays(data, 1, today).size)
        assertEquals(3, PersonalLibrary.recentDays(data, 30, today).size)
    }
    @Test fun deviceFiltersAndReadOnlyMediaSupportAreBoundedToActualAudioVideoTypes() {
        val audio = DeviceMedia("content://provider/a", "Piano Practice.mp3", true)
        assertTrue(PersonalLibrary.matchesName(audio, " PRACTICE piano ", true))
        assertFalse(PersonalLibrary.matchesName(audio.copy(audio = false), "", true))
        assertTrue(DeviceMediaFiles.supported("tone.FLAC", "application/octet-stream"))
        assertTrue(DeviceMediaFiles.supported("clip.mp4", null))
        assertFalse(DeviceMediaFiles.supported("script.js", "text/javascript"))
        assertEquals("Device", audio.video.platform)
    }
    @Test fun oldBackupsDefaultNewCollectionsAndRoundTripDoesNotLoseExistingData() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(LibraryData.serializer(), "{}")
        assertTrue(old.deviceMedia.isEmpty()); assertTrue(old.smartPlaylists.isEmpty()); assertTrue(old.listeningDays.isEmpty())
        val data = old.copy(favorites = listOf(alpha), deviceMedia = listOf(DeviceMedia("content://provider/file", "File.mp4", false, 100)),
            deviceFolders = listOf("content://provider/tree/root"), devicePositions = listOf(DevicePosition("content://provider/file", 3456)),
            smartPlaylists = listOf(SmartPlaylist("s", "Rule")), listeningDays = listOf(ListeningDay("2026-11-21", 500, 1000)), listeningEnabled = false)
        assertEquals(data, json.decodeFromString(LibraryData.serializer(), json.encodeToString(LibraryData.serializer(), data)))
    }
}
