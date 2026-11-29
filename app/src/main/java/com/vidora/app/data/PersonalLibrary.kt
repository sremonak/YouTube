package com.vidora.app.data

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.Locale

@Serializable
data class DeviceMedia(val uri: String, val name: String, val audio: Boolean, val bytes: Long = 0, val folder: String = "") {
    val video get() = VideoItem(uri, name, platform = "Device")
}
@Serializable
data class DevicePosition(val uri: String, val positionMs: Long)
@Serializable
data class SmartPlaylist(val id: String, val name: String, val creator: String = "", val minimumMinutes: Int = 0,
    val unwatchedOnly: Boolean = false, val downloadedOnly: Boolean = false)
@Serializable
data class ListeningDay(val date: String, val videoMs: Long = 0, val audioMs: Long = 0)

object PersonalLibrary {
    fun matchesName(item: DeviceMedia, query: String, audioOnly: Boolean) = (!audioOnly || item.audio) &&
        query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).all { it in item.name.lowercase(Locale.ROOT) }
    fun smartVideos(rule: SmartPlaylist, library: LibraryData, downloaded: List<VideoItem>): List<VideoItem> {
        val downloadedUrls = downloaded.mapTo(hashSetOf()) { it.url }
        val watched = library.history.mapTo(hashSetOf()) { it.video.url }
        val candidates = (library.favorites + library.watchLater + library.playlists.flatMap { it.videos } + downloaded).distinctBy { it.url }
        return candidates.filter {
            (!rule.downloadedOnly || it.url in downloadedUrls) && (!rule.unwatchedOnly || it.url !in watched) &&
                (rule.creator.isBlank() || it.uploader.orEmpty().contains(rule.creator, true)) &&
                (rule.minimumMinutes == 0 || it.duration >= rule.minimumMinutes * 60L)
        }
    }
    fun recentDays(days: List<ListeningDay>, count: Int, today: LocalDate = LocalDate.now()): List<ListeningDay> =
        days.filter { runCatching { LocalDate.parse(it.date) in today.minusDays(count.coerceIn(1, 90).toLong() - 1)..today }.getOrDefault(false) }.sortedByDescending { it.date }
}

/** Samples monotonic real playback time, never duration/seek positions or speed-scaled time. */
class ListeningClock {
    private var previous: Long? = null
    private var previousKey: String? = null
    fun sample(now: Long, key: String?, playing: Boolean, permitted: Boolean): Long {
        val old = previous
        val result = if (old != null && key != null && key == previousKey && playing && permitted)
            (now - old).takeIf { it in 0..2000 } ?: 0 else 0
        previous = if (playing && permitted && key != null) now else null
        previousKey = if (playing && permitted) key else null
        return result
    }
    fun reset() { previous = null; previousKey = null }
}

object ExternalCaptionTiming {
    fun at(cues: List<TranscriptCue>, positionMs: Long, offsetMs: Long): String {
        val time = positionMs - offsetMs.coerceIn(-60_000, 60_000)
        // Captions are sorted by the bounded parser; preserve simultaneous lines.
        var low = 0; var high = cues.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (cues[middle].startMs <= time) low = middle + 1 else high = middle
        }
        val index = low - 1
        if (index < 0) return ""
        return cues.subList((index - 15).coerceAtLeast(0), index + 1)
            .filter { time >= it.startMs && time < it.endMs }.joinToString("\n") { it.text }
    }
}
