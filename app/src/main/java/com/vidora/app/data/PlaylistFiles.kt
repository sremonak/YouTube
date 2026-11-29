package com.vidora.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI

@Serializable
data class PlaylistFile(val format: String, val version: Int, val name: String, val videos: List<PlaylistFileVideo>)
@Serializable
data class PlaylistFileVideo(val url: String, val title: String, val uploader: String? = null,
                             val duration: Long = 0, val platform: String = "YouTube", val isShort: Boolean = false)

/** Portable single-playlist format, not a complete library restore or an executable link file. */
object PlaylistFiles {
    const val MAX_BYTES = 1024 * 1024
    const val MAX_VIDEOS = 1000
    const val FORMAT = "orvixa-playlist"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    private fun webUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)

    private fun validate(file: PlaylistFile): PlaylistFile {
        require(file.format == FORMAT && file.version == 1) { "Unsupported playlist format" }
        require(file.name.isNotBlank() && file.name.length <= 120) { "Invalid playlist name" }
        require(file.videos.size <= MAX_VIDEOS) { "Too many videos" }
        require(file.videos.all { webUrl(it.url) && it.url.length <= 8192 && it.title.length <= 500 &&
            (it.uploader?.length ?: 0) <= 300 && it.duration in 0..31_536_000L && it.platform.length <= 80 }) { "Invalid video metadata" }
        return file.copy(name = file.name.trim(), videos = file.videos.distinctBy { it.url })
    }
    fun encode(playlist: LocalPlaylist): String {
        val file = validate(PlaylistFile(FORMAT, 1, playlist.name, playlist.videos.map {
            PlaylistFileVideo(it.url, it.title, it.uploader, it.duration, it.platform, it.isShort)
        }))
        return json.encodeToString(PlaylistFile.serializer(), file).also {
            require(it.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Playlist file is too large" }
        }
    }
    fun decode(text: String): PlaylistFile {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Playlist file is too large" }
        return validate(json.decodeFromString(PlaylistFile.serializer(), text))
    }
    fun videos(file: PlaylistFile): List<VideoItem> = validate(file).videos.map {
        VideoItem(it.url, it.title.ifBlank { it.url }, uploader = it.uploader, duration = it.duration, platform = it.platform, isShort = it.isShort)
    }
}
