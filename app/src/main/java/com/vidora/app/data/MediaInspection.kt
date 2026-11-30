package com.vidora.app.data

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Reads only the document explicitly chosen by the user. No upload, scanning or file mutation. */
object MediaInspection {
    suspend fun inspect(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "Choose a document with the file picker" }
        currentCoroutineContext().ensureActive()
        var name = "Selected media"
        var size: Long? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { name = c.getString(0).orEmpty(); if (!c.isNull(1)) size = c.getLong(1) }
        }
        val output = StringBuilder().appendLine(name.take(500)).appendLine("Size: ${size?.let { "$it bytes" } ?: "Unknown"}")
            .appendLine("Provider MIME: ${context.contentResolver.getType(uri) ?: "Unknown"}")
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            listOf("Duration (ms)" to MediaMetadataRetriever.METADATA_KEY_DURATION,
                "Width" to MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH,
                "Height" to MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT,
                "Rotation" to MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION,
                "Bitrate (bits/s)" to MediaMetadataRetriever.METADATA_KEY_BITRATE,
                "Title" to MediaMetadataRetriever.METADATA_KEY_TITLE,
                "Artist" to MediaMetadataRetriever.METADATA_KEY_ARTIST).forEach { (label, key) ->
                retriever.extractMetadata(key)?.let { output.appendLine("$label: ${it.take(1000)}") }
            }
        } finally { retriever.release() }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            require(extractor.trackCount <= 64) { "Too many tracks" }
            output.appendLine("Tracks: ${extractor.trackCount}")
            repeat(extractor.trackCount) { index ->
                currentCoroutineContext().ensureActive()
                val f = extractor.getTrackFormat(index)
                output.appendLine().appendLine("Track ${index + 1}")
                for (key in listOf(MediaFormat.KEY_MIME, MediaFormat.KEY_WIDTH, MediaFormat.KEY_HEIGHT,
                    MediaFormat.KEY_FRAME_RATE, MediaFormat.KEY_SAMPLE_RATE, MediaFormat.KEY_CHANNEL_COUNT,
                    MediaFormat.KEY_BIT_RATE, MediaFormat.KEY_LANGUAGE, MediaFormat.KEY_DURATION)) {
                    if (f.containsKey(key)) {
                        val value = runCatching { f.getString(key) }.getOrNull()
                            ?: runCatching { f.getInteger(key).toString() }.getOrNull()
                            ?: runCatching { f.getLong(key).toString() }.getOrNull()
                            ?: runCatching { f.getFloat(key).toString() }.getOrDefault("Not reported")
                        output.appendLine("$key: ${value.take(1000)}")
                    }
                }
                val decoder = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(f) }.getOrNull()
                output.appendLine("Listed decoder: ${decoder ?: "None reported"}")
            }
        } finally { extractor.release() }
        output.appendLine().append("Decoder listing is a capability hint, not a playback/performance guarantee. No media was modified.").toString()
    }

    suspend fun sha256(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var total = 0L
        (context.contentResolver.openInputStream(uri) ?: error("Cannot open document")).use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                require(total <= 512L * 1024 * 1024) { "Hashing is limited to 512 MiB files" }
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }
}
