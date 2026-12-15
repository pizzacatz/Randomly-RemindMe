package io.github.pizzacatz.randremind.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import kotlin.math.max

/** Decode a picked image, scaled so its longest side is at most [limit]. */
fun importImage(c: Context, uri: Uri, limit: Int): Bitmap? = runCatching {
    val b = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val k = max(info.size.width, info.size.height).toFloat() / limit
        if (k > 1) d.setTargetSize((info.size.width / k).toInt().coerceAtLeast(1), (info.size.height / k).toInt().coerceAtLeast(1))
    } else c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
    val k = max(b.width, b.height).toFloat() / limit
    if (k > 1.01f) Bitmap.createScaledBitmap(b, (b.width / k).toInt().coerceAtLeast(1), (b.height / k).toInt().coerceAtLeast(1), true) else b
}.getOrNull()

fun vibrate(c: Context, timings: List<Long>) {
    val v = c.getSystemService(Vibrator::class.java) ?: return
    v.cancel()
    if (timings.any { it > 0 }) v.vibrate(VibrationEffect.createWaveform(timings.toLongArray(), -1))
}
