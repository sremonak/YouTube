package com.vidora.app.data

import com.vidora.app.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TranscriptCue(val startMs: Long, val endMs: Long, val text: String)

object TranscriptParser {
    const val MAX_BYTES = 1024 * 1024
    const val MAX_CUES = 8000
    private val timing = Regex("^\\s*([0-9:.,]+)\\s+-->\\s+([0-9:.,]+)(?:\\s+.*)?$")
    private val tags = Regex("<[^>]{0,300}>")
    private val entity = Regex("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|amp|lt|gt|quot|apos|nbsp);")
    private fun timestamp(raw: String): Long? {
        val parts = raw.replace(',', '.').split(':')
        if (parts.size !in 2..3) return null
        val seconds = parts.last().split('.')
        if (seconds.size != 2 || seconds[1].length != 3) return null
        val sec = seconds[0].toLongOrNull()?.takeIf { it in 0..59 } ?: return null
        val ms = seconds[1].toLongOrNull()?.takeIf { it in 0..999 } ?: return null
        val min = parts[parts.lastIndex - 1].toLongOrNull()?.takeIf { it in 0..59 } ?: return null
        val hour = if (parts.size == 3) parts[0].toLongOrNull()?.takeIf { it in 0..999 } ?: return null else 0
        return hour * 3_600_000 + min * 60_000 + sec * 1000 + ms
    }
    private fun plain(raw: String): String = entity.replace(tags.replace(raw, "")) { match ->
        when (val value = match.groupValues[1]) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> " "
            else -> {
                val code = if (value.startsWith("#x")) value.drop(2).toIntOrNull(16) else value.drop(1).toIntOrNull()
                if (code != null && Character.isValidCodePoint(code) && code !in 0xD800..0xDFFF && code > 0)
                    String(Character.toChars(code)) else ""
            }
        }
    }.trim().take(4000)

    fun parse(text: String): List<TranscriptCue> {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Caption file is too large" }
        val result = ArrayList<TranscriptCue>()
        val normalized = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        for (block in normalized.split(Regex("\n[ \\t]*\n"))) {
            val lines = block.lines()
            val first = lines.firstOrNull()?.trim().orEmpty()
            if (first.startsWith("NOTE") || first == "STYLE" || first == "REGION" || first.startsWith("WEBVTT")) continue
            val index = lines.take(2).indexOfFirst { timing.matches(it) }
            if (index < 0) continue
            val values = timing.matchEntire(lines[index])!!.groupValues
            val start = timestamp(values[1]) ?: continue
            val end = timestamp(values[2]) ?: continue
            if (end <= start) continue
            val caption = plain(lines.drop(index + 1).joinToString("\n"))
            if (caption.isBlank()) continue
            require(result.size < MAX_CUES) { "Too many caption cues" }
            result += TranscriptCue(start, end, caption)
        }
        return result.distinct().sortedBy { it.startMs }
    }
    fun matches(cue: TranscriptCue, query: String): Boolean {
        val text = cue.text.lowercase(Locale.ROOT)
        return query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).all { it in text }
    }
}

/** No account headers/cookies, redirects, disk cache or private-address access for caption retrieval. */
object TranscriptHttp {
    fun permittedAddress(address: InetAddress): Boolean {
        val bytes = address.address
        val uniqueLocalV6 = bytes.size == 16 && (bytes[0].toInt() and 0xfe) == 0xfc
        return !address.isAnyLocalAddress && !address.isLoopbackAddress && !address.isLinkLocalAddress &&
            !address.isSiteLocalAddress && !address.isMulticastAddress && !uniqueLocalV6
    }
    fun permittedUrl(value: String): Boolean = value.toHttpUrlOrNull()?.let {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty()
    } == true
    private val client by lazy {
        Graph.http.newBuilder().cookieJar(CookieJar.NO_COOKIES).authenticator(Authenticator.NONE)
            .followRedirects(false).followSslRedirects(false).cache(null).dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = Dns.SYSTEM.lookup(hostname)
                    .filter(::permittedAddress).ifEmpty { throw UnknownHostException("Caption host unavailable") }
            }).build()
    }
    suspend fun fetch(url: String): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(Request.Builder().url(url).header("Accept", "text/vtt, application/x-subrip, text/plain").build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(IOException("Could not load caption track"))
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val text = response.use {
                        if (!it.isSuccessful) throw IOException("Caption request failed (HTTP ${it.code})")
                        val body = it.body ?: throw IOException("Caption track was empty")
                        if (body.contentLength() > TranscriptParser.MAX_BYTES) throw IOException("Caption file is too large")
                        BackupFiles.readText(body.byteStream(), TranscriptParser.MAX_BYTES)
                    }
                    if (continuation.isActive) continuation.resume(text)
                } catch (_: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(IOException("Could not read this caption track"))
                }
            }
        })
    }
}

class TranscriptRepository(private val fetch: suspend (String) -> String = TranscriptHttp::fetch) {
    suspend fun load(track: SubtitleOption): List<TranscriptCue> {
        require(TranscriptHttp.permittedUrl(track.url)) { "Transcript requires an HTTPS caption track" }
        val raw = fetch(track.url)
        return withContext(Dispatchers.Default) { TranscriptParser.parse(raw) }
    }
}
