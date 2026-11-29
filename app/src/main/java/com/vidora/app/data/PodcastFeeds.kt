package com.vidora.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/** Dedicated public-content transport: never reuse account cookies, interceptors or credentials. */
object PodcastNetwork {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder().cookieJar(CookieJar.NO_COOKIES).authenticator(Authenticator.NONE)
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = Dns.SYSTEM.lookup(hostname)
                    .filter(TranscriptHttp::permittedAddress).ifEmpty { throw UnknownHostException("Public podcast host required") }
            })
            .addInterceptor { chain ->
                if (!TranscriptHttp.permittedUrl(chain.request().url.toString())) throw IOException("Public HTTPS podcast URL required")
                chain.proceed(chain.request())
            }
            .addInterceptor { chain ->
                var request = chain.request()
                var response = chain.proceed(request)
                var count = 0
                while (response.code in setOf(301, 302, 303, 307, 308)) {
                    val next = response.header("Location")?.let { response.request.url.resolve(it) }
                    response.close()
                    if (++count > 5 || next == null || !TranscriptHttp.permittedUrl(next.toString())) throw IOException("Unsafe or excessive podcast redirect")
                    request = request.newBuilder().url(next!!).removeHeader("Authorization").removeHeader("Cookie").build()
                    response = chain.proceed(request)
                }
                response
            }.build()
    }
    suspend fun load(url: String): PodcastSubscription = withContext(Dispatchers.IO) {
        require(TranscriptHttp.permittedUrl(url)) { "Enter the publisher's HTTPS RSS feed URL" }
        client.newCall(Request.Builder().url(url).header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml").build()).awaitResponse().use { response ->
            if (!response.isSuccessful) throw IOException("Feed request failed (HTTP ${response.code})")
            val body = response.body ?: throw IOException("Empty feed")
            require(body.contentLength() <= PodcastParser.MAX_BYTES) { "Feed is too large" }
            PodcastParser.parse(BackupFiles.readText(body.byteStream(), PodcastParser.MAX_BYTES), response.request.url.toString()).copy(url = url)
        }
    }
}

object PodcastParser {
    const val MAX_BYTES = 2 * 1024 * 1024
    private fun Element.children(): List<Element> = (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()
    private fun Node.local() = (localName ?: nodeName.substringAfter(':')).lowercase()
    private fun Element.child(name: String) = children().firstOrNull { it.local() == name }
    private fun Element.text(name: String) = child(name)?.textContent?.trim().orEmpty().take(16000)
    private fun plain(s: String) = s.replace(Regex("<[^>]*>"), "").trim().take(4000)
    private fun duration(s: String): Long {
        val p = s.trim().split(':').map { it.toLongOrNull() ?: return 0 }
        if (p.size !in 1..3 || p.any { it !in 0..999999 }) return 0
        return p.fold(0L) { total, part -> total * 60 + part }.coerceAtMost(7 * 86400)
    }
    fun parse(xml: String, feedUrl: String): PodcastSubscription {
        require(xml.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Feed is too large" }
        require(!Regex("<!\\s*(DOCTYPE|ENTITY)", RegexOption.IGNORE_CASE).containsMatchIn(xml)) { "Feed declarations/entities are not supported" }
        // Bound structural depth before building a DOM: a small but deeply nested feed must not
        // exhaust the parser/textContent stack. DTD/entity declarations were rejected above.
        val reader = javax.xml.parsers.SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader
        reader.entityResolver = org.xml.sax.EntityResolver { _, _ -> throw org.xml.sax.SAXException("External entities are not allowed") }
        reader.contentHandler = object : org.xml.sax.helpers.DefaultHandler() {
            var depth = 0
            var nodes = 0
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: org.xml.sax.Attributes?) {
                if (++depth > 64 || ++nodes > 20000) throw org.xml.sax.SAXException("Podcast XML is too complex")
            }
            override fun endElement(uri: String?, localName: String?, qName: String?) { depth-- }
        }
        reader.parse(org.xml.sax.InputSource(java.io.StringReader(xml)))
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true; isExpandEntityReferences = false }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> throw IOException("External XML entities are not allowed") }
        val root = builder.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8))).documentElement
        require(root.local() in setOf("rss", "feed", "rdf")) { "This is not an RSS or Atom feed" }
        val channel = root.child("channel") ?: root
        val title = plain(channel.text("title")).ifBlank { "Podcast" }
        val base = feedUrl.toHttpUrlOrNull() ?: error("Invalid feed URL")
        val items = (channel.children() + if (channel !== root) root.children() else emptyList()).filter { it.local() in setOf("item", "entry") }
        val episodes = items.take(1000).mapNotNull { item ->
            val enc = item.children().firstOrNull { it.local() == "enclosure" || (it.local() == "link" && it.getAttribute("rel") == "enclosure") } ?: return@mapNotNull null
            val raw = enc.getAttribute("url").ifBlank { enc.getAttribute("href") }
            val url = base.resolve(raw)?.toString()?.takeIf(TranscriptHttp::permittedUrl) ?: return@mapNotNull null
            val mime = enc.getAttribute("type").lowercase()
            if (mime.isNotEmpty() && !mime.startsWith("audio/") && mime != "application/ogg") return@mapNotNull null
            PodcastEpisode(plain(item.text("title")).ifBlank { "Untitled episode" }, url, mime.ifBlank { "audio/mpeg" },
                plain(item.text("description").ifBlank { item.text("summary") }),
                item.text("pubdate").ifBlank { item.text("published") }.take(100), duration(item.text("duration")))
        }.distinctBy { it.audioUrl }
        require(episodes.isNotEmpty()) { "No supported HTTPS audio enclosures in this feed" }
        return PodcastSubscription(feedUrl, title, episodes)
    }
}
