package com.vidora.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Private staging survives rotation while the Android document picker owns the foreground. */
object ToolExports {
    private fun directory(context: Context) = File(context.cacheDir, "tool-exports").apply { mkdirs() }
    suspend fun stage(context: Context, text: String): String = withContext(Dispatchers.IO) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        require(bytes.size <= BackupFiles.MAX_BYTES) { "Export exceeds the 8 MiB text limit" }
        val dir = directory(context)
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000 }?.forEach { it.delete() }
        val file = File.createTempFile("export-", ".tmp", dir)
        try { file.writeBytes(bytes); file.name } catch (e: Exception) { file.delete(); throw e }
    }
    private fun file(context: Context, name: String): File {
        require(name.matches(Regex("export-[A-Za-z0-9_-]+\\.tmp"))) { "Invalid export reference" }
        return File(directory(context), name)
    }
    suspend fun finish(context: Context, name: String, destination: Uri?) = withContext(Dispatchers.IO) {
        val source = file(context, name)
        try {
            if (destination != null) {
                require(destination.scheme == "content") { "Choose a document destination" }
                check(source.isFile) { "Export expired; please export again" }
                source.inputStream().use { input ->
                    (context.contentResolver.openOutputStream(destination, "wt") ?: error("Could not open destination")).use { output -> input.copyTo(output) }
                }
            }
        } finally { source.delete() }
    }
}
