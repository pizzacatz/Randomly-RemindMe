package io.github.pizzacatz.randremind.net

import android.content.Context
import android.util.Log
import android.util.Xml
import io.github.pizzacatz.randremind.data.Reminder
import io.github.pizzacatz.randremind.data.RssOrder
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

data class FeedItem(val title: String, val link: String?)

object Rss {
    private const val MAX_BYTES = 2_000_000

    /** Latest feed items; falls back to the last good copy when offline. */
    fun fetch(c: Context, r: Reminder): FeedItem? {
        val cache = File(File(c.cacheDir, "rss").apply { mkdirs() }, r.id + "-" + r.rssUrl.hashCode())
        val items = runCatching { load(r.rssUrl) }.onSuccess { cache.writeBytes(it) }.recoverCatching { Log.w("Rss", "Using cached feed", it); cache.readBytes() }
            .mapCatching { parse(it.inputStream()) }.getOrDefault(emptyList())
        return if (r.rssOrder == RssOrder.NEWEST) items.firstOrNull() else items.randomOrNull()
    }

    private fun load(url: String): ByteArray {
        val u = URL(if ("://" in url) url.trim() else "https://${url.trim()}")
        val http = u.openConnection() as HttpURLConnection
        http.connectTimeout = 4000; http.readTimeout = 4000
        try {
            if (http.responseCode != 200) error("HTTP ${http.responseCode}")
            return http.inputStream.use { s ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16_384)
                while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); check(out.size() <= MAX_BYTES) { "Feed too large" } }
                out.toByteArray()
            }
        } finally { http.disconnect() }
    }

    /** Reads RSS 2.0 and Atom. */
    fun parse(input: InputStream): List<FeedItem> {
        val p = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true); setInput(input, null) }
        val out = mutableListOf<FeedItem>()
        var inItem = false; var title = ""; var link: String? = null
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG) when {
                p.name == "item" || p.name == "entry" -> { inItem = true; title = ""; link = null }
                inItem && p.name == "title" && p.namespace.let { it.isEmpty() || "Atom" in it } -> title = text(p)
                inItem && p.name == "link" -> {
                    val href = p.getAttributeValue(null, "href")
                    if (href != null) { if (link == null || p.getAttributeValue(null, "rel") == "alternate") link = href } else link = text(p).ifBlank { link }
                }
            } else if (p.eventType == XmlPullParser.END_TAG && (p.name == "item" || p.name == "entry")) {
                inItem = false
                // Only web links are ever opened.
                if (title.isNotBlank()) out += FeedItem(title.trim(), link?.trim()?.takeIf { it.startsWith("http") })
            }
        }
        return out
    }

    private fun text(p: XmlPullParser): String {
        val sb = StringBuilder(); var depth = 1
        while (depth > 0) when (p.next()) {
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
            XmlPullParser.TEXT -> sb.append(p.text)
            XmlPullParser.END_DOCUMENT -> return sb.toString()
        }
        return sb.toString()
    }
}
