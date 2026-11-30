@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.vidora.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Serializable
data class LibrarySnapshot(val format: String = "orvixa-library", val version: Int = 1, @kotlinx.serialization.EncodeDefault val createdAt: Long = System.currentTimeMillis(), val library: LibraryData)

data class SnapshotPreview(val snapshot: LibrarySnapshot) {
    val summary: String get() = snapshot.library.let { d ->
        "${d.history.size} history items · ${d.favorites.size} likes · ${d.watchLater.size} watch later · ${d.playlists.size} playlists · ${d.bookmarks.size} saved moments · ${d.subscriptions.size} channels · ${d.podcasts.size} podcasts · ${d.savedQueues.size} queues · ${d.deviceMedia.size} device entries · ${d.creatorTools.scripts.size} scripts · ${d.creatorTools.journal.size} journal entries · ${d.creatorTools.licences.size} licences · ${d.creatorTools.budgets.size} budgets\n\nReplaces this device's library, including saved searches, rules, speeds and listening totals. Audio/video files, account credentials and settings are not included. Device file permissions are not transferred; you may need to choose those files again."
    }
}
object SnapshotCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun encode(data: LibraryData): String = json.encodeToString(LibrarySnapshot.serializer(), LibrarySnapshot(library = data))
    fun preview(text: String): SnapshotPreview {
        require(text.toByteArray(Charsets.UTF_8).size <= BackupFiles.MAX_BYTES) { "Snapshot is too large" }
        val s = json.decodeFromString(LibrarySnapshot.serializer(), text)
        require(s.format == "orvixa-library" && s.version == 1 && s.createdAt > 0) { "Unsupported snapshot format/version" }
        s.library.creatorTools.checked()
        require(s.library.savedQueues.size <= 100 && s.library.podcasts.size <= 100) { "Snapshot exceeds collection limits" }
        s.library.savedQueues.forEach { it.checked() }
        s.library.podcasts.forEach { feed ->
            require(TranscriptHttp.permittedUrl(feed.url) && feed.episodes.size <= 1000) { "Invalid podcast feed" }
            feed.episodes.forEach { require(TranscriptHttp.permittedUrl(it.audioUrl)) { "Invalid podcast audio" } }
        }
        return SnapshotPreview(s)
    }
}

class LibrarySnapshots(private val context: Context) {
    private val prefs = context.getSharedPreferences("library_snapshots", Context.MODE_PRIVATE)
    var folder: String
        get() = prefs.getString("folder", "").orEmpty()
        set(value) { prefs.edit().putString("folder", value).apply() }
    private fun tree() = DocumentFile.fromTreeUri(context, Uri.parse(folder))?.takeIf { it.canRead() } ?: error("Choose an accessible backup folder")
    suspend fun list(): List<DocumentFile> = withContext(Dispatchers.IO) {
        tree().listFiles().filter { it.isFile && it.name?.startsWith("Orvixa-library-") == true && it.name?.endsWith(".json") == true }
            .sortedByDescending { it.name }
    }
    suspend fun create(data: LibraryData): String = withContext(Dispatchers.IO) {
        val text = SnapshotCodec.encode(data)
        require(text.toByteArray(Charsets.UTF_8).size <= BackupFiles.MAX_BYTES) { "Library exceeds the 8 MiB snapshot limit" }
        val target = tree().takeIf { it.canWrite() } ?: error("Backup folder is not writable")
        val name = "Orvixa-library-${SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())}-${UUID.randomUUID().toString().take(6)}.json"
        val file = target.createFile("application/json", name) ?: error("Could not create snapshot")
        try {
            (context.contentResolver.openOutputStream(file.uri, "wt") ?: error("Could not open snapshot")).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        } catch (t: Exception) { file.delete(); throw t }
        name
    }
    suspend fun preview(uri: Uri): SnapshotPreview = withContext(Dispatchers.IO) {
        val text = (context.contentResolver.openInputStream(uri) ?: error("Cannot open snapshot")).use { BackupFiles.readText(it) }
        SnapshotCodec.preview(text)
    }
}
