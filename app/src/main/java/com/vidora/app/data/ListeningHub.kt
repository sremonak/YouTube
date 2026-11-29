@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.vidora.app.data

import kotlinx.serialization.Serializable
import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrl

@Serializable
data class PodcastSubscription(val url: String, val title: String, val episodes: List<PodcastEpisode>, @kotlinx.serialization.EncodeDefault val updatedAt: Long = System.currentTimeMillis())
@Serializable
data class PodcastEpisode(val title: String, val audioUrl: String, val mime: String = "audio/mpeg", val description: String = "", val date: String = "", val duration: Long = 0) {
    fun video(show: String) = VideoItem(PodcastAudio.id(audioUrl, mime), title, uploader = show, duration = duration, uploadedText = date, platform = "Podcast")
}
@Serializable
data class SavedQueue(val id: String = UUID.randomUUID().toString(), val name: String, val items: List<VideoItem>, val index: Int, val positionMs: Long, val audioOnly: Boolean, @kotlinx.serialization.EncodeDefault val updatedAt: Long = System.currentTimeMillis()) {
    fun checked(): SavedQueue {
        require(name.trim().isNotEmpty() && name.length <= 80) { "Use a queue name of 1–80 characters" }
        require(items.isNotEmpty() && items.size <= 200 && index in items.indices) { "Queue must contain 1–200 items and a valid current item" }
        require(items.map { it.url }.distinct().size == items.size && positionMs >= 0) { "Invalid queue" }
        return copy(name = name.trim())
    }
}

enum class ListeningProfile(val label: String, val description: String, val speed: Float, val silence: Boolean, val bands: String) {
    MUSIC("Music", "1× · full pauses · warm EQ", 1f, false, "250,100,0,100,200"),
    PODCAST("Podcast", "1.2× · skip silence · voice EQ", 1.2f, true, "-200,0,250,300,0"),
    STUDY("Study", "0.9× · full pauses · clear voice EQ", 0.9f, false, "-100,0,150,200,0");
    fun apply(s: AppSettings) = s.copy(defaultSpeed = speed, skipSilence = silence, eqEnabled = true, eqPreset = -1, eqBands = bands, bassBoost = 0, volumeBoost = 0)
    fun matches(s: AppSettings) = s.defaultSpeed == speed && s.skipSilence == silence && s.eqEnabled && s.eqPreset == -1 && s.eqBands == bands && s.bassBoost == 0 && s.volumeBoost == 0
}

/** Canonical self-contained IDs keep saved queues/backups playable even after unsubscribing. */
object PodcastAudio {
    const val PREFIX = "orvixa-podcast:"
    fun id(url: String, mime: String = ""): String {
        require(TranscriptHttp.permittedUrl(url)) { "Podcast audio requires an HTTPS URL without credentials" }
        val suffix = when (mime.substringBefore(';').trim().lowercase()) { "audio/mp4", "audio/x-m4a" -> "m4a"; "audio/ogg", "audio/opus", "application/ogg" -> "ogg"; "audio/webm" -> "webm"; "audio/mpeg", "audio/mp3" -> "mp3"; else -> "" }
        return PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray(Charsets.UTF_8)) + if (suffix.isNotBlank()) ".$suffix" else ""
    }
    fun url(id: String): String {
        require(id.startsWith(PREFIX) && id.length <= 16000) { "Invalid podcast episode" }
        val url = String(java.util.Base64.getUrlDecoder().decode(id.removePrefix(PREFIX).substringBefore('.')), Charsets.UTF_8)
        require(TranscriptHttp.permittedUrl(url)) { "Podcast audio requires HTTPS" }
        return url
    }
    fun details(id: String): StreamDetails {
        val url = url(id)
        val ext = if (id.removePrefix(PREFIX).contains('.')) id.substringAfterLast('.') else url.toHttpUrl().encodedPath.substringAfterLast('.').lowercase()
        val suffix = when (ext) { "m4a", "mp4" -> "m4a"; "ogg", "opus" -> "ogg"; "webm" -> "webm"; else -> "mp3" }
        val mime = when (suffix) { "m4a" -> "audio/mp4"; "ogg" -> "audio/ogg"; "webm" -> "audio/webm"; else -> "audio/mpeg" }
        return StreamDetails(VideoItem(id, "", platform = "Podcast"), "Native RSS podcast audio. Respect the publisher's licence.", -1, -1,
            emptyList(), listOf(AudioOption(url, 0, 0, mime, suffix, null, null, -1)), null, null, emptyList(), emptyList(), emptyList(), "Podcast", source = "Podcast RSS")
    }
}
