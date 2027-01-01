package com.example.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.example.data.AssetMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Offline HSV-histogram palette extractor that picks two vibrant, harmonious gradient colors
 * directly from the active background or cover artwork image.
 */
object ColorExtractor {
    suspend fun extractGradientColors(
        context: Context,
        customBgUri: String?,
        bgAssetId: String,
        customCoverUri: String?,
        coverAssetId: String,
        preferCover: Boolean = false,
    ): Pair<Long, Long> = withContext(Dispatchers.IO) {
        val primary = if (preferCover) {
            loadSampleBitmap(context, customCoverUri, coverAssetId)
                ?: loadSampleBitmap(context, customBgUri, bgAssetId)
        } else {
            loadSampleBitmap(context, customBgUri, bgAssetId)
                ?: loadSampleBitmap(context, customCoverUri, coverAssetId)
        }

        if (primary == null) {
            return@withContext 0xFF7C5CFFL to 0xFF00E5C3L
        }

        try {
            val scaled = Bitmap.createScaledBitmap(primary, 48, 48, true)
            val buckets = FloatArray(24) // 24 hue bins (15 deg each)
            val rSum = FloatArray(24)
            val gSum = FloatArray(24)
            val bSum = FloatArray(24)
            val hsv = FloatArray(3)

            for (y in 0 until scaled.height) {
                for (x in 0 until scaled.width) {
                    val px = scaled.getPixel(x, y)
                    Color.colorToHSV(px, hsv)
                    val s = hsv[1]
                    val v = hsv[2]
                    // Favor rich mid-to-bright saturated tones; skip pure black / mud / blown white
                    if (v < 0.16f || v > 0.96f || s < 0.18f) continue
                    val bin = ((hsv[0] / 360f) * 24f).toInt().coerceIn(0, 23)
                    val weight = s * s * (0.4f + v * 0.6f)
                    buckets[bin] += weight
                    rSum[bin] += Color.red(px) * weight
                    gSum[bin] += Color.green(px) * weight
                    bSum[bin] += Color.blue(px) * weight
                }
            }
            if (scaled != primary) scaled.recycle()

            val ranked = (0 until 24).filter { buckets[it] > 0.05f }.sortedByDescending { buckets[it] }
            if (ranked.isEmpty()) {
                return@withContext 0xFF7C5CFFL to 0xFF00E5C3L
            }

            fun boostVibrant(bin: Int): Long {
                val w = buckets[bin].coerceAtLeast(0.001f)
                val r = (rSum[bin] / w).toInt().coerceIn(0, 255)
                val g = (gSum[bin] / w).toInt().coerceIn(0, 255)
                val b = (bSum[bin] / w).toInt().coerceIn(0, 255)
                Color.RGBToHSV(r, g, b, hsv)
                hsv[1] = hsv[1].coerceIn(0.58f, 0.95f)
                hsv[2] = hsv[2].coerceIn(0.76f, 0.98f)
                return Color.HSVToColor(255, hsv).toLong() and 0xFFFFFFFFL
            }

            val firstBin = ranked.first()
            // Pick second hue at least 3 bins (~45 deg) away for a crisp gradient contrast
            val secondBin = ranked.firstOrNull { bin ->
                val d = abs(bin - firstBin)
                minOf(d, 24 - d) >= 3
            }

            val c1 = boostVibrant(firstBin)
            val c2 = if (secondBin != null) {
                boostVibrant(secondBin)
            } else {
                // Synthesize analogous harmonious accent if image is monochromatic
                Color.colorToHSV(c1.toInt(), hsv)
                hsv[0] = (hsv[0] + 62f) % 360f
                hsv[1] = (hsv[1] * 0.92f).coerceIn(0.55f, 0.95f)
                hsv[2] = 0.95f
                Color.HSVToColor(255, hsv).toLong() and 0xFFFFFFFFL
            }
            c1 to c2
        } finally {
            primary.recycle()
        }
    }

    private fun loadSampleBitmap(context: Context, customUri: String?, assetId: String): Bitmap? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            if (!customUri.isNullOrBlank()) {
                val uri = Uri.parse(customUri)
                if (uri.scheme == "file") {
                    BitmapFactory.decodeFile(uri.path, opts)
                } else {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                }
            } else {
                val res = AssetMapper.drawableResFor(assetId)
                if (res != 0) BitmapFactory.decodeResource(context.resources, res, opts) else null
            }
        }.getOrNull()
    }
}
