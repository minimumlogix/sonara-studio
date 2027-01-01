package com.example.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.example.data.AssetMapper
import com.example.model.BackgroundClip
import com.example.model.BackgroundFrameState
import com.example.model.BackgroundMediaKind
import com.example.model.BackgroundTimelineEvaluator
import com.example.model.BackgroundTransition
import com.example.model.SonoraProject
import com.example.ui.canvas.GifFrameHelper
import kotlin.math.abs

/**
 * Per-export cache for Background Layer clips (images, animated GIFs, and video frames).
 * Supports duration-based slideshows and loop transitions matching LiveStudioCanvas identically.
 */
class BackgroundExportCache(
    private val context: Context,
    private val width: Int,
    private val height: Int,
    private val project: SonoraProject,
    private val loadAssetBitmap: (customUri: String?, assetId: String, targetW: Int, targetH: Int) -> Bitmap?,
    private val blurFn: (Bitmap, Float) -> Bitmap,
) {
    private val staticClipBitmaps = mutableMapOf<String, Bitmap>()
    private val videoRetrievers = mutableMapOf<String, MediaMetadataRetriever>()
    private val videoLastKey = mutableMapOf<String, Long>()
    private val videoLastFrame = mutableMapOf<String, Bitmap>()
    private val colorFilter: ColorMatrixColorFilter? = buildGradeColorFilter(project)
    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun buildGradeColorFilter(project: SonoraProject): ColorMatrixColorFilter? {
        val gradeContrast = (project.fx.contrast * project.fx.lutPreset.contrast).coerceIn(0.4f, 2.2f)
        val gradeSat = (project.fx.saturation * project.fx.lutPreset.saturation).coerceIn(0f, 2.5f)
        val gradeBrightness = (project.fx.exposure * 72f).coerceIn(-96f, 96f)
        return if (abs(gradeContrast - 1f) > 0.02f || abs(gradeSat - 1f) > 0.02f || abs(gradeBrightness) > 1f) {
            val satMatrix = ColorMatrix().apply { setSaturation(gradeSat) }
            val t = 128f * (1f - gradeContrast) + gradeBrightness
            val contrastMatrix = ColorMatrix(
                floatArrayOf(
                    gradeContrast, 0f, 0f, 0f, t,
                    0f, gradeContrast, 0f, 0f, t,
                    0f, 0f, gradeContrast, 0f, t,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            satMatrix.postConcat(contrastMatrix)
            ColorMatrixColorFilter(satMatrix)
        } else null
    }

    fun hasCustomMultiMedia(): Boolean = project.media.backgroundClips.isNotEmpty()

    fun drawBackgroundFrame(
        canvas: Canvas,
        state: BackgroundFrameState,
        beatZoomScale: Float,
        cx: Float,
        cy: Float,
    ): Boolean {
        val fw = width.toFloat()
        val t = state.transitionProgress.coerceIn(0f, 1f)
        val hasTrans = state.nextClip != null && t > 0f && state.activeTransition != BackgroundTransition.NONE

        val curAlpha = when {
            !hasTrans -> 255
            state.activeTransition == BackgroundTransition.CROSSFADE ||
                state.activeTransition == BackgroundTransition.ZOOM_FADE -> ((1f - t) * 255f).toInt().coerceIn(0, 255)
            else -> 255
        }
        val curZoom = if (hasTrans && state.activeTransition == BackgroundTransition.ZOOM_FADE) 1f + t * 0.14f else 1f
        val curShiftX = if (hasTrans && state.activeTransition == BackgroundTransition.SLIDE_LEFT) -t * fw else 0f

        val drewCurrent = drawSingleClip(
            canvas = canvas,
            clip = state.currentClip,
            localMs = state.currentLocalMs,
            scale = (beatZoomScale * curZoom).coerceAtLeast(1.04f),
            shiftX = curShiftX,
            alpha = curAlpha,
            cx = cx,
            cy = cy,
        )

        var drewNext = false
        if (hasTrans && state.nextClip != null) {
            val nextAlpha = when (state.activeTransition) {
                BackgroundTransition.CROSSFADE, BackgroundTransition.ZOOM_FADE -> (t * 255f).toInt().coerceIn(0, 255)
                else -> 255
            }
            val nextZoom = if (state.activeTransition == BackgroundTransition.ZOOM_FADE) 1.12f - t * 0.12f else 1f
            val nextShiftX = if (state.activeTransition == BackgroundTransition.SLIDE_LEFT) (1f - t) * fw else 0f
            drewNext = drawSingleClip(
                canvas = canvas,
                clip = state.nextClip,
                localMs = state.nextLocalMs,
                scale = (beatZoomScale * nextZoom).coerceAtLeast(1.04f),
                shiftX = nextShiftX,
                alpha = nextAlpha,
                cx = cx,
                cy = cy,
            )
        }
        return drewCurrent || drewNext
    }

    private fun drawSingleClip(
        canvas: Canvas,
        clip: BackgroundClip,
        localMs: Long,
        scale: Float,
        shiftX: Float,
        alpha: Int,
        cx: Float,
        cy: Float,
    ): Boolean {
        if (alpha <= 1) return false
        canvas.save()
        canvas.translate(shiftX, 0f)
        canvas.scale(scale, scale, cx, cy)
        val ok = when (clip.kind) {
            BackgroundMediaKind.VIDEO -> drawVideoFrame(canvas, clip, localMs, alpha)
            BackgroundMediaKind.GIF -> {
                canvas.save()
                canvas.translate(cx, cy)
                val drawn = GifFrameHelper.drawStickerFrame(
                    canvas = canvas,
                    context = context,
                    uriString = clip.uri,
                    timeMs = localMs,
                    targetWidth = width.toFloat(),
                    targetHeight = height.toFloat(),
                    alphaInt = alpha,
                )
                canvas.restore()
                drawn
            }
            BackgroundMediaKind.IMAGE -> {
                val bmp = getOrLoadImageBitmap(clip) ?: return false.also { canvas.restore() }
                drawPaint.colorFilter = colorFilter
                drawPaint.alpha = alpha
                canvas.drawBitmap(bmp, 0f, 0f, drawPaint)
                true
            }
        }
        canvas.restore()
        return ok
    }

    private fun getOrLoadImageBitmap(clip: BackgroundClip): Bitmap? {
        staticClipBitmaps[clip.uri]?.let { if (!it.isRecycled) return it }
        val assetId = BackgroundTimelineEvaluator.assetIdFromUri(clip.uri)
        val raw = if (assetId != null) {
            if (AssetMapper.drawableResFor(assetId) == 0) return null
            loadAssetBitmap(null, assetId, width, height)
        } else {
            loadAssetBitmap(clip.uri, project.media.backgroundAssetId, width, height)
        } ?: return null

        val finalBmp = if (project.media.backgroundBlur > 0.04f) {
            val blurred = blurFn(raw, project.media.backgroundBlur)
            if (blurred != raw && !raw.isRecycled) raw.recycle()
            blurred
        } else raw

        staticClipBitmaps[clip.uri] = finalBmp
        return finalBmp
    }

    private fun drawVideoFrame(canvas: Canvas, clip: BackgroundClip, localMs: Long, alpha: Int): Boolean {
        val bucketMs = (localMs / 100L) * 100L // ~10fps sync bucket for fast, crisp export frames
        val existing = videoLastFrame[clip.uri]
        val bmp = if (existing != null && !existing.isRecycled && videoLastKey[clip.uri] == bucketMs) {
            existing
        } else {
            val retriever = videoRetrievers.getOrPut(clip.uri) {
                MediaMetadataRetriever().also { r ->
                    runCatching { r.setDataSource(context, Uri.parse(clip.uri)) }
                        .onFailure { Log.w("BgExportCache", "Failed to open video clip ${clip.uri}", it) }
                }
            }
            val durMs = runCatching {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            }.getOrNull()?.takeIf { it > 0L } ?: clip.durationMs.coerceAtLeast(1_000L)
            val safeUs = ((localMs % durMs) * 1_000L).coerceAtLeast(0L)
            val frame = runCatching {
                retriever.getFrameAtTime(safeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull()
            if (frame != null) {
                val graded = if (project.media.backgroundBlur > 0.04f) {
                    val b = blurFn(frame, project.media.backgroundBlur)
                    if (b != frame && !frame.isRecycled) frame.recycle()
                    b
                } else frame
                videoLastFrame.put(clip.uri, graded)?.let { old ->
                    if (old != graded && !old.isRecycled) old.recycle()
                }
                videoLastKey[clip.uri] = bucketMs
                graded
            } else {
                existing
            }
        } ?: return false

        // Center-crop video frame onto export canvas
        val srcW = bmp.width.toFloat().coerceAtLeast(1f)
        val srcH = bmp.height.toFloat().coerceAtLeast(1f)
        val scale = maxOf(width.toFloat() / srcW, height.toFloat() / srcH)
        val drawW = srcW * scale
        val drawH = srcH * scale
        val dst = RectF((width - drawW) / 2f, (height - drawH) / 2f, (width + drawW) / 2f, (height + drawH) / 2f)
        drawPaint.colorFilter = colorFilter
        drawPaint.alpha = alpha
        canvas.drawBitmap(bmp, null, dst, drawPaint)
        return true
    }

    fun release() {
        staticClipBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        staticClipBitmaps.clear()
        videoLastFrame.values.forEach { if (!it.isRecycled) it.recycle() }
        videoLastFrame.clear()
        videoLastKey.clear()
        videoRetrievers.values.forEach { runCatching { it.release() } }
        videoRetrievers.clear()
    }
}
