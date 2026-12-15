package io.github.pizzacatz.randremind.net

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.pizzacatz.randremind.BuildConfig
import kotlinx.serialization.json.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long)

/** Finds and installs newer APKs from this project's GitHub releases. Android itself verifies the signing key. */
object Updater {
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate); val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) { val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }; if (x != y) return x > y }
        return false
    }

    fun parse(json: String): Release? {
        val o = Json.parseToJsonElement(json).jsonObject
        val apk = o["assets"]?.jsonArray?.map { it.jsonObject }?.find { it["name"]!!.jsonPrimitive.content.endsWith(".apk") } ?: return null
        return Release(
            o["tag_name"]!!.jsonPrimitive.content.removePrefix("v"), o["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            apk["browser_download_url"]!!.jsonPrimitive.content, apk["size"]?.jsonPrimitive?.longOrNull ?: 0,
        )
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 20_000 }

    /** The newest release if it is newer than this build, else null. Throws when offline. */
    fun check(): Release? {
        val c = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
        c.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (c.responseCode == 404) return null // no releases yet
            if (c.responseCode != 200) error("GitHub answered ${c.responseCode}")
            return parse(c.inputStream.bufferedReader().readText())?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
        } finally { c.disconnect() }
    }

    fun download(context: Context, r: Release, progress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val f = File(dir, "RandomlyRemindMe-${r.version}.apk")
        val c = open(r.apkUrl)
        try {
            if (c.responseCode != 200) error("Download failed (${c.responseCode})")
            val total = if (r.size > 0) r.size else c.contentLengthLong
            c.inputStream.use { input -> f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var done = 0L
                while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; if (total > 0) progress(done.toFloat() / total) }
                if (total > 0 && done != total) error("Download was cut short")
            } }
        } finally { c.disconnect() }
        return f
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
