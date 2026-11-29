package com.vidora.app.data

import android.content.Context
import android.net.Uri
import android.os.CancellationSignal
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.InterruptedIOException

/** Read-only SAF access: no storage-wide permission, no background scan of unchosen directories. */
object DeviceMediaFiles {
    const val MAX_FILES = 1000
    private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav")
    private val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "m4v", "3gp", "avi")
    fun supported(name: String, mime: String?): Boolean = mime?.startsWith("audio/") == true || mime?.startsWith("video/") == true ||
        name.substringAfterLast('.', "").lowercase() in audioExtensions + videoExtensions
    fun audio(name: String, mime: String?) = mime?.startsWith("audio/") == true || name.substringAfterLast('.', "").lowercase() in audioExtensions
    private fun check() { if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Scan cancelled") }
    fun single(context: Context, uri: Uri, folder: String = ""): DeviceMedia {
        require(uri.scheme == "content") { "Choose a document" }
        val mime = context.contentResolver.getType(uri)
        var name = uri.lastPathSegment.orEmpty(); var bytes = 0L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { name = c.getString(0).orEmpty(); if (!c.isNull(1)) bytes = c.getLong(1).coerceAtLeast(0) }
        }
        require(supported(name, mime)) { "Choose an audio or video file" }
        return DeviceMedia(uri.toString(), name.take(500), audio(name, mime), bytes, folder)
    }
    fun folder(context: Context, tree: Uri): List<DeviceMedia> {
        require(tree.scheme == "content")
        val result = mutableListOf<DeviceMedia>()
        val visited = hashSetOf<String>()
        val root = DocumentsContract.getTreeDocumentId(tree)
        var visitedDocuments = 0
        fun scan(id: String, depth: Int) {
            check()
            require(depth <= 12 && visited.size < 500 && visitedDocuments < 10000) { "Folder too large; choose a smaller folder" }
            if (!visited.add(id)) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
            context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    check(); require(++visitedDocuments <= 10000) { "Folder too large" }
                    val child = c.getString(0) ?: continue
                    val name = c.getString(1).orEmpty(); val mime = c.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) scan(child, depth + 1)
                    else if (supported(name, mime)) {
                        require(result.size < MAX_FILES) { "More than 1,000 media files; choose a smaller folder" }
                        result += DeviceMedia(DocumentsContract.buildDocumentUriUsingTree(tree, child).toString(), name.take(500),
                            audio(name, mime), if (c.isNull(3)) 0 else c.getLong(3).coerceAtLeast(0), tree.toString())
                    }
                }
            } ?: error("Folder permission was lost. Select it again.")
        }
        scan(root, 0)
        return result.distinctBy { it.uri }.sortedBy { it.name.lowercase() }
    }
}
