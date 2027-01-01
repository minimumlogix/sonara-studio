package com.example.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Movie
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight animated GIF & static sticker loader supporting API 24-37+.
 * Uses Android's built-in ImageDecoder / AnimatedImageDrawable on API 28+ and Movie on API 24-27.
 * Provides time-indexed frame extraction for ExportRenderer and live Drawable rendering for Compose.
 */
object GifFrameHelper {

    private val bitmapCache = ConcurrentHashMap<String, Bitmap>()
    @Suppress("DEPRECATION")
    private val movieCache = ConcurrentHashMap<String, Movie>()
    private val drawableCache = ConcurrentHashMap<String, AnimatedImageDrawable>()

    fun decodeStaticOrFirstFrame(context: Context, uriString: String, maxDim: Int = 360): Bitmap? {
        val key = "$uriString@$maxDim"
        bitmapCache[key]?.let { if (!it.isRecycled) return it }
        val bmp = loadBitmap(context, uriString, maxDim) ?: return null
        if (bitmapCache.size > 32) {
            val first = bitmapCache.keys.firstOrNull()
            if (first != null) bitmapCache.remove(first)
        }
        bitmapCache[key] = bmp
        return bmp
    }

    /** Draws the animated GIF (if applicable) at [timeMs] or falls back to a static Bitmap scaled into [targetWidth] x [targetHeight]. */
    fun drawStickerFrame(
        canvas: Canvas,
        context: Context,
        uriString: String,
        timeMs: Long,
        targetWidth: Float,
        targetHeight: Float,
        alphaInt: Int,
        centerCrop: Boolean = false,
        colorFilter: android.graphics.ColorFilter? = null,
        preferDeterministic: Boolean = false,
    ): Boolean {
        val isGif = uriString.lowercase().endsWith(".gif")
        @Suppress("DEPRECATION")
        if (isGif && (preferDeterministic || Build.VERSION.SDK_INT < Build.VERSION_CODES.P)) {
            val movie = loadMovie(context, uriString)
            if (movie != null && movie.width() > 0 && movie.height() > 0) {
                val duration = movie.duration().takeIf { it > 0 } ?: 1000
                movie.setTime((timeMs.coerceAtLeast(0L) % duration).toInt())
                val scale = if (centerCrop) {
                    maxOf(targetWidth / movie.width(), targetHeight / movie.height())
                } else {
                    minOf(targetWidth / movie.width(), targetHeight / movie.height())
                }
                canvas.save()
                if (centerCrop) {
                    canvas.clipRect(-targetWidth / 2f, -targetHeight / 2f, targetWidth / 2f, targetHeight / 2f)
                }
                canvas.scale(scale, scale)
                movie.draw(canvas, -movie.width() / 2f, -movie.height() / 2f)
                canvas.restore()
                return true
            }
        }
        if (isGif && !preferDeterministic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val anim = loadAnimatedDrawable(context, uriString)
            if (anim != null) {
                val w = targetWidth.toInt().coerceAtLeast(1)
                val h = targetHeight.toInt().coerceAtLeast(1)
                anim.setBounds(-w / 2, -h / 2, w / 2, h / 2)
                anim.alpha = alphaInt.coerceIn(0, 255)
                anim.colorFilter = colorFilter
                anim.draw(canvas)
                return true
            }
        }
        val maxDim = maxOf(targetWidth, targetHeight).toInt().coerceIn(360, 1440)
        val bmp = decodeStaticOrFirstFrame(context, uriString, maxDim = maxDim) ?: return false
        val scale = if (centerCrop) {
            maxOf(targetWidth / bmp.width.coerceAtLeast(1), targetHeight / bmp.height.coerceAtLeast(1))
        } else {
            minOf(targetWidth / bmp.width.coerceAtLeast(1), targetHeight / bmp.height.coerceAtLeast(1))
        }
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            alpha = alphaInt.coerceIn(0, 255)
            this.colorFilter = colorFilter
        }
        val dst = android.graphics.RectF(-drawW / 2f, -drawH / 2f, drawW / 2f, drawH / 2f)
        canvas.save()
        if (centerCrop) {
            canvas.clipRect(-targetWidth / 2f, -targetHeight / 2f, targetWidth / 2f, targetHeight / 2f)
        }
        canvas.drawBitmap(bmp, null, dst, paint)
        canvas.restore()
        return true
    }

    /** Creates an AnimatedImageDrawable for Compose AndroidView/Image preview on API 28+. */
    fun loadAnimatedDrawable(context: Context, uriString: String): AnimatedImageDrawable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        drawableCache[uriString]?.let { return it }
        return try {
            val uri = Uri.parse(uriString)
            val source = if (uri.scheme == "file" && uri.path != null) {
                android.graphics.ImageDecoder.createSource(File(uri.path!!))
            } else {
                android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            }
            val drawable = android.graphics.ImageDecoder.decodeDrawable(source)
            if (drawable is AnimatedImageDrawable) {
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                drawable.start()
                if (drawableCache.size > 16) {
                    val first = drawableCache.keys.firstOrNull()
                    if (first != null) drawableCache.remove(first)
                }
                drawableCache[uriString] = drawable
                drawable
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun loadMovie(context: Context, uriString: String): Movie? {
        movieCache[uriString]?.let { return it }
        return try {
            val uri = Uri.parse(uriString)
            val stream = if (uri.scheme == "file" && uri.path != null) {
                FileInputStream(File(uri.path!!))
            } else {
                context.contentResolver.openInputStream(uri)
            }
            stream?.use { Movie.decodeStream(it) }?.also {
                movieCache[uriString] = it
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadBitmap(context: Context, uriString: String, maxDim: Int): Bitmap? {
        return try {
            val uri = Uri.parse(uriString)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            val sample = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim, maxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                ?: run {
                    // Fallback tiny check via ImageDecoder if stream returned null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val src = if (uri.scheme == "file" && uri.path != null) {
                            android.graphics.ImageDecoder.createSource(File(uri.path!!))
                        } else {
                            android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                        }
                        val d = android.graphics.ImageDecoder.decodeDrawable(src)
                        val w = d.intrinsicWidth.coerceIn(1, maxDim)
                        val h = d.intrinsicHeight.coerceIn(1, maxDim)
                        val out = createBitmap(w, h)
                        val c = Canvas(out)
                        d.setBounds(0, 0, w, h)
                        d.draw(c)
                        out
                    } else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun openStream(context: Context, uri: Uri) =
        if (uri.scheme == "file" && uri.path != null) FileInputStream(File(uri.path!!))
        else context.contentResolver.openInputStream(uri)

    private fun calculateInSampleSize(outW: Int, outH: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (outH > reqH || outW > reqW) {
            val halfH = outH / 2
            val halfW = outW / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
