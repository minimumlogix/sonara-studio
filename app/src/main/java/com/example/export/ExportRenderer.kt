package com.example.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.audio.AudioDspProcessor
import com.example.audio.AudioSpectrumCache
import com.example.audio.FftSnapshot
import com.example.audio.SpectrumTimeline
import com.example.audio.WordSyncAligner
import com.example.data.AssetMapper
import com.example.model.AspectRatioPreset
import com.example.model.AudioSettings
import com.example.model.DEFAULT_NIGHT_RADIO_URI
import com.example.model.BackgroundTimelineEvaluator
import com.example.model.ExportConfig
import com.example.model.ExportFormat
import com.example.model.KeyframeEvaluator
import com.example.model.LutPreset
import com.example.model.LyricAnimationStyle
import com.example.model.LyricFontChoice
import com.example.model.ModTarget
import com.example.model.ParticleType
import com.example.model.ProgressBarStyle
import com.example.model.SonoraProject
import com.example.model.StickerKind
import com.example.model.TurntableStyle
import com.example.model.formatTimecode
import com.example.ui.canvas.GifFrameHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class ExportCallbackUpdate(
    val progress: Float,
    val ratioLabel: String,
    val formatLabel: String,
    val fps: Float,
    val speedMultiplier: Float,
    val etaSeconds: Int,
)

data class PublishedMedia(
    val displayPath: String,
    val contentUri: String?,
)

/**
 * Full-fidelity offline exporter supporting:
 * - VIDEO_MP4 (H.264 / HEVC video + real AAC audio muxed into MP4 using YUV420 ByteBuffer path
 *   that works reliably on both real devices and emulators)
 * - AUDIO_M4A (real AAC audio track copied from imported audio or synthesized studio PCM)
 * - IMAGE_PNG / IMAGE_JPG (exact composed high-res frame with custom images, all spectrum layers,
 *   particles, lyrics, widgets, and stored element transforms)
 */
class ExportRenderer(private val context: Context) {

    private companion object {
        const val TAG = "ExportRenderer"
    }

    suspend fun renderProject(
        project: SonoraProject,
        config: ExportConfig,
        snapshotTimeMs: Long = 0L,
        onProgress: (ExportCallbackUpdate) -> Unit,
    ): String = renderProjectWithMedia(project, config, snapshotTimeMs, onProgress).displayPath

    suspend fun renderProjectWithMedia(
        project: SonoraProject,
        config: ExportConfig,
        snapshotTimeMs: Long = 0L,
        onProgress: (ExportCallbackUpdate) -> Unit,
    ): PublishedMedia = withContext(Dispatchers.Default) {
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "sonora" }
        val stamp = System.currentTimeMillis()
        val fullTrackMs = project.audio.durationMs.coerceAtLeast(1000L)
        val trimStartMs = if (config.useTrimRange) {
            project.audio.trimStartMs.coerceIn(0L, (fullTrackMs - 1000L).coerceAtLeast(0L))
        } else 0L
        val trimEndMs = if (config.useTrimRange) {
            project.audio.trimEndMs.coerceIn(trimStartMs + 1000L, fullTrackMs)
        } else fullTrackMs

        when (config.format) {
            ExportFormat.IMAGE_PNG, ExportFormat.IMAGE_JPG -> {
                onProgress(
                    ExportCallbackUpdate(
                        progress = 0.05f,
                        ratioLabel = "Analyzing audio…",
                        formatLabel = config.format.extension.uppercase(),
                        fps = 0f,
                        speedMultiplier = 0f,
                        etaSeconds = 0,
                    ),
                )
                val timeline = AudioSpectrumCache.getOrAnalyze(
                    context = context,
                    uriString = project.audio.audioUri,
                    durationFallbackMs = project.audio.durationMs,
                )
                val ratios = config.ratios.ifEmpty { setOf(project.aspectRatio) }.toList()
                var lastSaved = PublishedMedia("", null)
                ratios.forEachIndexed { idx, ratio ->
                    coroutineContext.ensureActive()
                    val (w, h) = computeDimensions(ratio, config.resolution.shortSide.coerceIn(720, 1440))
                    val bmp = renderSingleBitmap(project, w, h, snapshotTimeMs, timeline)
                    val fileName = "${safeName}_${ratio.label.replace(':', 'x')}_$stamp.${config.format.extension}"
                    val tempFile = File(context.cacheDir, fileName)
                    try {
                        FileOutputStream(tempFile).use { out ->
                            val fmt = if (config.format == ExportFormat.IMAGE_PNG) {
                                Bitmap.CompressFormat.PNG
                            } else {
                                Bitmap.CompressFormat.JPEG
                            }
                            if (!bmp.compress(fmt, 94, out)) {
                                error("Failed to compress snapshot image")
                            }
                        }
                    } finally {
                        bmp.recycle()
                    }
                    lastSaved = publishMedia(tempFile, fileName, config.format)
                    onProgress(
                        ExportCallbackUpdate(
                            progress = (idx + 1f) / ratios.size.toFloat(),
                            ratioLabel = ratio.label,
                            formatLabel = config.format.extension.uppercase(),
                            fps = 1f,
                            speedMultiplier = 1f,
                            etaSeconds = 0,
                        ),
                    )
                }
                lastSaved
            }

            ExportFormat.AUDIO_M4A -> {
                val fileName = "${safeName}_audio_$stamp.m4a"
                val tempFile = File(context.cacheDir, fileName)
                exportAudioOnlyM4a(project, config, trimStartMs, trimEndMs, tempFile) { p ->
                    onProgress(
                        ExportCallbackUpdate(
                            progress = p,
                            ratioLabel = "AUDIO",
                            formatLabel = "M4A",
                            fps = 0f,
                            speedMultiplier = 2.5f,
                            etaSeconds = ((1f - p) * 4f).toInt(),
                        ),
                    )
                }
                publishMedia(tempFile, fileName, ExportFormat.AUDIO_M4A)
            }

            ExportFormat.VIDEO_MP4 -> {
                onProgress(
                    ExportCallbackUpdate(
                        progress = 0.02f,
                        ratioLabel = "Analyzing audio…",
                        formatLabel = config.codec.label,
                        fps = 0f,
                        speedMultiplier = 0f,
                        etaSeconds = 0,
                    ),
                )
                val timeline = AudioSpectrumCache.getOrAnalyze(
                    context = context,
                    uriString = project.audio.audioUri,
                    durationFallbackMs = project.audio.durationMs,
                )
                coroutineContext.ensureActive()

                val rangeSec = ((trimEndMs - trimStartMs) / 1000L).toInt().coerceAtLeast(5)
                val totalSec = if (config.useTrimRange) rangeSec else config.previewDurationSec.coerceIn(5, rangeSec)

                onProgress(
                    ExportCallbackUpdate(
                        progress = 0.05f,
                        ratioLabel = "Preparing audio…",
                        formatLabel = config.codec.label,
                        fps = 0f,
                        speedMultiplier = 0f,
                        etaSeconds = 0,
                    ),
                )
                val sharedAudioFile = File(context.cacheDir, "tmp_aud_$stamp.m4a")
                var lastAudioUiUpdateWall = 0L
                val hasAudio = try {
                    prepareAudioTrackFile(
                        project = project,
                        startOffsetMs = trimStartMs,
                        durationSec = totalSec,
                        outputFile = sharedAudioFile,
                        targetBitrateKbps = config.audioBitrateKbps,
                        targetSampleRateHz = config.audioSampleRateHz,
                    ) { ap ->
                        val now = System.currentTimeMillis()
                        if (ap >= 0.99f || now - lastAudioUiUpdateWall >= 180L) {
                            lastAudioUiUpdateWall = now
                            val audioPct = (ap * 100f).toInt().coerceIn(0, 100)
                            onProgress(
                                ExportCallbackUpdate(
                                    progress = (0.05f + ap.coerceIn(0f, 1f) * 0.10f),
                                    ratioLabel = "Encoding audio $audioPct%…",
                                    formatLabel = config.codec.label,
                                    fps = 0f,
                                    speedMultiplier = 0f,
                                    etaSeconds = 0,
                                ),
                            )
                        }
                    }
                    sharedAudioFile.exists() && sharedAudioFile.length() > 128L
                } catch (e: kotlinx.coroutines.CancellationException) {
                    sharedAudioFile.delete()
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Audio track preparation failed; continuing video-only export", e)
                    false
                }

                val ratios = config.ratios.ifEmpty { setOf(project.aspectRatio) }.toList()
                var lastOutput = PublishedMedia("", null)
                try {
                    ratios.forEachIndexed { ratioIdx, ratio ->
                        coroutineContext.ensureActive()
                        val requestedShort = config.resolution.shortSide.coerceIn(480, 1080)
                        val (outW, outH) = computeDimensions(ratio, requestedShort)
                        val fileName = "${safeName}_${ratio.label.replace(':', 'x')}_$stamp.mp4"
                        val tempFile = File(context.cacheDir, fileName)
                        val backendTag = encodeVideoWithAudioMp4(
                            project = project,
                            ratio = ratio,
                            width = outW,
                            height = outH,
                            startOffsetMs = trimStartMs,
                            totalSec = totalSec,
                            config = config,
                            timeline = timeline,
                            audioFile = if (hasAudio) sharedAudioFile else null,
                            outputFile = tempFile,
                        ) { rp, fps, speed, eta, labelTag ->
                            val base = 0.15f
                            val span = 0.83f
                            val totalP = base + span * ((ratioIdx + rp) / ratios.size.toFloat())
                            onProgress(
                                ExportCallbackUpdate(
                                    progress = totalP.coerceIn(0f, 0.98f),
                                    ratioLabel = ratio.label,
                                    formatLabel = "${config.codec.label} · $labelTag",
                                    fps = fps,
                                    speedMultiplier = speed,
                                    etaSeconds = eta,
                                ),
                            )
                        }
                        Log.i(TAG, "Finished ${ratio.label} export via $backendTag pipeline")
                        onProgress(
                            ExportCallbackUpdate(
                                progress = 0.99f,
                                ratioLabel = "Saving…",
                                formatLabel = config.codec.label,
                                fps = 0f,
                                speedMultiplier = 0f,
                                etaSeconds = 0,
                            ),
                        )
                        lastOutput = publishMedia(tempFile, fileName, ExportFormat.VIDEO_MP4)
                    }
                } finally {
                    sharedAudioFile.delete()
                }
                lastOutput
            }
        }
    }

    private suspend fun renderSingleBitmap(
        project: SonoraProject,
        width: Int,
        height: Int,
        timeMs: Long,
        timeline: SpectrumTimeline?,
    ): Bitmap = withContext(Dispatchers.Default) {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val assets = loadLoadedAssets(project, width, height)
        val binsBuf = FloatArray(64)
        val waveBuf = FloatArray(64)
        try {
            val fft = sampleFftForFrame(timeline, timeMs, timeMs / 1000f, binsBuf, waveBuf)
            drawFullFrame(canvas, project, width, height, timeMs, timeMs / 1000f, fft, assets)
        } finally {
            assets.recycle()
        }
        bmp
    }

    private fun sampleFftForFrame(
        timeline: SpectrumTimeline?,
        timeMs: Long,
        timeSec: Float,
        binsBuf: FloatArray,
        waveBuf: FloatArray,
    ): FftSnapshot {
        if (timeline != null) {
            return timeline.sampleAt(timeMs, binsBuf, waveBuf)
        }
        var subSum = 0f; var bassSum = 0f; var midSum = 0f; var highSum = 0f
        for (i in 0 until 64) {
            val v = (abs(sin(timeSec * 3.8f + i * 0.23f)) * 0.55f +
                abs(cos(timeSec * 1.9f - i * 0.14f)) * 0.35f + 0.10f).coerceIn(0.06f, 1f)
            binsBuf[i] = v
            waveBuf[i] = sin(timeSec * 12f + i * 0.35f) * v * 0.7f
            when {
                i < 6 -> subSum += v
                i < 18 -> bassSum += v
                i < 44 -> midSum += v
                else -> highSum += v
            }
        }
        val beatPulse = abs(sin(timeSec * 2f * PI.toFloat() * (108f / 60f))).coerceIn(0.1f, 1f)
        return FftSnapshot(
            bins = binsBuf,
            waveform = waveBuf,
            sub = (subSum / 6f).coerceIn(0f, 1f),
            bass = (bassSum / 12f).coerceIn(0f, 1f),
            mid = (midSum / 26f).coerceIn(0f, 1f),
            high = (highSum / 20f).coerceIn(0f, 1f),
            beatPulse = beatPulse,
        )
    }

    private data class LoadedAssets(
        val bgBitmap: Bitmap?,
        val gradedBgBitmap: Bitmap?,
        val vignetteBitmap: Bitmap?,
        val coverBitmap: Bitmap?,
        val bgExportCache: BackgroundExportCache?,
        val particles: List<FloatArray>,
        val interTypeface: Typeface,
        val spaceGroteskTypeface: Typeface,
        val playfairTypeface: Typeface,
        val jetbrainsMonoTypeface: Typeface,
    ) {
        fun typefaceFor(choice: LyricFontChoice): Typeface = when (choice) {
            LyricFontChoice.INTER -> interTypeface
            LyricFontChoice.SPACE_GROTESK -> spaceGroteskTypeface
            LyricFontChoice.PLAYFAIR -> playfairTypeface
            LyricFontChoice.JETBRAINS_MONO -> jetbrainsMonoTypeface
        }

        fun recycle() {
            if (gradedBgBitmap != null && gradedBgBitmap != bgBitmap) gradedBgBitmap.recycle()
            bgBitmap?.recycle()
            vignetteBitmap?.recycle()
            coverBitmap?.recycle()
            bgExportCache?.release()
        }
    }

    /** Pre-allocated scratch Paint/RectF objects reused across every exported frame. */
    private class FrameRenderScratch {
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val genericPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val lyricBasePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val lyricSweepPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rectF = RectF()
        val path = Path()
    }

    private fun loadLoadedAssets(project: SonoraProject, width: Int, height: Int): LoadedAssets {
        val rawBg = if (!project.media.backgroundHidden) {
            loadBitmapFromProjectSource(
                customUri = project.media.customBackgroundUri,
                assetId = project.media.backgroundAssetId,
                targetW = width,
                targetH = height,
                centerCrop = true,
            )
        } else null

        val bgBmp = if (rawBg != null && project.media.backgroundBlur > 0.04f) {
            applySoftBlur(rawBg, project.media.backgroundBlur)
        } else rawBg

        val coverSize = (min(width, height) * 0.30f * project.media.coverScale).toInt().coerceAtLeast(64)
        val coverBmp = loadBitmapFromProjectSource(
            customUri = project.media.customCoverUri,
            assetId = project.media.coverAssetId,
            targetW = coverSize,
            targetH = coverSize,
            centerCrop = true,
        )

        val rng = Random(42)
        val seeds = List(72) {
            floatArrayOf(
                rng.nextFloat(), // x
                rng.nextFloat(), // y
                0.25f + rng.nextFloat() * 0.95f, // speed
                1.5f + rng.nextFloat() * 5.2f, // size
                0.20f + rng.nextFloat() * 0.65f, // alpha
                rng.nextFloat() * 6.28f, // phase
            )
        }

        val inter = runCatching { ResourcesCompat.getFont(context, R.font.inter) }.getOrNull() ?: Typeface.SANS_SERIF
        val space = runCatching { ResourcesCompat.getFont(context, R.font.space_grotesk) }.getOrNull() ?: Typeface.SANS_SERIF
        val playfair = runCatching { ResourcesCompat.getFont(context, R.font.playfair_display) }.getOrNull() ?: Typeface.SERIF
        val mono = runCatching { ResourcesCompat.getFont(context, R.font.jetbrains_mono) }.getOrNull() ?: Typeface.MONOSPACE

        // StaticFrameCache: pre-bake color-graded background & static vignette once per export!
        val gradedBg = if (bgBmp != null && !project.media.backgroundHidden) {
            bakeGradedBackground(bgBmp, project)
        } else null
        val vignetteBmp = if (project.fx.vignette > 0.02f) {
            bakeStaticVignette(width, height, project.fx.vignette)
        } else null

        val bgExportCache = if (!project.media.backgroundHidden && project.media.backgroundClips.isNotEmpty()) {
            BackgroundExportCache(
                context = context,
                width = width,
                height = height,
                project = project,
                loadAssetBitmap = { customUri, assetId, w, h ->
                    loadBitmapFromProjectSource(customUri, assetId, w, h, centerCrop = true)
                },
                blurFn = { bmp, blur -> applySoftBlur(bmp, blur) },
            )
        } else null

        return LoadedAssets(bgBmp, gradedBg, vignetteBmp, coverBmp, bgExportCache, seeds, inter, space, playfair, mono)
    }

    private fun bakeGradedBackground(src: Bitmap, project: SonoraProject): Bitmap {
        val gradeContrast = (project.fx.contrast * project.fx.lutPreset.contrast).coerceIn(0.4f, 2.2f)
        val gradeSat = (project.fx.saturation * project.fx.lutPreset.saturation).coerceIn(0f, 2.5f)
        val gradeBrightness = (project.fx.exposure * 72f).coerceIn(-96f, 96f)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        if (abs(gradeContrast - 1f) > 0.02f || abs(gradeSat - 1f) > 0.02f || abs(gradeBrightness) > 1f) {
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
            p.colorFilter = ColorMatrixColorFilter(satMatrix)
        }
        c.drawBitmap(src, 0f, 0f, p)
        return out
    }

    private fun bakeStaticVignette(width: Int, height: Int, vignetteStrength: Float): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint().apply {
            shader = RadialGradient(
                width * 0.5f, height * 0.5f, maxOf(width, height).toFloat() * 0.68f,
                Color.TRANSPARENT,
                Color.argb((vignetteStrength * 0.82f * 255).toInt().coerceIn(0, 220), 0, 0, 0),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        return out
    }

    /** Fast multi-pass downscale/upscale blur that matches Compose Modifier.blur without RenderScript. */
    private fun applySoftBlur(src: Bitmap, blurAmount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val factor = (1f / (1f + blurAmount.coerceIn(0f, 1f) * 16f)).coerceIn(0.055f, 0.85f)
        val smallW = (w * factor).toInt().coerceAtLeast(16)
        val smallH = (h * factor).toInt().coerceAtLeast(16)
        val midW = ((w + smallW) / 2).coerceAtLeast(smallW)
        val midH = ((h + smallH) / 2).coerceAtLeast(smallH)

        val pass1 = Bitmap.createScaledBitmap(src, midW, midH, true)
        val pass2 = Bitmap.createScaledBitmap(pass1, smallW, smallH, true)
        if (pass1 != src && pass1 != pass2) pass1.recycle()
        val out = Bitmap.createScaledBitmap(pass2, w, h, true)
        if (pass2 != out) pass2.recycle()
        if (src != out) src.recycle()
        return out
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val height = options.outHeight
        val width = options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun loadBitmapFromProjectSource(
        customUri: String?,
        assetId: String,
        targetW: Int,
        targetH: Int,
        centerCrop: Boolean,
    ): Bitmap? {
        val raw: Bitmap? = if (!customUri.isNullOrBlank()) {
            runCatching {
                val uri = Uri.parse(customUri)
                if (uri.scheme == "file") {
                    val path = uri.path ?: return@runCatching null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, bounds)
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = calculateInSampleSize(bounds, targetW, targetH)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    BitmapFactory.decodeFile(path, opts)
                } else {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, bounds)
                    }
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = calculateInSampleSize(bounds, targetW, targetH)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                }
            }.getOrNull()
        } else {
            val res = AssetMapper.drawableResFor(assetId)
            if (res != 0) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeResource(context.resources, res, bounds)
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = calculateInSampleSize(bounds, targetW, targetH)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    BitmapFactory.decodeResource(context.resources, res, opts)
                }.getOrNull()
            } else null
        }

        raw ?: return null
        if (!centerCrop) return raw

        val srcRatio = raw.width.toFloat() / raw.height.coerceAtLeast(1)
        val dstRatio = targetW.toFloat() / targetH.coerceAtLeast(1)
        val srcRect = if (srcRatio > dstRatio) {
            val cropW = (raw.height * dstRatio).toInt()
            val x = (raw.width - cropW) / 2
            Rect(x, 0, x + cropW, raw.height)
        } else {
            val cropH = (raw.width / dstRatio).toInt()
            val y = (raw.height - cropH) / 2
            Rect(0, y, raw.width, y + cropH)
        }
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(raw, srcRect, Rect(0, 0, targetW, targetH), Paint(Paint.FILTER_BITMAP_FLAG))
        if (out != raw) raw.recycle()
        return out
    }

    private fun lerpArgb(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val a = (Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * k).toInt().coerceIn(0, 255)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun drawFullFrame(
        canvas: Canvas,
        project: SonoraProject,
        w: Int,
        h: Int,
        timeMs: Long,
        timeSec: Float,
        fft: FftSnapshot,
        assets: LoadedAssets,
        scratch: FrameRenderScratch = FrameRenderScratch(),
    ) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val cx = fw * 0.5f
        val cy = fh * 0.5f
        val uiScale = min(fw, fh) / 360f

        fun modValue(target: ModTarget): Float = project.modulations
            .filter { it.target == target }
            .sumOf { (fft.energyFor(it.band) * it.amount).toDouble() }
            .toFloat()

        val beatZoomScale = (1f + (project.fx.beatZoom * 0.08f * fft.sub) + modValue(ModTarget.BG_SCALE) * 0.07f +
            (if (project.fx.kenBurnsEnabled) sin(timeSec * 0.22f) * 0.025f else 0f)).coerceAtLeast(1.04f)
        val shakePower = project.fx.cameraShake * 8f + abs(modValue(ModTarget.SHAKE)) * 14f
        val shakeX = if (shakePower > 0.2f) sin(timeSec * 37f) * fft.beatPulse * shakePower * uiScale else 0f
        val shakeY = if (shakePower > 0.2f) cos(timeSec * 41f) * fft.beatPulse * shakePower * uiScale else 0f
        val bloomBoost = modValue(ModTarget.BLOOM).coerceIn(0f, 0.7f) + project.fx.bloom * 0.5f
        val specModScale = modValue(ModTarget.SPECTRUM_SCALE) * 0.22f
        val albumPulse = 1f + modValue(ModTarget.ALBUM_PULSE) * 0.08f + fft.bass * 0.04f

        val kf = KeyframeEvaluator.evaluate(project.keyframes, timeMs)
        val kfLayerSave = if (kf.opacity < 0.995f) {
            canvas.saveLayerAlpha(0f, 0f, fw, fh, (kf.opacity.coerceIn(0.05f, 1f) * 255f).toInt())
        } else {
            canvas.save()
        }
        canvas.translate(shakeX + kf.offsetX * fw, shakeY + kf.offsetY * fh)
        if (abs(kf.rotationDeg) > 0.05f) {
            canvas.rotate(kf.rotationDeg, cx, cy)
        }
        if (abs(kf.scale - 1f) > 0.002f) {
            canvas.scale(kf.scale, kf.scale, cx, cy)
        }

        // 1. Background (multi-clip video/GIF/slideshow with loop transitions OR pre-baked static graded bitmap)
        canvas.drawColor(Color.rgb(9, 10, 12))
        val bgState = if (!project.media.backgroundHidden && assets.bgExportCache?.hasCustomMultiMedia() == true) {
            BackgroundTimelineEvaluator.evaluate(project.media, timeMs, project.audio.durationMs)
        } else null
        val drewDynamicBg = if (bgState != null) {
            assets.bgExportCache?.drawBackgroundFrame(canvas, bgState, beatZoomScale, cx, cy) == true
        } else false

        val cachedBg = assets.gradedBgBitmap ?: assets.bgBitmap
        if (drewDynamicBg) {
            val dimAlpha = (project.media.backgroundDim.coerceIn(0f, 0.85f) * 255).toInt().coerceIn(0, 225)
            if (dimAlpha > 0) canvas.drawColor(Color.argb(dimAlpha, 9, 10, 12))
        } else if (cachedBg != null && !project.media.backgroundHidden) {
            scratch.bitmapPaint.colorFilter = null
            scratch.bitmapPaint.alpha = 255
            canvas.save()
            canvas.scale(beatZoomScale, beatZoomScale, cx, cy)
            canvas.drawBitmap(cachedBg, 0f, 0f, scratch.bitmapPaint)
            canvas.restore()
            val dimAlpha = (project.media.backgroundDim.coerceIn(0f, 0.85f) * 255).toInt().coerceIn(0, 225)
            if (dimAlpha > 0) canvas.drawColor(Color.argb(dimAlpha, 9, 10, 12))
        } else if (!project.media.backgroundHidden) {
            val p = scratch.genericPaint
            p.shader = RadialGradient(cx, cy, maxOf(fw, fh) * 0.65f, Color.rgb(27, 25, 48), Color.rgb(9, 10, 12), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, fw, fh, p)
            p.shader = null
        }

        // LUT & Temperature Tint Overlays
        if (project.fx.lutPreset != LutPreset.NONE) {
            canvas.drawColor(project.fx.lutPreset.tintHex.toInt())
        }
        when {
            project.fx.temperature > 0.05f ->
                canvas.drawColor(Color.argb((project.fx.temperature * 0.16f * 255).toInt().coerceIn(0, 80), 255, 169, 77))
            project.fx.temperature < -0.05f ->
                canvas.drawColor(Color.argb((-project.fx.temperature * 0.16f * 255).toInt().coerceIn(0, 80), 77, 171, 247))
        }

        // Dual Ambient Radial Glow matching LiveStudioCanvas
        if (project.media.ambientGlowEnabled) {
            val first = project.spectrumLayers.firstOrNull()
            val c1 = first?.startColorHex?.toInt() ?: 0xFF7C5CFF.toInt()
            val c2 = first?.endColorHex?.toInt() ?: 0xFF00E5C3.toInt()
            val pulseR = min(fw, fh) * (0.42f + fft.bass * 0.14f)
            val glowAlpha1 = (0.22f * bloomBoost.coerceAtMost(1f) * 255).toInt().coerceIn(0, 120)
            val glowAlpha2 = (0.14f * bloomBoost.coerceAtMost(1f) * 255).toInt().coerceIn(0, 90)
            val gPaint1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, pulseR,
                    Color.argb(glowAlpha1, Color.red(c1), Color.green(c1), Color.blue(c1)),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(cx, cy, pulseR, gPaint1)
            val gPaint2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    fw * 0.65f, fh * 0.45f, pulseR * 0.8f,
                    Color.argb(glowAlpha2, Color.red(c2), Color.green(c2), Color.blue(c2)),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(fw * 0.65f, fh * 0.45f, pulseR * 0.8f, gPaint2)
        }

        // 2. All Visible Spectrum Layers (Full 12-engine parity via ExportSpectrumDrawers.kt)
        project.spectrumLayers.filter { it.visible }.forEach { layer ->
            drawExportSpectrumLayerParity(canvas, layer, fw, fh, fft, timeSec, bloomBoost, specModScale)
        }

        // 3. Atmosphere Particles (All 7 types matching LiveStudioCanvas)
        if (project.fx.particleType != ParticleType.NONE && project.fx.particleDensity > 0.02f) {
            val active = (assets.particles.size * project.fx.particleDensity.coerceIn(0f, 1f)).toInt().coerceAtLeast(4)
            val pSpeed = project.fx.particleSpeed * (1f + abs(modValue(ModTarget.PARTICLE_SPEED)) * 0.8f)
            val t = timeSec * (0.4f + pSpeed * 1.4f)
            val pPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (i in 0 until active) {
                val s = assets.particles[i]
                when (project.fx.particleType) {
                    ParticleType.RAIN -> {
                        val px = ((s[0] + t * project.fx.particleWind * 0.35f) % 1f + 1f) % 1f * fw
                        val py = ((s[1] + t * s[2] * 0.85f) % 1f) * fh
                        pPaint.color = Color.argb((s[4] * 0.48f * 255).toInt().coerceIn(0, 255), 165, 216, 255)
                        pPaint.strokeWidth = 1.4f * uiScale
                        pPaint.strokeCap = Paint.Cap.ROUND
                        canvas.drawLine(px, py, px + project.fx.particleWind * 14f * uiScale, py + (14f + s[3] * 3.5f) * uiScale, pPaint)
                    }
                    ParticleType.SNOW -> {
                        val px = ((s[0] + sin(t * 0.7f + s[5]) * 0.04f + t * project.fx.particleWind * 0.1f) % 1f + 1f) % 1f * fw
                        val py = ((s[1] + t * s[2] * 0.22f) % 1f) * fh
                        pPaint.color = Color.argb((s[4] * 0.65f * 255).toInt().coerceIn(0, 255), 255, 255, 255)
                        canvas.drawCircle(px, py, s[3] * 0.9f * uiScale, pPaint)
                    }
                    ParticleType.EMBERS -> {
                        val px = ((s[0] + sin(t * 1.4f + s[5]) * 0.03f) % 1f + 1f) % 1f * fw
                        val py = (((1f - s[1]) - t * s[2] * 0.35f) % 1f + 1f) % 1f * fh
                        val emA = (s[4] * (0.7f + fft.high * 0.3f) * 255).toInt().coerceIn(0, 255)
                        pPaint.color = Color.argb(emA, 255, 136, 51)
                        canvas.drawCircle(px, py, s[3] * 0.9f * uiScale, pPaint)
                    }
                    ParticleType.BOKEH -> {
                        val px = ((s[0] + sin(t * 0.2f + s[5]) * 0.05f) % 1f + 1f) % 1f * fw
                        val py = ((s[1] + cos(t * 0.16f + s[5]) * 0.05f) % 1f + 1f) % 1f * fh
                        val isViolet = i % 2 == 0
                        pPaint.color = Color.argb((s[4] * 0.18f * 255).toInt().coerceIn(0, 120), if (isViolet) 124 else 0, if (isViolet) 92 else 229, if (isViolet) 255 else 195)
                        canvas.drawCircle(px, py, s[3] * 4.2f * uiScale, pPaint)
                    }
                    ParticleType.PETALS -> {
                        val px = ((s[0] + sin(t * 0.9f + s[5]) * 0.06f + t * project.fx.particleWind * 0.15f) % 1f + 1f) % 1f * fw
                        val py = ((s[1] + t * s[2] * 0.28f) % 1f) * fh
                        pPaint.color = Color.argb((s[4] * 0.65f * 255).toInt().coerceIn(0, 255), 255, 157, 184)
                        val pw = s[3] * 2.2f * uiScale
                        val ph = s[3] * 1.2f * uiScale
                        canvas.drawRoundRect(RectF(px, py, px + pw, py + ph), 4f * uiScale, 4f * uiScale, pPaint)
                    }
                    ParticleType.SMOKE -> {
                        val px = ((s[0] + sin(t * 0.3f + s[5]) * 0.06f) % 1f + 1f) % 1f * fw
                        val py = (((1f - s[1]) - t * s[2] * 0.12f) % 1f + 1f) % 1f * fh
                        pPaint.color = Color.argb((s[4] * 0.07f * 255).toInt().coerceIn(0, 60), 255, 255, 255)
                        canvas.drawCircle(px, py, s[3] * 9f * uiScale, pPaint)
                    }
                    ParticleType.DUST -> {
                        val px = ((s[0] + sin(t * 0.45f + s[5]) * 0.04f) % 1f + 1f) % 1f * fw
                        val py = ((s[1] + cos(t * 0.35f + s[5]) * 0.04f) % 1f + 1f) % 1f * fh
                        pPaint.color = Color.argb((s[4] * 0.55f * 255).toInt().coerceIn(0, 255), 255, 255, 255)
                        canvas.drawCircle(px, py, s[3] * 0.55f * uiScale, pPaint)
                    }
                    ParticleType.NONE -> Unit
                }
            }
        }

        // 4. Cover Art / Vinyl / Cassette at stored offsets (with albumPulse)
        val coverCenterX = cx + project.media.coverOffsetX * fw
        val coverCenterY = cy + project.media.coverOffsetY * fh
        val coverSize = min(fw, fh) * 0.30f * project.media.coverScale

        when (project.widgets.turntableStyle) {
            TurntableStyle.VINYL -> {
                val vx = cx + project.widgets.turntableOffsetX * fw
                val vy = cy + project.widgets.turntableOffsetY * fh
                val vr = coverSize * 1.18f * 0.46f * albumPulse
                canvas.drawCircle(vx, vy, vr, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(10, 11, 14) })
                val grooveP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.2f * uiScale
                }
                for (g in 1..6) {
                    grooveP.color = Color.argb(if (g % 2 == 0) 22 else 10, 255, 255, 255)
                    canvas.drawCircle(vx, vy, vr * (0.48f + g * 0.075f), grooveP)
                }
                // Rotating glossy sheen arc
                canvas.save()
                canvas.rotate((timeSec * 36f) % 360f, vx, vy)
                val sheenP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = vr * 0.22f
                    color = Color.argb(36, 255, 255, 255)
                }
                canvas.drawArc(RectF(vx - vr * 0.82f, vy - vr * 0.82f, vx + vr * 0.82f, vy + vr * 0.82f), -20f, 45f, false, sheenP)
                canvas.restore()
                assets.coverBitmap?.let { bmp ->
                    val labelR = vr * 0.45f
                    val clipPath = Path().apply { addCircle(vx, vy, labelR, Path.Direction.CW) }
                    canvas.save()
                    canvas.clipPath(clipPath)
                    canvas.rotate((timeSec * 42f) % 360f, vx, vy)
                    canvas.drawBitmap(bmp, null, RectF(vx - labelR, vy - labelR, vx + labelR, vy + labelR), Paint(Paint.FILTER_BITMAP_FLAG))
                    canvas.restore()
                    canvas.drawCircle(
                        vx, vy, labelR,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE; strokeWidth = 2f * uiScale; color = Color.argb(52, 255, 255, 255)
                        },
                    )
                }
                // Center spindle hole
                canvas.drawCircle(vx, vy, 4f * uiScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(9, 10, 12) })
                canvas.drawCircle(
                    vx, vy, 4f * uiScale,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE; strokeWidth = 1f * uiScale; color = Color.argb(102, 255, 255, 255)
                    },
                )
            }
            TurntableStyle.CASSETTE -> {
                val tx = cx + project.widgets.turntableOffsetX * fw
                val ty = cy + project.widgets.turntableOffsetY * fh
                val cw = 144f * uiScale * albumPulse
                val ch = 92f * uiScale * albumPulse
                val body = RectF(tx - cw * 0.5f, ty - ch * 0.5f, tx + cw * 0.5f, ty + ch * 0.5f)
                canvas.drawRoundRect(body, 10f * uiScale, 10f * uiScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(216, 21, 24, 31) })
                canvas.drawRoundRect(
                    body, 10f * uiScale, 10f * uiScale,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE; strokeWidth = 1f * uiScale; color = Color.argb(46, 255, 255, 255)
                    },
                )
                val labelP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    typeface = assets.jetbrainsMonoTypeface
                    textAlign = Paint.Align.CENTER
                    textSize = 8f * uiScale
                }
                val coverBmp = assets.coverBitmap
                if (coverBmp != null) {
                    val thumbSize = 16f * uiScale
                    val thumbLeft = body.left + 10f * uiScale
                    val thumbTop = body.top + 7f * uiScale
                    val thumbRect = RectF(thumbLeft, thumbTop, thumbLeft + thumbSize, thumbTop + thumbSize)
                    val clipP = Path().apply { addRoundRect(thumbRect, 3.5f * uiScale, 3.5f * uiScale, Path.Direction.CW) }
                    canvas.save()
                    canvas.clipPath(clipP)
                    canvas.drawBitmap(coverBmp, null, thumbRect, Paint(Paint.FILTER_BITMAP_FLAG))
                    canvas.restore()
                    labelP.textAlign = Paint.Align.LEFT
                    canvas.drawText(project.widgets.trackTitle.uppercase().take(18), thumbRect.right + 6f * uiScale, body.top + 18f * uiScale, labelP)
                } else {
                    canvas.drawText(project.widgets.trackTitle.uppercase().take(20), tx, body.top + 18f * uiScale, labelP)
                }
                val win = RectF(body.left + 10f * uiScale, body.top + 28f * uiScale, body.right - 10f * uiScale, body.bottom - 24f * uiScale)
                canvas.drawRoundRect(win, 6f * uiScale, 6f * uiScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(10, 11, 14) })
                val spokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = 1.8f * uiScale; color = Color.argb(153, 255, 255, 255)
                }
                val reelR = 11.5f * uiScale
                listOf(win.left + win.width() * 0.30f, win.left + win.width() * 0.70f).forEach { rx ->
                    val ry = win.centerY()
                    canvas.save()
                    canvas.rotate((timeSec * 90f) % 360f, rx, ry)
                    canvas.drawCircle(rx, ry, reelR, spokeP)
                    for (k in 0 until 6) {
                        val a = k * PI.toFloat() / 3f
                        canvas.drawLine(rx + cos(a) * reelR * 0.4f, ry + sin(a) * reelR * 0.4f, rx + cos(a) * reelR, ry + sin(a) * reelR, spokeP)
                    }
                    canvas.restore()
                }
                val slotW = cw * 0.65f
                canvas.drawRoundRect(
                    RectF(tx - slotW * 0.5f, body.bottom - 14f * uiScale, tx + slotW * 0.5f, body.bottom - 8f * uiScale),
                    3f * uiScale, 3f * uiScale,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(30, 255, 255, 255) },
                )
            }
            TurntableStyle.NONE -> if (project.media.showCoverFrame && assets.coverBitmap != null) {
                val s = coverSize * albumPulse
                val left = coverCenterX - s * 0.5f
                val top = coverCenterY - s * 0.5f
                val rect = RectF(left, top, left + s, top + s)
                val corner = (project.media.coverCornerRadius * uiScale).coerceAtLeast(4f)
                val clipPath = Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) }
                canvas.save()
                canvas.clipPath(clipPath)
                val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (project.media.coverOpacity * 255).toInt().coerceIn(0, 255)
                }
                canvas.drawBitmap(assets.coverBitmap, null, rect, bmpPaint)
                canvas.restore()
                canvas.drawRoundRect(
                    rect, corner, corner,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE; strokeWidth = 1.2f * uiScale; color = Color.argb(56, 255, 255, 255)
                    },
                )
            }
        }

        // 5. Track Info Card at stored offsets (matching Space Grotesk + Inter)
        if (project.widgets.showTrackCard) {
            val tx = cx + project.widgets.trackCardOffsetX * fw
            val ty = cy + project.widgets.trackCardOffsetY * fh
            val titleSize = (if (project.aspectRatio == AspectRatioPreset.RATIO_9_16) 15f else 13f) * uiScale
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                typeface = Typeface.create(assets.spaceGroteskTypeface, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                textSize = titleSize
                letterSpacing = 0.14f
                setShadowLayer(8f * uiScale, 0f, 2f * uiScale, Color.argb(180, 0, 0, 0))
            }
            val artistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(186, 194, 208)
                typeface = assets.interTypeface
                textAlign = Paint.Align.CENTER
                textSize = 10f * uiScale
                letterSpacing = 0.08f
                setShadowLayer(6f * uiScale, 0f, 2f * uiScale, Color.argb(160, 0, 0, 0))
            }
            canvas.drawText(project.widgets.trackTitle.uppercase(), tx, ty, titlePaint)
            canvas.drawText(project.widgets.artistName, tx, ty + 14f * uiScale, artistPaint)
        }

        // 6. Synced Lyrics with exact Font, Karaoke, Typewriter, Fade, Slide, Letter Spacing, Pill & Shadow
        if (project.lyrics.enabled && project.lyrics.lines.isNotEmpty()) {
            val lines = project.lyrics.lines
            val activeIdx = lines.indexOfLast { it.timestampMs <= timeMs }.coerceAtLeast(0)
            val current = lines[activeIdx]
            val nextTime = lines.getOrNull(activeIdx + 1)?.timestampMs ?: project.audio.durationMs
            val lineDur = (nextTime - current.timestampMs).coerceAtLeast(600L)
            val lineProgress = ((timeMs - current.timestampMs).toFloat() / lineDur).coerceIn(0f, 1f)

            val displayText = when (project.lyrics.animation) {
                LyricAnimationStyle.TYPEWRITER -> {
                    val count = (current.text.length * (lineProgress * 1.4f).coerceIn(0f, 1f)).toInt().coerceAtLeast(1)
                    current.text.take(count)
                }
                else -> current.text
            }

            val animAlpha = when (project.lyrics.animation) {
                LyricAnimationStyle.FADE, LyricAnimationStyle.BLUR_IN ->
                    (lineProgress * 5f).coerceIn(0.15f, 1f) * ((1f - lineProgress) * 5f).coerceIn(0.25f, 1f)
                else -> 1f
            }
            val slideY = if (project.lyrics.animation == LyricAnimationStyle.SLIDE) {
                (1f - (lineProgress * 6f).coerceIn(0f, 1f)) * 12f * uiScale
            } else 0f

            val baseColor = project.lyrics.textColorHex.toInt()
            val hlColor = project.lyrics.highlightColorHex.toInt()
            val useWordKaraoke = project.lyrics.animation == LyricAnimationStyle.KARAOKE && project.lyrics.wordLevelKaraoke

            val lx = cx + project.lyrics.offsetX * fw
            val ly = cy + project.lyrics.offsetY * fh + slideY
            val fontSizePx = (project.lyrics.fontSizeSp * 0.62f * uiScale).coerceAtLeast(12f)
            val lyricTypeface = Typeface.create(assets.typefaceFor(project.lyrics.font), Typeface.BOLD)
            val lyricPaint = scratch.lyricBasePaint.apply {
                reset()
                isAntiAlias = true
                color = Color.argb(
                    (Color.alpha(baseColor) * animAlpha).toInt().coerceIn(0, 255),
                    Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor),
                )
                typeface = lyricTypeface
                textAlign = Paint.Align.CENTER
                textSize = fontSizePx
                letterSpacing = (project.lyrics.letterSpacing / 16f).coerceIn(-0.08f, 0.35f)
                if (project.lyrics.dropShadow) {
                    setShadowLayer(8f * uiScale, 0f, 2f * uiScale, Color.argb((215 * animAlpha).toInt(), 0, 0, 0))
                }
            }
            val maxTextW = fw * 0.84f
            val wrappedLines = wrapTextToTwoLines(displayText, lyricPaint, maxTextW)
            val lineHeight = fontSizePx * 1.24f
            val blockTop = ly - (wrappedLines.size - 1) * lineHeight * 0.5f
            if (project.lyrics.showPillBackground) {
                val widest = wrappedLines.maxOfOrNull { lyricPaint.measureText(it) } ?: 0f
                val padX = 12f * uiScale
                val padY = 6f * uiScale
                val top = blockTop - fontSizePx - padY * 0.35f
                val bot = blockTop + (wrappedLines.size - 1) * lineHeight + padY * 1.4f
                scratch.genericPaint.shader = null
                scratch.genericPaint.color = Color.argb((142 * animAlpha).toInt(), 0, 0, 0)
                scratch.rectF.set(lx - widest * 0.5f - padX, top, lx + widest * 0.5f + padX, bot)
                canvas.drawRoundRect(scratch.rectF, 10f * uiScale, 10f * uiScale, scratch.genericPaint)
            }

            if (useWordKaraoke) {
                val (timedWords, activeWordIdx) = WordSyncAligner.resolveWordSweep(current, nextTime, timeMs)
                val wordLines = if (wrappedLines.size == 2) {
                    val firstLineWordCount = wrappedLines[0].split(' ').count { it.isNotBlank() }.coerceIn(1, timedWords.size)
                    listOf(
                        timedWords.subList(0, firstLineWordCount),
                        timedWords.subList(firstLineWordCount, timedWords.size),
                    )
                } else {
                    listOf(timedWords)
                }
                val spaceW = lyricPaint.measureText(" ")
                val sweepPaint = scratch.lyricSweepPaint.apply {
                    reset()
                    isAntiAlias = true
                    typeface = lyricTypeface
                    textAlign = Paint.Align.LEFT
                    textSize = fontSizePx
                    letterSpacing = lyricPaint.letterSpacing
                    if (project.lyrics.dropShadow) {
                        setShadowLayer(8f * uiScale, 0f, 2f * uiScale, Color.argb((215 * animAlpha).toInt(), 0, 0, 0))
                    }
                }
                val dimBase = Color.argb(
                    (Color.alpha(baseColor) * 0.72f * animAlpha).toInt().coerceIn(0, 255),
                    Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor),
                )
                val solidHl = Color.argb(
                    (Color.alpha(hlColor) * animAlpha).toInt().coerceIn(0, 255),
                    Color.red(hlColor), Color.green(hlColor), Color.blue(hlColor),
                )

                var globalWordCursor = 0
                wordLines.forEachIndexed { rowIdx, rowWords ->
                    val baselineY = blockTop + rowIdx * lineHeight
                    val widths = rowWords.map { sweepPaint.measureText(it.text) }
                    val totalW = widths.sum() + spaceW * (rowWords.size - 1).coerceAtLeast(0)
                    var cursorX = lx - totalW * 0.5f
                    rowWords.forEachIndexed { localIdx, lw ->
                        val wPx = widths[localIdx].coerceAtLeast(1f)
                        val gIdx = globalWordCursor + localIdx
                        when {
                            gIdx < activeWordIdx -> {
                                sweepPaint.shader = null
                                sweepPaint.color = solidHl
                                canvas.drawText(lw.text, cursorX, baselineY, sweepPaint)
                            }
                            gIdx == activeWordIdx -> {
                                val span = (lw.endMs - lw.startMs).coerceAtLeast(80L)
                                val frac = ((timeMs - lw.startMs).toFloat() / span).coerceIn(0f, 1f)
                                val splitX = cursorX + wPx * frac
                                val feather = (4f * uiScale).coerceAtLeast(2f)
                                sweepPaint.shader = LinearGradient(
                                    splitX - feather, 0f, splitX + feather, 0f,
                                    solidHl, dimBase, Shader.TileMode.CLAMP,
                                )
                                canvas.save()
                                val pop = 1f + 0.055f * sin(frac * PI.toFloat())
                                canvas.scale(pop, pop, cursorX + wPx * 0.5f, baselineY - fontSizePx * 0.35f)
                                canvas.drawText(lw.text, cursorX, baselineY, sweepPaint)
                                canvas.restore()
                                sweepPaint.shader = null
                            }
                            else -> {
                                sweepPaint.shader = null
                                sweepPaint.color = dimBase
                                canvas.drawText(lw.text, cursorX, baselineY, sweepPaint)
                            }
                        }
                        cursorX += wPx + spaceW
                    }
                    globalWordCursor += rowWords.size
                }
            } else {
                val textColor = if (project.lyrics.animation == LyricAnimationStyle.KARAOKE && lineProgress > 0.08f) {
                    lerpArgb(baseColor, hlColor, (lineProgress * 1.2f).coerceIn(0f, 1f))
                } else baseColor
                lyricPaint.color = Color.argb(
                    (Color.alpha(textColor) * animAlpha).toInt().coerceIn(0, 255),
                    Color.red(textColor), Color.green(textColor), Color.blue(textColor),
                )
                wrappedLines.forEachIndexed { i, ln ->
                    canvas.drawText(ln, lx, blockTop + i * lineHeight, lyricPaint)
                }
            }
        }

        // 6b. Custom Text Overlays
        project.textOverlays.forEach { overlay ->
            val tx = cx + overlay.offsetX * fw
            val ty = cy + overlay.offsetY * fh
            val alphaInt = (overlay.opacity.coerceIn(0.05f, 1f) * 255).toInt()
            val tColor = overlay.colorHex.toInt()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(
                    assets.typefaceFor(overlay.font),
                    if (overlay.bold) Typeface.BOLD else Typeface.NORMAL,
                )
                textSize = (overlay.fontSizeSp * 0.62f * uiScale).coerceAtLeast(10f)
                textAlign = Paint.Align.CENTER
                letterSpacing = (overlay.letterSpacing / 12f).coerceIn(-0.08f, 0.35f)
                color = Color.argb(
                    (Color.alpha(tColor) * overlay.opacity.coerceIn(0.05f, 1f)).toInt().coerceIn(0, 255),
                    Color.red(tColor), Color.green(tColor), Color.blue(tColor),
                )
                if (overlay.shadow) {
                    setShadowLayer(7f * uiScale, 0f, 2f * uiScale, Color.argb((190 * overlay.opacity).toInt().coerceIn(0, 255), 0, 0, 0))
                }
            }
            val lines = overlay.text.ifBlank { "Text" }.split("\n")
            val lh = paint.textSize * 1.24f
            canvas.save()
            canvas.translate(tx, ty)
            canvas.rotate(overlay.rotationDeg)
            val topBaseline = -(lines.size - 1) * lh * 0.5f + paint.textSize * 0.35f
            if (overlay.bgPill) {
                val maxW = lines.maxOfOrNull { paint.measureText(it) } ?: 0f
                val padX = 12f * uiScale
                val padY = 6f * uiScale
                val bgCol = overlay.bgColorHex.toInt()
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(
                        (Color.alpha(bgCol) * overlay.opacity.coerceIn(0.05f, 1f)).toInt().coerceIn(0, 255),
                        Color.red(bgCol), Color.green(bgCol), Color.blue(bgCol),
                    )
                }
                val topY = topBaseline - paint.textSize - padY * 0.3f
                val botY = topBaseline + (lines.size - 1) * lh + padY * 1.3f
                canvas.drawRoundRect(RectF(-maxW / 2f - padX, topY, maxW / 2f + padX, botY), 10f * uiScale, 10f * uiScale, bgPaint)
            }
            lines.forEachIndexed { idx, ln ->
                canvas.drawText(ln, 0f, topBaseline + idx * lh, paint)
            }
            canvas.restore()
            if (alphaInt < 0) Unit
        }

        // 6c. Emoji & GIF / Local Image Stickers
        project.stickers.forEach { sticker ->
            val sx = cx + sticker.offsetX * fw
            val sy = cy + sticker.offsetY * fh
            val alphaInt = (sticker.opacity.coerceIn(0.05f, 1f) * 255).toInt().coerceIn(0, 255)
            val sizePx = min(fw, fh) * 0.16f * sticker.scale.coerceIn(0.3f, 2.8f)
            canvas.save()
            canvas.translate(sx, sy)
            canvas.rotate(sticker.rotationDeg)
            if (sticker.kind == StickerKind.EMOJI) {
                val isWordBadge = sticker.value.length > 2 && sticker.value.all { it.isLetter() }
                if (isWordBadge) {
                    val badgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = Typeface.create(assets.jetbrainsMonoTypeface, Typeface.BOLD)
                        textSize = 12f * sticker.scale.coerceIn(0.4f, 2.5f) * uiScale
                        textAlign = Paint.Align.CENTER
                        color = Color.argb(alphaInt, 255, 255, 255)
                    }
                    val tw = badgeP.measureText(sticker.value)
                    val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb((alphaInt * 0.88f).toInt(), 124, 92, 255)
                    }
                    val h = badgeP.textSize * 1.5f
                    canvas.drawRoundRect(RectF(-tw / 2f - 10f * uiScale, -h / 2f, tw / 2f + 10f * uiScale, h / 2f), 8f * uiScale, 8f * uiScale, bgP)
                    canvas.drawText(sticker.value, 0f, badgeP.textSize * 0.35f, badgeP)
                } else {
                    val emojiP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 34f * sticker.scale.coerceIn(0.35f, 2.6f) * uiScale
                        textAlign = Paint.Align.CENTER
                        alpha = alphaInt
                    }
                    canvas.drawText(sticker.value, 0f, emojiP.textSize * 0.34f, emojiP)
                }
            } else {
                GifFrameHelper.drawStickerFrame(
                    canvas = canvas,
                    context = context,
                    uriString = sticker.value,
                    timeMs = timeMs,
                    targetWidth = sizePx,
                    targetHeight = sizePx,
                    alphaInt = alphaInt,
                    preferDeterministic = true,
                )
            }
            canvas.restore()
        }

        // 7. Progress Bar (Circular Arc / Pill / Thin Line) & Timer (with remaining toggle)
        val dur = project.audio.durationMs.coerceAtLeast(1000L)
        val prog = (timeMs.toFloat() / dur).coerceIn(0f, 1f)
        val barCol = project.spectrumLayers.firstOrNull()?.endColorHex?.toInt() ?: 0xFF00E5C3.toInt()
        if (project.widgets.progressBarStyle == ProgressBarStyle.CIRCULAR_ARC) {
            val arcR = coverSize * 1.48f * 0.5f
            val arcRect = RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            val bgArcP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 3f * uiScale; strokeCap = Paint.Cap.ROUND; color = Color.argb(36, 255, 255, 255)
            }
            val fgArcP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 3.5f * uiScale; strokeCap = Paint.Cap.ROUND; color = barCol
            }
            canvas.drawArc(arcRect, -90f, 360f, false, bgArcP)
            canvas.drawArc(arcRect, -90f, 360f * prog, false, fgArcP)
        }
        val padH = 18f * uiScale
        val padB = 10f * uiScale
        if (project.widgets.progressBarStyle == ProgressBarStyle.THIN_LINE ||
            project.widgets.progressBarStyle == ProgressBarStyle.PILL
        ) {
            val barW = (fw - padH * 2f).coerceAtLeast(40f)
            val barH = (if (project.widgets.progressBarStyle == ProgressBarStyle.PILL) 4f else 2f) * uiScale
            val barY = fh - padB - (if (project.widgets.showTimer) 16f * uiScale else 0f) - barH
            canvas.drawRoundRect(RectF(padH, barY, padH + barW, barY + barH), barH, barH, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255) })
            canvas.drawRoundRect(RectF(padH, barY, padH + barW * prog, barY + barH), barH, barH, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barCol })
        }
        if (project.widgets.showTimer) {
            val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = assets.jetbrainsMonoTypeface
                color = Color.argb(204, 240, 243, 248)
                textSize = 9f * uiScale
            }
            val ty = fh - padB
            canvas.drawText(formatTimecode(timeMs), padH, ty, tPaint)
            tPaint.textAlign = Paint.Align.RIGHT
            tPaint.color = Color.argb(216, 160, 169, 184)
            val rightText = if (project.widgets.showRemainingTime) {
                "-${formatTimecode((dur - timeMs).coerceAtLeast(0L))}"
            } else {
                formatTimecode(dur)
            }
            canvas.drawText(rightText, fw - padH, ty, tPaint)
        }

        // 8. Optics FX Overlays (Pre-baked static vignette + VHS Scanlines, Film Grain, Chromatic Aberration)
        val cachedVignette = assets.vignetteBitmap
        if (cachedVignette != null) {
            scratch.bitmapPaint.colorFilter = null
            scratch.bitmapPaint.alpha = 255
            canvas.drawBitmap(cachedVignette, 0f, 0f, scratch.bitmapPaint)
        } else if (project.fx.vignette > 0.02f) {
            scratch.genericPaint.shader = RadialGradient(
                cx, cy, maxOf(fw, fh) * 0.68f,
                Color.TRANSPARENT,
                Color.argb((project.fx.vignette * 0.82f * 255).toInt().coerceIn(0, 220), 0, 0, 0),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, fw, fh, scratch.genericPaint)
            scratch.genericPaint.shader = null
        }
        if (project.fx.vhsScanlines > 0.02f) {
            val sPaint = Paint().apply {
                color = Color.argb((project.fx.vhsScanlines * 0.25f).coerceAtMost(0.32f).let { (it * 255).toInt() }, 0, 0, 0)
                strokeWidth = 1.5f * uiScale
            }
            var y = 0f
            val step = 5f * uiScale
            while (y < fh) {
                canvas.drawLine(0f, y, fw, y, sPaint)
                y += step
            }
        }
        if (project.fx.filmGrain > 0.03f) {
            val dots = (project.fx.filmGrain * 180).toInt()
            val rng = Random((timeSec * 12f).toInt())
            val gPaint = Paint().apply {
                color = Color.argb((project.fx.filmGrain * 0.14f * 255).toInt().coerceIn(4, 65), 255, 255, 255)
            }
            for (i in 0 until dots) {
                canvas.drawCircle(rng.nextFloat() * fw, rng.nextFloat() * fh, 1.1f * uiScale, gPaint)
            }
        }
        if (project.fx.chromaticAberration > 0.08f) {
            val off = project.fx.chromaticAberration * 5f * (0.4f + fft.beatPulse * 0.8f) * uiScale
            val cPaint = Paint().apply {
                style = Paint.Style.STROKE
                strokeWidth = 4f * uiScale
            }
            val ca = (0.06f * project.fx.chromaticAberration * 255).toInt().coerceIn(6, 50)
            cPaint.color = Color.argb(ca, 255, 77, 106)
            canvas.drawRect(-off, 0f, fw - off, fh, cPaint)
            cPaint.color = Color.argb(ca, 0, 229, 195)
            canvas.drawRect(off, 0f, fw + off, fh, cPaint)
        }

        if (project.widgets.showWatermark) {
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(assets.spaceGroteskTypeface, Typeface.BOLD)
                color = Color.argb(145, 240, 243, 248)
                textSize = 8.5f * uiScale
                letterSpacing = 0.14f
                textAlign = Paint.Align.RIGHT
                setShadowLayer(4f * uiScale, 0f, 1f * uiScale, Color.argb(160, 0, 0, 0))
            }
            canvas.drawText("SONORA STUDIO", fw - 14f * uiScale, 18f * uiScale, wmPaint)
        }

        if (kf.blurAdd > 0.04f) {
            val hazeAlpha = (kf.blurAdd * 68f).toInt().coerceIn(0, 72)
            canvas.drawColor(Color.argb(hazeAlpha, 12, 14, 20))
        }

        canvas.restoreToCount(kfLayerSave)
    }

    private fun wrapTextToTwoLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (paint.measureText(text) <= maxWidth || !text.contains(' ')) return listOf(text)
        val words = text.split(' ')
        var bestSplit = words.size / 2
        var bestDiff = Float.MAX_VALUE
        for (i in 1 until words.size) {
            val w1 = paint.measureText(words.subList(0, i).joinToString(" "))
            val w2 = paint.measureText(words.subList(i, words.size).joinToString(" "))
            val diff = abs(w1 - w2)
            if (diff < bestDiff) {
                bestDiff = diff
                bestSplit = i
            }
        }
        return listOf(
            words.subList(0, bestSplit).joinToString(" "),
            words.subList(bestSplit, words.size).joinToString(" "),
        )
    }

    private data class ConfiguredVideoEncoder(
        val codec: MediaCodec,
        val width: Int,
        val height: Int,
        val colorFormat: Int,
        val mime: String,
        val inputSurface: android.view.Surface? = null,
    )

    private suspend fun encodeVideoWithAudioMp4(
        project: SonoraProject,
        ratio: AspectRatioPreset,
        width: Int,
        height: Int,
        startOffsetMs: Long,
        totalSec: Int,
        config: ExportConfig,
        timeline: SpectrumTimeline?,
        audioFile: File?,
        outputFile: File,
        onFrameProgress: (Float, Float, Float, Int, String) -> Unit,
    ): String {
        val fps = config.fps.coerceIn(24, 60)
        val totalFrames = (totalSec * fps).coerceAtLeast(fps)

        if (config.preferGpuSurface) {
            val gpuAttempt = try {
                encodeWithGpuSurface(
                    project = project,
                    ratio = ratio,
                    width = width,
                    height = height,
                    startOffsetMs = startOffsetMs,
                    totalSec = totalSec,
                    fps = fps,
                    totalFrames = totalFrames,
                    config = config,
                    timeline = timeline,
                    audioFile = audioFile,
                    outputFile = outputFile,
                    onFrameProgress = { p, cFps, spd, eta -> onFrameProgress(p, cFps, spd, eta, "GPU") },
                )
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "GPU Surface EGL export unavailable; falling back to parallel CPU YUV420", t)
                if (outputFile.exists()) runCatching { outputFile.delete() }
                false
            }
            if (gpuAttempt && outputFile.exists() && outputFile.length() >= 1024L) {
                return "GPU"
            }
        }

        val encoderBundle = createBestVideoEncoder(
            ratio = ratio,
            requestedWidth = width,
            requestedHeight = height,
            fps = fps,
            bitrateMbps = config.bitrateMbps,
            preferredMime = config.codec.mimeType,
        ) ?: error("No compatible H.264/HEVC video encoder found on device")

        val activeEncoder = encoderBundle.codec
        val encW = encoderBundle.width
        val encH = encoderBundle.height

        if (outputFile.exists()) outputFile.delete()
        var muxer: MediaMuxer? = null
        var videoTrackIdx = -1
        var audioTrackIdx = -1
        var muxerStarted = false
        var muxerStopped = false
        var videoSamplesWritten = 0
        var audioSamplesWritten = 0
        var lastVideoPtsUs = -1L
        var lastAudioPtsUs = -1L
        var audioEosReached = false
        val maxAudioUs = totalSec * 1_000_000L
        val audioSampleBuf = ByteBuffer.allocateDirect(64 * 1024)
        val audioInfo = MediaCodec.BufferInfo()

        val audioExtractor = if (audioFile != null && audioFile.exists() && audioFile.length() > 128L) {
            runCatching {
                MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
            }.getOrNull()
        } else null
        var audioSourceTrack = -1
        var audioFormat: MediaFormat? = null
        if (audioExtractor != null) {
            for (t in 0 until audioExtractor.trackCount) {
                val f = audioExtractor.getTrackFormat(t)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audioExtractor.selectTrack(t)
                    audioSampleBuf.clear()
                    val peekSz = runCatching { audioExtractor.readSampleData(audioSampleBuf, 0) }.getOrDefault(-1)
                    val peekPts = audioExtractor.sampleTime
                    if (peekSz > 0 && peekPts in 0L..maxAudioUs) {
                        audioSourceTrack = t
                        audioFormat = f
                    } else {
                        Log.w(TAG, "Audio track has no usable samples (peekSz=$peekSz, peekPts=$peekPts); exporting video-only")
                        audioEosReached = true
                    }
                    break
                }
            }
        }

        fun pumpAudioUpTo(limitPtsUs: Long) {
            val activeMuxer = muxer ?: return
            val extractor = audioExtractor ?: return
            if (!muxerStarted || audioTrackIdx < 0 || audioSourceTrack < 0 || audioEosReached) return
            while (!audioEosReached) {
                audioSampleBuf.clear()
                val sz = runCatching { extractor.readSampleData(audioSampleBuf, 0) }.getOrDefault(-1)
                if (sz < 0) {
                    audioEosReached = true
                    break
                }
                val rawPts = extractor.sampleTime
                if (rawPts < 0L || rawPts > maxAudioUs) {
                    audioEosReached = true
                    break
                }
                if (sz > 0) {
                    val pts = if (rawPts <= lastAudioPtsUs) lastAudioPtsUs + 1L else rawPts
                    val extFlags = extractor.sampleFlags
                    val codecFlags = if ((extFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    audioSampleBuf.position(0)
                    audioSampleBuf.limit(sz)
                    audioInfo.set(0, sz, pts, codecFlags)
                    val wrote = runCatching {
                        activeMuxer.writeSampleData(audioTrackIdx, audioSampleBuf, audioInfo)
                    }
                    if (wrote.isFailure) {
                        Log.w(TAG, "Audio mux sample write failed; ending audio track safely", wrote.exceptionOrNull())
                        audioEosReached = true
                        break
                    }
                    lastAudioPtsUs = pts
                    audioSamplesWritten++
                    val advanced = runCatching { extractor.advance() }.getOrDefault(false)
                    if (!advanced) {
                        audioEosReached = true
                        break
                    }
                    if (pts >= limitPtsUs) break
                } else {
                    val advanced = runCatching { extractor.advance() }.getOrDefault(false)
                    if (!advanced) {
                        audioEosReached = true
                        break
                    }
                }
            }
        }

        var pendingVideoFormat: MediaFormat? = null
        val pendingVideoSamples = mutableListOf<Pair<ByteBuffer, MediaCodec.BufferInfo>>()
        fun ensureMuxerStartedWithFirstSample() {
            if (muxerStarted) return
            val vf = pendingVideoFormat ?: return
            if (pendingVideoSamples.isEmpty()) return
            val created = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = created
            videoTrackIdx = created.addTrack(vf)
            if (audioFormat != null && !audioEosReached) {
                runCatching {
                    audioTrackIdx = created.addTrack(audioFormat)
                }.onFailure { e ->
                    Log.w(TAG, "Skipping audio track mux due to format error", e)
                    audioTrackIdx = -1
                    audioEosReached = true
                }
            }
            created.start()
            muxerStarted = true
            pendingVideoSamples.forEach { (b, info) ->
                if (info.presentationTimeUs > lastVideoPtsUs) {
                    created.writeSampleData(videoTrackIdx, b, info)
                    lastVideoPtsUs = info.presentationTimeUs
                    videoSamplesWritten++
                }
            }
            pendingVideoSamples.clear()
            // Write at least one audio sample immediately so neither track is ever empty.
            pumpAudioUpTo(lastVideoPtsUs.coerceAtLeast(0L))
        }

        fun onVideoFormatReady(vf: MediaFormat) {
            pendingVideoFormat = vf
            ensureMuxerStartedWithFirstSample()
        }

        fun writeVideoSample(buf: ByteBuffer, info: MediaCodec.BufferInfo) {
            val activeMuxer = muxer
            if (muxerStarted && activeMuxer != null && videoTrackIdx >= 0) {
                val safePts = if (info.presentationTimeUs <= lastVideoPtsUs) lastVideoPtsUs + 1L else info.presentationTimeUs
                val safeInfo = MediaCodec.BufferInfo().apply {
                    set(info.offset, info.size, safePts, info.flags)
                }
                activeMuxer.writeSampleData(videoTrackIdx, buf, safeInfo)
                lastVideoPtsUs = safePts
                videoSamplesWritten++
            } else {
                val copy = ByteBuffer.allocateDirect(info.size)
                val dup = buf.duplicate()
                dup.position(info.offset)
                dup.limit(info.offset + info.size)
                copy.put(dup)
                copy.flip()
                val copyInfo = MediaCodec.BufferInfo().apply {
                    set(0, info.size, info.presentationTimeUs.coerceAtLeast(0L), info.flags)
                }
                pendingVideoSamples.add(copy to copyInfo)
                ensureMuxerStartedWithFirstSample()
            }
        }

        val assets = loadLoadedAssets(project, encW, encH)
        val scratch = FrameRenderScratch()
        val bmp = Bitmap.createBitmap(encW, encH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pixels = IntArray(encW * encH)
        val yuvBuffer = ByteArray(encW * encH * 3 / 2)
        val binsBuf = FloatArray(64)
        val waveBuf = FloatArray(64)
        val videoInfo = MediaCodec.BufferInfo()
        val startWall = System.currentTimeMillis()
        var lastProgressWall = 0L

        try {
            val inputFmt = runCatching { activeEncoder.inputFormat }.getOrNull()
            val actualColorFmt = if (inputFmt != null && inputFmt.containsKey(MediaFormat.KEY_COLOR_FORMAT)) {
                inputFmt.getInteger(MediaFormat.KEY_COLOR_FORMAT)
            } else {
                encoderBundle.colorFormat
            }
            val encStride = if (inputFmt != null && inputFmt.containsKey(MediaFormat.KEY_STRIDE)) {
                inputFmt.getInteger(MediaFormat.KEY_STRIDE).coerceAtLeast(encW)
            } else {
                encW
            }
            val encSliceHeight = if (inputFmt != null && inputFmt.containsKey(MediaFormat.KEY_SLICE_HEIGHT)) {
                inputFmt.getInteger(MediaFormat.KEY_SLICE_HEIGHT).coerceAtLeast(encH)
            } else {
                encH
            }
            val fallbackSemiPlanar = actualColorFmt == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar ||
                actualColorFmt == MediaCodecInfo.CodecCapabilities.COLOR_QCOM_FormatYUV420SemiPlanar ||
                actualColorFmt == MediaCodecInfo.CodecCapabilities.COLOR_TI_FormatYUV420PackedSemiPlanar

            var useInputImage = actualColorFmt == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible

            for (frame in 0 until totalFrames) {
                coroutineContext.ensureActive()
                val timeMs = startOffsetMs + (frame * 1000L) / fps
                val timeSec = frame.toFloat() / fps.toFloat()

                val fft = sampleFftForFrame(timeline, timeMs, timeMs / 1000f, binsBuf, waveBuf)
                drawFullFrame(canvas, project, encW, encH, timeMs, timeSec, fft, assets, scratch)
                bmp.getPixels(pixels, 0, encW, 0, 0, encW, encH)

                var queued = false
                var retries = 0
                while (!queued && retries < 200) {
                    coroutineContext.ensureActive()
                    val inIdx = activeEncoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val ptsUs = frame * 1_000_000L / fps
                        var wroteImage = false
                        if (useInputImage) {
                            val img = runCatching { activeEncoder.getInputImage(inIdx) }.getOrNull()
                            if (img != null) {
                                try {
                                    writeArgbToInputImage(pixels, encW, encH, img)
                                    val packedBytes = (encW * encH * 3) / 2
                                    val yCap = img.planes[0].buffer.capacity()
                                    val stridedBytes = (img.planes[0].rowStride * encH * 3) / 2
                                    val queueSize = if (yCap >= packedBytes) {
                                        min(yCap, maxOf(packedBytes, stridedBytes))
                                    } else {
                                        packedBytes
                                    }
                                    activeEncoder.queueInputBuffer(inIdx, 0, queueSize, ptsUs, 0)
                                    wroteImage = true
                                } finally {
                                    img.close()
                                }
                            } else {
                                useInputImage = false
                            }
                        }
                        if (!wroteImage) {
                            val inBuf = activeEncoder.getInputBuffer(inIdx)
                                ?: error("Video encoder returned null input buffer")
                            inBuf.clear()
                            val written = writeArgbToYuvByteBuffer(
                                argb = pixels,
                                width = encW,
                                height = encH,
                                stride = encStride,
                                sliceHeight = encSliceHeight,
                                semiPlanar = fallbackSemiPlanar,
                                dst = inBuf,
                                scratch = yuvBuffer,
                            )
                            activeEncoder.queueInputBuffer(inIdx, 0, written, ptsUs, 0)
                        }
                        queued = true
                    } else {
                        retries++
                        drainVideoToMuxer(
                            encoder = activeEncoder,
                            bufferInfo = videoInfo,
                            endOfStream = false,
                            onFormatReady = ::onVideoFormatReady,
                            onSample = ::writeVideoSample,
                        )
                        pumpAudioUpTo(lastVideoPtsUs)
                    }
                }
                if (!queued) {
                    error("Video encoder input queue timed out at frame $frame")
                }

                drainVideoToMuxer(
                    encoder = activeEncoder,
                    bufferInfo = videoInfo,
                    endOfStream = false,
                    onFormatReady = ::onVideoFormatReady,
                    onSample = ::writeVideoSample,
                )
                pumpAudioUpTo(lastVideoPtsUs)

                val now = System.currentTimeMillis()
                if (frame == 0 || frame == totalFrames - 1 || now - lastProgressWall >= 180L) {
                    lastProgressWall = now
                    val elapsed = ((now - startWall) / 1000f).coerceAtLeast(0.1f)
                    val curFps = (frame + 1) / elapsed
                    val eta = ((totalFrames - frame - 1) / curFps.coerceAtLeast(0.5f)).toInt()
                    onFrameProgress((frame + 1f) / totalFrames.toFloat() * 0.92f, curFps, curFps / fps, eta, "CPU")
                }
            }

            // Signal EOS with retry so it is never silently dropped
            var eosQueued = false
            var eosTries = 0
            val eosPtsUs = totalFrames * 1_000_000L / fps
            while (!eosQueued && eosTries < 200) {
                coroutineContext.ensureActive()
                val eosIn = activeEncoder.dequeueInputBuffer(15_000L)
                if (eosIn >= 0) {
                    activeEncoder.queueInputBuffer(eosIn, 0, 0, eosPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosQueued = true
                } else {
                    eosTries++
                    drainVideoToMuxer(
                        encoder = activeEncoder,
                        bufferInfo = videoInfo,
                        endOfStream = false,
                        onFormatReady = ::onVideoFormatReady,
                        onSample = ::writeVideoSample,
                    )
                    pumpAudioUpTo(lastVideoPtsUs)
                }
            }

            drainVideoToMuxer(
                encoder = activeEncoder,
                bufferInfo = videoInfo,
                endOfStream = true,
                onFormatReady = ::onVideoFormatReady,
                onSample = ::writeVideoSample,
            )

            if (!muxerStarted || videoSamplesWritten == 0) {
                error("Video encoder produced no output frames")
            }

            // Flush any remaining audio samples up to the end of the clip duration
            pumpAudioUpTo(maxAudioUs)
            onFrameProgress(1f, fps.toFloat(), 1f, 0, "CPU")
        } finally {
            assets.recycle()
            bmp.recycle()
            runCatching { audioExtractor?.release() }
            runCatching { activeEncoder.stop() }
            runCatching { activeEncoder.release() }
            val activeMuxer = muxer
            if (activeMuxer != null) {
                val allTracksPopulated = videoSamplesWritten > 0 && (audioTrackIdx < 0 || audioSamplesWritten > 0)
                if (muxerStarted && !muxerStopped && allTracksPopulated) {
                    runCatching { activeMuxer.stop() }.onFailure { Log.w(TAG, "muxer.stop failed", it) }
                    muxerStopped = true
                }
                if (!muxerStarted || muxerStopped) {
                    runCatching { activeMuxer.release() }
                } else {
                    runCatching { activeMuxer.stop() }
                    runCatching { activeMuxer.release() }
                    runCatching { outputFile.delete() }
                }
            }
        }

        if (!outputFile.exists() || outputFile.length() < 1024L) {
            error("Exported MP4 file is empty or corrupted")
        }
        return "CPU"
    }

    /**
     * Hardware-accelerated zero-copy EGL14 Surface encoding pipeline with double-buffered
     * Bitmap A/B producer/consumer concurrency. Frame N+1 renders on CPU while frame N uploads
     * directly to the encoder Surface via GLUtils.texSubImage2D() with nanosecond CFR PTS.
     */
    private suspend fun encodeWithGpuSurface(
        project: SonoraProject,
        ratio: AspectRatioPreset,
        width: Int,
        height: Int,
        startOffsetMs: Long,
        totalSec: Int,
        fps: Int,
        totalFrames: Int,
        config: ExportConfig,
        timeline: SpectrumTimeline?,
        audioFile: File?,
        outputFile: File,
        onFrameProgress: (Float, Float, Float, Int) -> Unit,
    ) = coroutineScope {
        val encoderBundle = createSurfaceVideoEncoder(
            ratio = ratio,
            requestedWidth = width,
            requestedHeight = height,
            fps = fps,
            bitrateMbps = config.bitrateMbps,
            preferredMime = config.codec.mimeType,
        ) ?: throw IllegalStateException("No COLOR_FormatSurface encoder available")

        val activeEncoder = encoderBundle.codec
        val inputSurface = encoderBundle.inputSurface
            ?: run {
                runCatching { activeEncoder.release() }
                throw IllegalStateException("Encoder did not provide input Surface")
            }
        val encW = encoderBundle.width
        val encH = encoderBundle.height

        if (outputFile.exists()) outputFile.delete()
        var eglEncoder: SurfaceEglEncoder? = null
        var muxer: MediaMuxer? = null
        var videoTrackIdx = -1
        var audioTrackIdx = -1
        var muxerStarted = false
        var muxerStopped = false
        var videoSamplesWritten = 0
        var audioSamplesWritten = 0
        var lastVideoPtsUs = -1L
        var lastAudioPtsUs = -1L
        var audioEosReached = false
        val maxAudioUs = totalSec * 1_000_000L
        val audioSampleBuf = ByteBuffer.allocateDirect(64 * 1024)
        val audioInfo = MediaCodec.BufferInfo()

        val audioExtractor = if (audioFile != null && audioFile.exists() && audioFile.length() > 128L) {
            runCatching {
                MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
            }.getOrNull()
        } else null
        var audioSourceTrack = -1
        var audioFormat: MediaFormat? = null
        if (audioExtractor != null) {
            for (t in 0 until audioExtractor.trackCount) {
                val f = audioExtractor.getTrackFormat(t)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audioExtractor.selectTrack(t)
                    audioSampleBuf.clear()
                    val peekSz = runCatching { audioExtractor.readSampleData(audioSampleBuf, 0) }.getOrDefault(-1)
                    val peekPts = audioExtractor.sampleTime
                    if (peekSz > 0 && peekPts in 0L..maxAudioUs) {
                        audioSourceTrack = t
                        audioFormat = f
                    } else {
                        audioEosReached = true
                    }
                    break
                }
            }
        }

        fun pumpAudioUpTo(limitPtsUs: Long) {
            val activeMuxer = muxer ?: return
            val extractor = audioExtractor ?: return
            if (!muxerStarted || audioTrackIdx < 0 || audioSourceTrack < 0 || audioEosReached) return
            while (!audioEosReached) {
                audioSampleBuf.clear()
                val sz = runCatching { extractor.readSampleData(audioSampleBuf, 0) }.getOrDefault(-1)
                if (sz < 0) {
                    audioEosReached = true
                    break
                }
                val rawPts = extractor.sampleTime
                if (rawPts < 0L || rawPts > maxAudioUs) {
                    audioEosReached = true
                    break
                }
                if (sz > 0) {
                    val pts = if (rawPts <= lastAudioPtsUs) lastAudioPtsUs + 1L else rawPts
                    val codecFlags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    audioSampleBuf.position(0)
                    audioSampleBuf.limit(sz)
                    audioInfo.set(0, sz, pts, codecFlags)
                    val wrote = runCatching {
                        activeMuxer.writeSampleData(audioTrackIdx, audioSampleBuf, audioInfo)
                    }
                    if (wrote.isFailure) {
                        Log.w(TAG, "GPU audio mux write failed; ending audio track safely", wrote.exceptionOrNull())
                        audioEosReached = true
                        break
                    }
                    lastAudioPtsUs = pts
                    audioSamplesWritten++
                    val advanced = runCatching { extractor.advance() }.getOrDefault(false)
                    if (!advanced) {
                        audioEosReached = true
                        break
                    }
                    if (pts >= limitPtsUs) break
                } else {
                    val advanced = runCatching { extractor.advance() }.getOrDefault(false)
                    if (!advanced) {
                        audioEosReached = true
                        break
                    }
                }
            }
        }

        var pendingVideoFormat: MediaFormat? = null
        val pendingVideoSamples = mutableListOf<Pair<ByteBuffer, MediaCodec.BufferInfo>>()
        fun ensureMuxerStartedWithFirstSample() {
            if (muxerStarted) return
            val vf = pendingVideoFormat ?: return
            if (pendingVideoSamples.isEmpty()) return
            val created = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = created
            videoTrackIdx = created.addTrack(vf)
            if (audioFormat != null && !audioEosReached) {
                runCatching {
                    audioTrackIdx = created.addTrack(audioFormat)
                }.onFailure {
                    audioTrackIdx = -1
                    audioEosReached = true
                }
            }
            created.start()
            muxerStarted = true
            pendingVideoSamples.forEach { (b, info) ->
                if (info.presentationTimeUs > lastVideoPtsUs) {
                    created.writeSampleData(videoTrackIdx, b, info)
                    lastVideoPtsUs = info.presentationTimeUs
                    videoSamplesWritten++
                }
            }
            pendingVideoSamples.clear()
            pumpAudioUpTo(lastVideoPtsUs.coerceAtLeast(0L))
        }

        fun onVideoFormatReady(vf: MediaFormat) {
            pendingVideoFormat = vf
            ensureMuxerStartedWithFirstSample()
        }

        fun writeVideoSample(buf: ByteBuffer, info: MediaCodec.BufferInfo) {
            val activeMuxer = muxer
            if (muxerStarted && activeMuxer != null && videoTrackIdx >= 0) {
                val safePts = if (info.presentationTimeUs <= lastVideoPtsUs) lastVideoPtsUs + 1L else info.presentationTimeUs
                val safeInfo = MediaCodec.BufferInfo().apply {
                    set(info.offset, info.size, safePts, info.flags)
                }
                activeMuxer.writeSampleData(videoTrackIdx, buf, safeInfo)
                lastVideoPtsUs = safePts
                videoSamplesWritten++
            } else {
                val copy = ByteBuffer.allocateDirect(info.size)
                val dup = buf.duplicate()
                dup.position(info.offset)
                dup.limit(info.offset + info.size)
                copy.put(dup)
                copy.flip()
                val copyInfo = MediaCodec.BufferInfo().apply {
                    set(0, info.size, info.presentationTimeUs.coerceAtLeast(0L), info.flags)
                }
                pendingVideoSamples.add(copy to copyInfo)
                ensureMuxerStartedWithFirstSample()
            }
        }

        val assets = loadLoadedAssets(project, encW, encH)
        val scratch = FrameRenderScratch()
        val bmpPool = Array(2) { Bitmap.createBitmap(encW, encH, Bitmap.Config.ARGB_8888) }
        val canvases = Array(2) { Canvas(bmpPool[it]) }
        val freeBufChan = Channel<Int>(capacity = 2).apply {
            trySend(0)
            trySend(1)
        }
        val readyFrameChan = Channel<Triple<Int, Int, Long>>(capacity = 2)
        val binsBuf = FloatArray(64)
        val waveBuf = FloatArray(64)
        val videoInfo = MediaCodec.BufferInfo()
        val startWall = System.currentTimeMillis()
        var lastProgressWall = 0L

        val producerJob = launch(Dispatchers.Default) {
            try {
                for (frame in 0 until totalFrames) {
                    coroutineContext.ensureActive()
                    val bufIdx = freeBufChan.receive()
                    val timeMs = startOffsetMs + (frame * 1000L) / fps
                    val timeSec = frame.toFloat() / fps.toFloat()
                    val fft = sampleFftForFrame(timeline, timeMs, timeMs / 1000f, binsBuf, waveBuf)
                    drawFullFrame(canvases[bufIdx], project, encW, encH, timeMs, timeSec, fft, assets, scratch)
                    val ptsNs = (frame * 1_000_000_000L) / fps
                    readyFrameChan.send(Triple(frame, bufIdx, ptsNs))
                }
            } finally {
                readyFrameChan.close()
            }
        }

        val eglDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        try {
            withContext(eglDispatcher) {
                eglEncoder = SurfaceEglEncoder(inputSurface, encW, encH)
                for ((frame, bufIdx, ptsNs) in readyFrameChan) {
                    coroutineContext.ensureActive()
                    eglEncoder?.renderBitmapFrame(bmpPool[bufIdx], ptsNs)
                    freeBufChan.send(bufIdx)

                    drainVideoToMuxer(
                        encoder = activeEncoder,
                        bufferInfo = videoInfo,
                        endOfStream = false,
                        onFormatReady = ::onVideoFormatReady,
                        onSample = ::writeVideoSample,
                    )
                    pumpAudioUpTo(lastVideoPtsUs)

                    val now = System.currentTimeMillis()
                    if (frame == 0 || frame == totalFrames - 1 || now - lastProgressWall >= 140L) {
                        lastProgressWall = now
                        val elapsed = ((now - startWall) / 1000f).coerceAtLeast(0.08f)
                        val curFps = (frame + 1) / elapsed
                        val eta = ((totalFrames - frame - 1) / curFps.coerceAtLeast(0.5f)).toInt()
                        onFrameProgress((frame + 1f) / totalFrames.toFloat() * 0.94f, curFps, curFps / fps, eta)
                    }
                }
                producerJob.join()

                runCatching { activeEncoder.signalEndOfInputStream() }
                drainVideoToMuxer(
                    encoder = activeEncoder,
                    bufferInfo = videoInfo,
                    endOfStream = true,
                    onFormatReady = ::onVideoFormatReady,
                    onSample = ::writeVideoSample,
                )

                if (!muxerStarted || videoSamplesWritten == 0) {
                    error("GPU encoder produced no video frames")
                }

                pumpAudioUpTo(maxAudioUs)
                onFrameProgress(1f, fps.toFloat(), 1f, 0)
            }
        } finally {
            // Always wait for producerJob to exit before recycling shared Bitmaps/assets!
            withContext(NonCancellable) {
                runCatching { producerJob.cancelAndJoin() }
                runCatching {
                    withContext(eglDispatcher) {
                        eglEncoder?.release()
                        eglEncoder = null
                    }
                }
            }
            runCatching { eglDispatcher.close() }
            freeBufChan.close()
            readyFrameChan.close()
            assets.recycle()
            bmpPool.forEach { runCatching { it.recycle() } }
            runCatching { audioExtractor?.release() }
            runCatching { activeEncoder.stop() }
            runCatching { activeEncoder.release() }
            runCatching { inputSurface.release() }
            val activeMuxer = muxer
            if (activeMuxer != null) {
                val allTracksPopulated = videoSamplesWritten > 0 && (audioTrackIdx < 0 || audioSamplesWritten > 0)
                if (muxerStarted && !muxerStopped && allTracksPopulated) {
                    runCatching { activeMuxer.stop() }.onFailure { Log.w(TAG, "GPU muxer.stop failed", it) }
                    muxerStopped = true
                }
                if (!muxerStarted || muxerStopped) {
                    runCatching { activeMuxer.release() }
                } else {
                    runCatching { activeMuxer.stop() }
                    runCatching { activeMuxer.release() }
                    runCatching { outputFile.delete() }
                }
            }
        }
    }

    private fun createSurfaceVideoEncoder(
        ratio: AspectRatioPreset,
        requestedWidth: Int,
        requestedHeight: Int,
        fps: Int,
        bitrateMbps: Int,
        preferredMime: String,
    ): ConfiguredVideoEncoder? {
        val mimes = buildList {
            add(preferredMime)
            if (preferredMime != "video/avc") add("video/avc")
        }
        val shortSides = buildList {
            val reqShort = min(requestedWidth, requestedHeight)
            add(reqShort)
            if (reqShort > 720) add(720)
            if (reqShort > 480) add(480)
        }
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (mime in mimes) {
            val candidates = codecList.codecInfos.filter { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
            for (shortSide in shortSides) {
                val (baseW, baseH) = computeDimensions(ratio, shortSide)
                for (info in candidates) {
                    val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
                    val videoCaps = caps.videoCapabilities ?: continue
                    if (!caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)) continue
                    val wAlign = videoCaps.widthAlignment.coerceAtLeast(2)
                    val hAlign = videoCaps.heightAlignment.coerceAtLeast(2)
                    val w = ((baseW / wAlign) * wAlign).coerceIn(
                        videoCaps.supportedWidths.lower,
                        videoCaps.supportedWidths.upper,
                    )
                    val h = ((baseH / hAlign) * hAlign).coerceIn(
                        videoCaps.supportedHeights.lower,
                        videoCaps.supportedHeights.upper,
                    )
                    if (!videoCaps.isSizeSupported(w, h)) continue

                    val bitrate = bitrateMbps.coerceIn(2, 24) * 1_000_000
                    val clampedBitrate = videoCaps.bitrateRange?.let {
                        bitrate.coerceIn(it.lower, it.upper)
                    } ?: bitrate

                    val result = runCatching {
                        val format = MediaFormat.createVideoFormat(mime, w, h).apply {
                            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                            setInteger(MediaFormat.KEY_BIT_RATE, clampedBitrate)
                            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                        }
                        val codec = MediaCodec.createByCodecName(info.name)
                        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        val surface = codec.createInputSurface()
                        codec.start()
                        ConfiguredVideoEncoder(
                            codec = codec,
                            width = w,
                            height = h,
                            colorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                            mime = mime,
                            inputSurface = surface,
                        )
                    }.getOrNull()
                    if (result != null) {
                        Log.i(TAG, "Using GPU Surface encoder ${info.name} ($mime) ${w}x${h} @${fps}fps")
                        return result
                    }
                }
            }
        }
        return null
    }

    private fun createBestVideoEncoder(
        ratio: AspectRatioPreset,
        requestedWidth: Int,
        requestedHeight: Int,
        fps: Int,
        bitrateMbps: Int,
        preferredMime: String,
    ): ConfiguredVideoEncoder? {
        val mimes = buildList {
            add(preferredMime)
            if (preferredMime != "video/avc") add("video/avc")
        }
        val shortSides = buildList {
            val reqShort = min(requestedWidth, requestedHeight)
            add(reqShort)
            if (reqShort > 720) add(720)
            if (reqShort > 480) add(480)
        }
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val colorPreference = intArrayOf(
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
        )

        for (mime in mimes) {
            val candidates = codecList.codecInfos.filter { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
            for (shortSide in shortSides) {
                val (baseW, baseH) = computeDimensions(ratio, shortSide)
                for (info in candidates) {
                    val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
                    val videoCaps = caps.videoCapabilities ?: continue
                    val wAlign = videoCaps.widthAlignment.coerceAtLeast(2)
                    val hAlign = videoCaps.heightAlignment.coerceAtLeast(2)
                    val w = ((baseW / wAlign) * wAlign).coerceIn(
                        videoCaps.supportedWidths.lower,
                        videoCaps.supportedWidths.upper,
                    )
                    val h = ((baseH / hAlign) * hAlign).coerceIn(
                        videoCaps.supportedHeights.lower,
                        videoCaps.supportedHeights.upper,
                    )
                    if (!videoCaps.isSizeSupported(w, h)) continue

                    for (cf in colorPreference) {
                        if (!caps.colorFormats.contains(cf)) continue
                        val bitrate = bitrateMbps.coerceIn(2, 24) * 1_000_000
                        val clampedBitrate = videoCaps.bitrateRange?.let {
                            bitrate.coerceIn(it.lower, it.upper)
                        } ?: bitrate
                        val codec = runCatching {
                            val format = MediaFormat.createVideoFormat(mime, w, h).apply {
                                setInteger(MediaFormat.KEY_COLOR_FORMAT, cf)
                                setInteger(MediaFormat.KEY_BIT_RATE, clampedBitrate)
                                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                            }
                            MediaCodec.createByCodecName(info.name).apply {
                                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                                start()
                            }
                        }.getOrNull()
                        if (codec != null) {
                            Log.i(TAG, "Using encoder ${info.name} ($mime) ${w}x${h} cf=$cf")
                            return ConfiguredVideoEncoder(codec, w, h, cf, mime)
                        }
                    }
                }
            }
        }
        return null
    }

    private fun drainVideoToMuxer(
        encoder: MediaCodec,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onFormatReady: (MediaFormat) -> Unit,
        onSample: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    ) {
        var idleAttempts = 0
        val maxIdle = if (endOfStream) 300 else 1
        var drained = 0
        val maxBatch = if (endOfStream) Int.MAX_VALUE else 16
        while (idleAttempts < maxIdle && drained < maxBatch) {
            val timeoutUs = if (endOfStream) 10_000L else 0L
            val status = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    idleAttempts++
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatReady(encoder.outputFormat)
                }
                status >= 0 -> {
                    idleAttempts = 0
                    drained++
                    val outBuf = encoder.getOutputBuffer(status)
                    if (outBuf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(infoEnd(bufferInfo))
                        onSample(outBuf, bufferInfo)
                    }
                    encoder.releaseOutputBuffer(status, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                else -> break
            }
        }
    }

    private fun infoEnd(info: MediaCodec.BufferInfo): Int = (info.offset + info.size).coerceAtLeast(info.offset)

    /** Exports real AAC audio track into an M4A container (used standalone OR muxed into MP4). */
    private suspend fun exportAudioOnlyM4a(
        project: SonoraProject,
        config: ExportConfig,
        trimStartMs: Long,
        trimEndMs: Long,
        outputFile: File,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val rangeSec = ((trimEndMs - trimStartMs) / 1000L).toInt().coerceAtLeast(1)
        val durationSec = if (config.useTrimRange) rangeSec else config.previewDurationSec.coerceIn(1, rangeSec)
        onProgress(0.05f)
        prepareAudioTrackFile(
            project = project,
            startOffsetMs = trimStartMs,
            durationSec = durationSec,
            outputFile = outputFile,
            targetBitrateKbps = config.audioBitrateKbps,
            targetSampleRateHz = config.audioSampleRateHz,
            onProgress = { p -> onProgress(0.05f + p.coerceIn(0f, 1f) * 0.92f) },
        )
        if (!outputFile.exists() || outputFile.length() <= 128L) {
            error("Failed to create audio track (.m4a)")
        }
        onProgress(1f)
    }

    private suspend fun prepareAudioTrackFile(
        project: SonoraProject,
        startOffsetMs: Long,
        durationSec: Int,
        outputFile: File,
        targetBitrateKbps: Int = 192,
        targetSampleRateHz: Int = 44100,
        onProgress: (Float) -> Unit = {},
    ) {
        if (outputFile.exists()) outputFile.delete()
        val uriStr = project.audio.audioUri
        val hasDsp = AudioDspProcessor.hasSampleDsp(project.audio)
        if (!uriStr.isNullOrBlank()) {
            // 1. Direct lossless remux ONLY if source is already AAC/M4A and no sample DSP processing is active
            if (!hasDsp) {
                val copied = try {
                    remuxAacToM4a(uriStr, startOffsetMs, durationSec, outputFile, onProgress)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Direct AAC remux skipped", e)
                    false
                }
                if (copied) {
                    onProgress(1f)
                    return
                }
            }

            // 2. Transcode MP3 / OGG / WAV / FLAC (or DSP-processed AAC) -> AAC M4A
            val transcoded = try {
                transcodeAudioToAac(
                    uriStr = uriStr,
                    startOffsetMs = startOffsetMs,
                    durationSec = durationSec,
                    audioSettings = project.audio,
                    outputFile = outputFile,
                    targetBitrateKbps = targetBitrateKbps,
                    hasDsp = hasDsp,
                    onProgress = onProgress,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Audio transcode failed; falling back to synth track", e)
                false
            }
            if (transcoded) {
                onProgress(1f)
                return
            }
        }

        // 3. Fallback: synthesize real ambient studio audio PCM with DSP and encode to AAC M4A
        encodeSynthPcmToAac(
            durationSec = durationSec,
            audioSettings = project.audio,
            targetBitrateKbps = targetBitrateKbps,
            targetSampleRateHz = targetSampleRateHz,
            outputFile = outputFile,
            onProgress = onProgress,
        )
        onProgress(1f)
    }

    private suspend fun remuxAacToM4a(
        uriStr: String,
        startOffsetMs: Long,
        durationSec: Int,
        outputFile: File,
        onProgress: (Float) -> Unit = {},
    ): Boolean {
        val extractor = createMediaExtractor(uriStr) ?: return false
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var outTrack = -1
        var written = 0
        try {
            var aTrack = -1
            var aFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val m = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (m == "audio/mp4a-latm") {
                    aTrack = i
                    aFormat = fmt
                    break
                }
            }
            if (aTrack < 0 || aFormat == null) return false
            extractor.selectTrack(aTrack)
            val startUs = startOffsetMs.coerceAtLeast(0L) * 1000L
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }
            val buf = ByteBuffer.allocateDirect(64 * 1024)
            val info = MediaCodec.BufferInfo()
            val totalUs = durationSec.coerceAtLeast(1) * 1_000_000L
            val maxUs = startUs + totalUs
            var lastPtsUs = -1L
            var lastProgressWall = 0L
            while (true) {
                coroutineContext.ensureActive()
                buf.clear()
                val sz = extractor.readSampleData(buf, 0)
                if (sz < 0) break
                val rawPts = extractor.sampleTime
                if (rawPts > maxUs) break
                if (sz > 0) {
                    if (!muxerStarted) {
                        if (outputFile.exists()) outputFile.delete()
                        val created = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                        outTrack = created.addTrack(aFormat)
                        created.start()
                        muxer = created
                        muxerStarted = true
                    }
                    val extFlags = extractor.sampleFlags
                    val codecFlags = if ((extFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    // Clamp negative encoder priming PTS (e.g. -23ms) instead of aborting!
                    val relPts = (rawPts.coerceAtLeast(0L) - startUs).coerceAtLeast(0L)
                    val pts = if (relPts <= lastPtsUs) lastPtsUs + 1L else relPts
                    buf.position(0)
                    buf.limit(sz)
                    info.set(0, sz, pts, codecFlags)
                    muxer?.writeSampleData(outTrack, buf, info)
                    lastPtsUs = pts
                    written++
                    val now = System.currentTimeMillis()
                    if (now - lastProgressWall >= 140L) {
                        lastProgressWall = now
                        onProgress((pts.toFloat() / totalUs.toFloat()).coerceIn(0f, 0.99f))
                    }
                }
                if (!extractor.advance()) break
            }
            return written > 0
        } finally {
            if (muxerStarted && written > 0) {
                runCatching { muxer?.stop() }.onFailure { Log.w(TAG, "remux muxer.stop failed", it) }
            }
            runCatching { muxer?.release() }
            if (written == 0) runCatching { outputFile.delete() }
            extractor.release()
        }
    }

    private fun createMediaExtractor(uriStr: String): MediaExtractor? {
        return runCatching {
            MediaExtractor().apply {
                if (uriStr == DEFAULT_NIGHT_RADIO_URI) {
                    val afd = context.resources.openRawResourceFd(R.raw.night_radio)
                    try {
                        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    } finally {
                        afd.close()
                    }
                } else {
                    val parsed = Uri.parse(uriStr)
                    if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
                        setDataSource(parsed.path!!)
                    } else {
                        setDataSource(context, parsed, null)
                    }
                }
            }
        }.onFailure {
            Log.w(TAG, "createMediaExtractor failed for $uriStr", it)
        }.getOrNull()
    }

    private fun createSafeAacEncoder(sampleRate: Int, channels: Int, targetBitrateKbps: Int): MediaCodec {
        val sr = sampleRate.coerceIn(8_000, 48_000)
        val ch = channels.coerceIn(1, 2)
        val desired = targetBitrateKbps.coerceIn(64, 320) * 1000
        val maxForRate = when {
            sr < 24_000 -> 96_000
            sr < 32_000 -> if (ch == 2) 160_000 else 128_000
            else -> if (ch == 2) 320_000 else 192_000
        }
        val bitrates = listOf(desired.coerceAtMost(maxForRate), 128_000.coerceAtMost(maxForRate), 96_000.coerceAtMost(maxForRate)).distinct()
        var lastError: Throwable? = null
        for (br in bitrates) {
            for (includeMaxInput in listOf(false, true)) {
                try {
                    val outFormat = MediaFormat.createAudioFormat("audio/mp4a-latm", sr, ch).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, br)
                        if (includeMaxInput) {
                            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, (sr * ch * 2 / 4).coerceIn(16_384, 65_536))
                        }
                    }
                    return MediaCodec.createEncoderByType("audio/mp4a-latm").apply {
                        configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        start()
                    }
                } catch (t: Throwable) {
                    lastError = t
                }
            }
        }
        throw lastError ?: IllegalStateException("Unable to start AAC encoder ($sr Hz, ${ch}ch)")
    }

    private suspend fun transcodeAudioToAac(
        uriStr: String,
        startOffsetMs: Long,
        durationSec: Int,
        audioSettings: AudioSettings,
        outputFile: File,
        targetBitrateKbps: Int = 192,
        hasDsp: Boolean = true,
        onProgress: (Float) -> Unit = {},
    ): Boolean {
        val extractor = createMediaExtractor(uriStr) ?: return false
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var samplesWritten = 0

        try {
            var aTrack = -1
            var inFormat: MediaFormat? = null
            var inMime: String? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val m = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (m.startsWith("audio/")) {
                    aTrack = i
                    inFormat = fmt
                    inMime = m
                    break
                }
            }
            if (aTrack < 0 || inFormat == null || inMime == null) return false

            extractor.selectTrack(aTrack)
            val startUs = startOffsetMs.coerceAtLeast(0L) * 1000L
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }
            var sampleRate = if (inFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8_000, 48_000)
            } else 44_100
            var channels = if (inFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 2
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            decoder = MediaCodec.createDecoderByType(inMime).apply {
                configure(inFormat, null, null, 0)
                start()
            }

            val dspProcessor = AudioDspProcessor(sampleRate, channels).apply {
                updateFromAudioSettings(
                    audio = audioSettings,
                    durationMsOverride = (durationSec * 1000L).coerceAtLeast(1_000L),
                    bypass = !hasDsp,
                )
            }

            if (outputFile.exists()) outputFile.delete()
            var pendingOutFormat: MediaFormat? = null
            var outTrack = -1
            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            val maxUs = startUs + durationSec.coerceAtLeast(1) * 1_000_000L
            var targetTotalFrames = durationSec.coerceAtLeast(1).toLong() * sampleRate.toLong()

            var extractorDone = false
            var decoderEosSent = false
            var decoderDone = false
            var encoderEosSent = false
            var encoderDone = false

            // Bounded sliding PCM buffer prevents unbounded heap growth and decoder/encoder deadlock
            var pcmBuf = ByteArray(128 * 1024)
            var pcmReadPos = 0
            var pcmWritePos = 0
            var floatConvertScratch = ByteArray(0)
            val maxPendingBeforeBackpressure = 64 * 1024

            fun compactPcmIfNeeded(incomingBytes: Int) {
                val pending = pcmWritePos - pcmReadPos
                if (pending == 0) {
                    pcmReadPos = 0
                    pcmWritePos = 0
                } else if (pcmWritePos + incomingBytes > pcmBuf.size) {
                    if (pending + incomingBytes <= pcmBuf.size) {
                        System.arraycopy(pcmBuf, pcmReadPos, pcmBuf, 0, pending)
                        pcmReadPos = 0
                        pcmWritePos = pending
                    } else {
                        val newSize = maxOf(pcmBuf.size * 2, pending + incomingBytes)
                        val grown = ByteArray(newSize)
                        System.arraycopy(pcmBuf, pcmReadPos, grown, 0, pending)
                        pcmBuf = grown
                        pcmReadPos = 0
                        pcmWritePos = pending
                    }
                }
            }

            var encodedFrames = 0L
            var lastEncPtsUs = -1L
            var idleLoops = 0
            var lastProgressWall = System.currentTimeMillis()
            var lastUiProgressWall = 0L
            var lastEncodedFramesCheck = 0L
            var lastSamplesWrittenCheck = 0

            while (!encoderDone && idleLoops < 300) {
                coroutineContext.ensureActive()
                var madeProgress = false
                val pendingPcm = pcmWritePos - pcmReadPos

                // 1. Feed compressed audio packets to decoder (paused if PCM buffer is full or encoder EOS sent)
                if (!extractorDone && !decoderEosSent && !encoderEosSent && pendingPcm < maxPendingBeforeBackpressure) {
                    val inIdx = decoder.dequeueInputBuffer(0L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) {
                            inBuf.clear()
                            runCatching { extractor.readSampleData(inBuf, 0) }.getOrDefault(-1)
                        } else -1
                        val pts = extractor.sampleTime
                        if (sampleSize < 0 || (pts >= 0L && pts > maxUs)) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorDone = true
                            decoderEosSent = true
                        } else if (inBuf != null && sampleSize > 0 && sampleSize <= inBuf.capacity()) {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, pts.coerceAtLeast(0L), 0)
                            if (!extractor.advance()) {
                                extractorDone = true
                            }
                        } else {
                            // Zero-length or oversized packet: release slot and advance safely
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                            if (!extractor.advance()) {
                                extractorDone = true
                            }
                        }
                        madeProgress = true
                    }
                }

                // 2. Drain decoded PCM from decoder (drain up to 4 frames per loop without blocking)
                var decDrained = 0
                while (!decoderDone && !encoderEosSent && decDrained < 4 && (pcmWritePos - pcmReadPos) < maxPendingBeforeBackpressure) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, 0L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val df = decoder.outputFormat
                            if (df.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = df.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8_000, 48_000)
                                targetTotalFrames = durationSec.coerceAtLeast(1).toLong() * sampleRate.toLong()
                            }
                            if (df.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = df.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                            }
                            if (df.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = df.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                            dspProcessor.configure(sampleRate, channels)
                            madeProgress = true
                        }
                        outIdx >= 0 -> {
                            decDrained++
                            val decBuf = decoder.getOutputBuffer(outIdx)
                            val decPtsUs = decInfo.presentationTimeUs
                            val isBeforeTrim = startUs > 0L && decPtsUs in 0L until (startUs - 40_000L)
                            if (decBuf != null && decInfo.size > 0 && !isBeforeTrim) {
                                if (encoder == null) {
                                    encoder = createSafeAacEncoder(sampleRate, channels, targetBitrateKbps)
                                }
                                decBuf.position(decInfo.offset)
                                decBuf.limit(decInfo.offset + decInfo.size)
                                if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                    val floatBuf = decBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                    val count = floatBuf.remaining()
                                    val byteCount = count * 2
                                    if (floatConvertScratch.size < byteCount) {
                                        floatConvertScratch = ByteArray(byteCount)
                                    }
                                    var p = 0
                                    for (i in 0 until count) {
                                        val s = (floatBuf.get(i).coerceIn(-1f, 1f) * 32767f).toInt()
                                        floatConvertScratch[p++] = (s and 0xFF).toByte()
                                        floatConvertScratch[p++] = ((s shr 8) and 0xFF).toByte()
                                    }
                                    compactPcmIfNeeded(byteCount)
                                    System.arraycopy(floatConvertScratch, 0, pcmBuf, pcmWritePos, byteCount)
                                    pcmWritePos += byteCount
                                } else {
                                    compactPcmIfNeeded(decInfo.size)
                                    decBuf.get(pcmBuf, pcmWritePos, decInfo.size)
                                    pcmWritePos += decInfo.size
                                }
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                decoderDone = true
                                if (encoder == null) {
                                    encoder = createSafeAacEncoder(sampleRate, channels, targetBitrateKbps)
                                }
                            }
                            madeProgress = true
                        }
                        else -> break
                    }
                }

                // If extractor finished and we never sent EOS to decoder yet (e.g. advance() returned false), send EOS once!
                if (extractorDone && !decoderEosSent && !decoderDone && !encoderEosSent) {
                    val pendingEosIdx = decoder.dequeueInputBuffer(0L)
                    if (pendingEosIdx >= 0) {
                        decoder.queueInputBuffer(pendingEosIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        decoderEosSent = true
                        madeProgress = true
                    }
                }

                // 3. Feed PCM chunks to AAC encoder and drain all encoded output packets immediately
                val enc = encoder
                if (enc != null) {
                    val bytesPerFrame = 2 * channels
                    var encFeeds = 0
                    while (!encoderEosSent && encFeeds < 6) {
                        val avail = pcmWritePos - pcmReadPos
                        val remainingFrames = (targetTotalFrames - encodedFrames).coerceAtLeast(0L)
                        val shouldSendEos = (decoderDone && avail < bytesPerFrame) || remainingFrames == 0L
                        val minChunk = if (decoderDone || remainingFrames <= 1024L) bytesPerFrame else (1024 * bytesPerFrame)
                        if (!shouldSendEos && avail < minChunk) break

                        val encInIdx = enc.dequeueInputBuffer(0L)
                        if (encInIdx < 0) break
                        val encInBuf = enc.getInputBuffer(encInIdx)
                        if (encInBuf == null) break
                        encInBuf.clear()
                        val ptsUs = (encodedFrames * 1_000_000L) / sampleRate
                        if (shouldSendEos) {
                            enc.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            encoderEosSent = true
                        } else {
                            val maxByTarget = (remainingFrames * bytesPerFrame).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                            val toCopy = minOf(avail, encInBuf.capacity(), maxByTarget).let { it - (it % bytesPerFrame) }
                            if (toCopy > 0) {
                                if (hasDsp) {
                                    dspProcessor.processPcm16Bytes(pcmBuf, pcmReadPos, toCopy, ptsUs / 1000L)
                                }
                                encInBuf.put(pcmBuf, pcmReadPos, toCopy)
                                enc.queueInputBuffer(encInIdx, 0, toCopy, ptsUs, 0)
                                pcmReadPos += toCopy
                                if (pcmReadPos >= pcmWritePos) {
                                    pcmReadPos = 0
                                    pcmWritePos = 0
                                }
                                encodedFrames += (toCopy / bytesPerFrame)
                            } else {
                                enc.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                encoderEosSent = true
                            }
                        }
                        encFeeds++
                        madeProgress = true
                    }

                    // Drain ALL ready encoded AAC packets without blocking (short wait only when flushing EOS)
                    val outWaitUs = if (encoderEosSent) 2_000L else 0L
                    while (true) {
                        val encOutIdx = enc.dequeueOutputBuffer(encInfo, outWaitUs)
                        when {
                            encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                pendingOutFormat = enc.outputFormat
                                madeProgress = true
                            }
                            encOutIdx >= 0 -> {
                                val encOutBuf = enc.getOutputBuffer(encOutIdx)
                                if (encOutBuf != null && encInfo.size > 0 &&
                                    (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                                ) {
                                    if (!muxerStarted) {
                                        val fmt = pendingOutFormat ?: enc.outputFormat
                                        val created = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                                        outTrack = created.addTrack(fmt)
                                        created.start()
                                        muxer = created
                                        muxerStarted = true
                                    }
                                    encOutBuf.position(encInfo.offset)
                                    encOutBuf.limit(infoEnd(encInfo))
                                    val safePts = if (encInfo.presentationTimeUs <= lastEncPtsUs) {
                                        lastEncPtsUs + 1L
                                    } else {
                                        encInfo.presentationTimeUs.coerceAtLeast(0L)
                                    }
                                    val writeInfo = MediaCodec.BufferInfo().apply {
                                        set(encInfo.offset, encInfo.size, safePts, encInfo.flags)
                                    }
                                    muxer?.writeSampleData(outTrack, encOutBuf, writeInfo)
                                    lastEncPtsUs = safePts
                                    samplesWritten++
                                }
                                enc.releaseOutputBuffer(encOutIdx, false)
                                madeProgress = true
                                if (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                    encoderDone = true
                                    break
                                }
                            }
                            else -> break
                        }
                    }
                }

                // 4. Progress updates + stall watchdog so codecs can never hang forever
                val now = System.currentTimeMillis()
                if (now - lastUiProgressWall >= 140L) {
                    lastUiProgressWall = now
                    val frac = if (targetTotalFrames > 0L) {
                        (encodedFrames.toFloat() / targetTotalFrames.toFloat()).coerceIn(0f, 0.99f)
                    } else 0f
                    onProgress(frac)
                }
                if (encodedFrames != lastEncodedFramesCheck || samplesWritten != lastSamplesWrittenCheck) {
                    lastEncodedFramesCheck = encodedFrames
                    lastSamplesWrittenCheck = samplesWritten
                    lastProgressWall = now
                } else if (now - lastProgressWall > 12_000L) {
                    Log.w(TAG, "Audio transcode stalled for 12s (encodedFrames=$encodedFrames, samplesWritten=$samplesWritten); aborting")
                    break
                }

                if (madeProgress) {
                    idleLoops = 0
                } else {
                    idleLoops++
                    // Brief sleep only when truly idle so we don't burn CPU spinning at 100%
                    if (idleLoops > 2) delay(2L)
                }
            }
            return muxerStarted && samplesWritten > 0 && outputFile.exists() && outputFile.length() > 128L
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted && samplesWritten > 0) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            if (samplesWritten == 0) runCatching { outputFile.delete() }
            runCatching { extractor.release() }
        }
    }

    private suspend fun encodeSynthPcmToAac(
        durationSec: Int,
        audioSettings: AudioSettings,
        targetBitrateKbps: Int,
        targetSampleRateHz: Int,
        outputFile: File,
        onProgress: (Float) -> Unit = {},
    ) {
        val sampleRate = targetSampleRateHz.coerceIn(22_050, 48_000)
        val channels = 1
        val hasDsp = AudioDspProcessor.hasSampleDsp(audioSettings)
        val dspProcessor = AudioDspProcessor(sampleRate, channels).apply {
            updateFromAudioSettings(
                audio = audioSettings,
                durationMsOverride = (durationSec * 1000L).coerceAtLeast(1_000L),
                bypass = !hasDsp,
            )
        }
        val floatChunk = FloatArray(1024)
        val codec = createSafeAacEncoder(sampleRate, channels, targetBitrateKbps.coerceIn(64, 192))
        if (outputFile.exists()) outputFile.delete()
        var muxer: MediaMuxer? = null
        var pendingOutFormat: MediaFormat? = null
        var trackIdx = -1
        var muxerStarted = false
        var samplesWritten = 0
        var lastPtsUs = -1L
        val info = MediaCodec.BufferInfo()
        val totalSamples = durationSec.coerceAtLeast(1) * sampleRate
        val chunkSamples = 1024
        var samplePos = 0
        var lastUiProgressWall = 0L

        val bpm = 92.0
        val beatDur = 60.0 / bpm
        val roots = doubleArrayOf(110.0, 87.31, 130.81, 98.0)

        try {
            var inputDone = false
            var outputDone = false
            var idleRetries = 0
            while (!outputDone && idleRetries < 250) {
                coroutineContext.ensureActive()
                var madeProgress = false

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(0L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        val remaining = totalSamples - samplePos
                        if (remaining <= 0) {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                (samplePos.toLong() * 1_000_000L) / sampleRate,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            val maxByCap = (inBuf.capacity() / 2).coerceAtLeast(1)
                            val count = minOf(chunkSamples, remaining, maxByCap)
                            for (i in 0 until count) {
                                val t = (samplePos + i).toDouble() / sampleRate
                                val barIdx = ((t / (beatDur * 4.0)).toInt()) % 4
                                val root = roots[barIdx]
                                val beatPos = (t % beatDur) / beatDur
                                val kick = sin(2.0 * PI * (48.0 + 70.0 * exp(-beatPos * 18.0)) * t) * exp(-beatPos * 10.0) * 0.52
                                val pad = sin(2.0 * PI * root * t) * 0.18 + sin(2.0 * PI * root * 1.2599 * t) * 0.12 + sin(2.0 * PI * root * 1.4983 * t) * 0.10
                                floatChunk[i] = ((kick + pad) * 0.55).toFloat().coerceIn(-1f, 1f)
                            }
                            if (hasDsp) {
                                val startMs = (samplePos.toLong() * 1000L) / sampleRate
                                dspProcessor.processInterleavedFloat(floatChunk, count, startMs)
                            }
                            for (i in 0 until count) {
                                val pcm = (floatChunk[i].coerceIn(-1f, 1f) * 32767f).toInt().coerceIn(-32767, 32767).toShort()
                                inBuf.putShort(pcm)
                            }
                            codec.queueInputBuffer(inIdx, 0, count * 2, (samplePos.toLong() * 1_000_000L) / sampleRate, 0)
                            samplePos += count
                        }
                        madeProgress = true
                    }
                }

                // Drain ALL ready encoded packets immediately instead of blocking 10ms per frame
                val outWaitUs = if (inputDone) 4_000L else 0L
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(info, outWaitUs)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            pendingOutFormat = codec.outputFormat
                            madeProgress = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)) {
                                if (!muxerStarted) {
                                    val fmt = pendingOutFormat ?: codec.outputFormat
                                    val created = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                                    trackIdx = created.addTrack(fmt)
                                    created.start()
                                    muxer = created
                                    muxerStarted = true
                                }
                                outBuf.position(info.offset)
                                outBuf.limit(infoEnd(info))
                                val safePts = if (info.presentationTimeUs <= lastPtsUs) lastPtsUs + 1L else info.presentationTimeUs.coerceAtLeast(0L)
                                val writeInfo = MediaCodec.BufferInfo().apply {
                                    set(info.offset, info.size, safePts, info.flags)
                                }
                                muxer?.writeSampleData(trackIdx, outBuf, writeInfo)
                                lastPtsUs = safePts
                                samplesWritten++
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            madeProgress = true
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                                break
                            }
                        }
                        else -> break
                    }
                }

                val now = System.currentTimeMillis()
                if (now - lastUiProgressWall >= 140L) {
                    lastUiProgressWall = now
                    onProgress((samplePos.toFloat() / totalSamples.coerceAtLeast(1).toFloat()).coerceIn(0f, 0.99f))
                }

                if (madeProgress) {
                    idleRetries = 0
                } else {
                    idleRetries++
                    if (idleRetries > 2) delay(2L)
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted && samplesWritten > 0) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            if (samplesWritten == 0) runCatching { outputFile.delete() }
        }
    }

    /** Writes ARGB pixels directly into a MediaCodec YUV_420_888 Input Image, respecting plane strides. */
    private fun writeArgbToInputImage(argb: IntArray, width: Int, height: Int, image: Image) {
        val planes = image.planes
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        val yLimit = yBuf.limit()
        val uLimit = uBuf.limit()
        val vLimit = vBuf.limit()

        var yRowBase = 0
        var uRowBase = 0
        var vRowBase = 0
        var rowOffset = 0

        for (j in 0 until height step 2) {
            val nextRowOffset = rowOffset + width
            val nextYRowBase = yRowBase + yRowStride
            var yCol = yRowBase
            var yColNext = nextYRowBase
            var uCol = uRowBase
            var vCol = vRowBase
            val hasNextRow = j + 1 < height

            var i = 0
            while (i < width) {
                val p00 = argb[rowOffset + i]
                val r00 = (p00 shr 16) and 0xFF
                val g00 = (p00 shr 8) and 0xFF
                val b00 = p00 and 0xFF
                val y00 = (((66 * r00 + 129 * g00 + 25 * b00 + 128) shr 8) + 16).coerceIn(0, 255)
                if (yCol < yLimit) yBuf.put(yCol, y00.toByte())

                if (uCol < uLimit) {
                    val u = (((-38 * r00 - 74 * g00 + 112 * b00 + 128) shr 8) + 128).coerceIn(0, 255)
                    uBuf.put(uCol, u.toByte())
                }
                if (vCol < vLimit) {
                    val v = (((112 * r00 - 94 * g00 - 18 * b00 + 128) shr 8) + 128).coerceIn(0, 255)
                    vBuf.put(vCol, v.toByte())
                }

                if (i + 1 < width) {
                    val p01 = argb[rowOffset + i + 1]
                    val y01 = (((66 * ((p01 shr 16) and 0xFF) + 129 * ((p01 shr 8) and 0xFF) + 25 * (p01 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)
                    val idx01 = yCol + yPixelStride
                    if (idx01 < yLimit) yBuf.put(idx01, y01.toByte())
                }

                if (hasNextRow) {
                    val p10 = argb[nextRowOffset + i]
                    val y10 = (((66 * ((p10 shr 16) and 0xFF) + 129 * ((p10 shr 8) and 0xFF) + 25 * (p10 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)
                    if (yColNext < yLimit) yBuf.put(yColNext, y10.toByte())

                    if (i + 1 < width) {
                        val p11 = argb[nextRowOffset + i + 1]
                        val y11 = (((66 * ((p11 shr 16) and 0xFF) + 129 * ((p11 shr 8) and 0xFF) + 25 * (p11 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)
                        val idx11 = yColNext + yPixelStride
                        if (idx11 < yLimit) yBuf.put(idx11, y11.toByte())
                    }
                }

                yCol += yPixelStride * 2
                yColNext += yPixelStride * 2
                uCol += uPixelStride
                vCol += vPixelStride
                i += 2
            }

            rowOffset += width * 2
            yRowBase += yRowStride * 2
            uRowBase += uRowStride
            vRowBase += vRowStride
        }
    }

    /** Fallback strided NV12/I420 writer when getInputImage() is unavailable. */
    private suspend fun writeArgbToYuvByteBuffer(
        argb: IntArray,
        width: Int,
        height: Int,
        stride: Int,
        sliceHeight: Int,
        semiPlanar: Boolean,
        dst: ByteBuffer,
        scratch: ByteArray,
    ): Int {
        val cap = dst.capacity()
        val ySize = stride * sliceHeight
        val tightFits = stride == width && sliceHeight == height && cap >= scratch.size
        if (tightFits) {
            rgbToYuv420Parallel(argb, width, height, scratch, semiPlanar = semiPlanar)
            val n = min(scratch.size, cap)
            dst.put(scratch, 0, n)
            return n
        }

        val yPlaneRow = ByteArray(stride)
        val uvPlaneSize = stride * (sliceHeight / 2)
        val totalExpected = min(ySize + uvPlaneSize, cap)
        var uvWritePos = ySize

        for (j in 0 until height) {
            val rowOff = j * width
            for (i in 0 until width) {
                val p = argb[rowOff + i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                yPlaneRow[i] = ((((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
            }
            val dstPos = j * stride
            if (dstPos + stride <= cap) {
                dst.position(dstPos)
                dst.put(yPlaneRow, 0, stride)
            }
        }

        val halfH = height / 2
        val halfW = width / 2
        val uOffset = ySize
        val vOffset = ySize + (stride / 2) * (sliceHeight / 2)
        for (j in 0 until halfH) {
            val rowOff = (j * 2) * width
            for (i in 0 until halfW) {
                val p = argb[rowOff + i * 2]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                if (semiPlanar) {
                    val idx = uvWritePos + j * stride + i * 2
                    if (idx + 1 < cap) {
                        dst.put(idx, u)
                        dst.put(idx + 1, v)
                    }
                } else {
                    val uIdx = uOffset + j * (stride / 2) + i
                    val vIdx = vOffset + j * (stride / 2) + i
                    if (uIdx < cap) dst.put(uIdx, u)
                    if (vIdx < cap) dst.put(vIdx, v)
                }
            }
        }
        return totalExpected
    }

    private suspend fun rgbToYuv420Parallel(
        argb: IntArray,
        width: Int,
        height: Int,
        out: ByteArray,
        semiPlanar: Boolean,
    ) {
        val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val frameSize = width * height
        val pairRows = height / 2
        val chunkPairRows = (pairRows + workers - 1) / workers
        coroutineScope {
            (0 until workers).map { workerIdx ->
                val startPair = workerIdx * chunkPairRows
                val endPair = min(pairRows, startPair + chunkPairRows)
                async(Dispatchers.Default) {
                    for (pair in startPair until endPair) {
                        val j = pair * 2
                        val rowOffset = j * width
                        val nextRowOffset = rowOffset + width
                        val hasNextRow = j + 1 < height
                        var uvIdx = frameSize + pair * width
                        var uIdx = frameSize + pair * (width / 2)
                        var vIdx = frameSize + frameSize / 4 + pair * (width / 2)
                        var i = 0
                        while (i < width) {
                            val p00 = argb[rowOffset + i]
                            val r00 = (p00 shr 16) and 0xFF
                            val g00 = (p00 shr 8) and 0xFF
                            val b00 = p00 and 0xFF
                            out[rowOffset + i] = ((((66 * r00 + 129 * g00 + 25 * b00 + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
                            val u = (((-38 * r00 - 74 * g00 + 112 * b00 + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                            val v = (((112 * r00 - 94 * g00 - 18 * b00 + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                            if (semiPlanar) {
                                out[uvIdx++] = u
                                out[uvIdx++] = v
                            } else {
                                out[uIdx++] = u
                                out[vIdx++] = v
                            }
                            if (i + 1 < width) {
                                val p01 = argb[rowOffset + i + 1]
                                out[rowOffset + i + 1] = ((((66 * ((p01 shr 16) and 0xFF) + 129 * ((p01 shr 8) and 0xFF) + 25 * (p01 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
                            }
                            if (hasNextRow) {
                                val p10 = argb[nextRowOffset + i]
                                out[nextRowOffset + i] = ((((66 * ((p10 shr 16) and 0xFF) + 129 * ((p10 shr 8) and 0xFF) + 25 * (p10 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
                                if (i + 1 < width) {
                                    val p11 = argb[nextRowOffset + i + 1]
                                    out[nextRowOffset + i + 1] = ((((66 * ((p11 shr 16) and 0xFF) + 129 * ((p11 shr 8) and 0xFF) + 25 * (p11 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
                                }
                            }
                            i += 2
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun rgbToYuv420(argb: IntArray, width: Int, height: Int, out: ByteArray, semiPlanar: Boolean) {
        val frameSize = width * height
        var uIdx = frameSize
        var vIdx = frameSize + frameSize / 4
        var uvIdx = frameSize
        var rowOffset = 0

        for (j in 0 until height step 2) {
            val nextRowOffset = rowOffset + width
            val hasNextRow = j + 1 < height
            var i = 0
            while (i < width) {
                val p00 = argb[rowOffset + i]
                val r00 = (p00 shr 16) and 0xFF
                val g00 = (p00 shr 8) and 0xFF
                val b00 = p00 and 0xFF
                out[rowOffset + i] = ((((66 * r00 + 129 * g00 + 25 * b00 + 128) shr 8) + 16).coerceIn(0, 255)).toByte()

                val u = (((-38 * r00 - 74 * g00 + 112 * b00 + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                val v = (((112 * r00 - 94 * g00 - 18 * b00 + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                if (semiPlanar) {
                    out[uvIdx++] = u
                    out[uvIdx++] = v
                } else {
                    out[uIdx++] = u
                    out[vIdx++] = v
                }

                if (i + 1 < width) {
                    val p01 = argb[rowOffset + i + 1]
                    out[rowOffset + i + 1] = ((((66 * ((p01 shr 16) and 0xFF) + 129 * ((p01 shr 8) and 0xFF) + 25 * (p01 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
                }
                if (hasNextRow) {
                    val p10 = argb[nextRowOffset + i]
                    out[nextRowOffset + i] = ((((66 * ((p10 shr 16) and 0xFF) + 129 * ((p10 shr 8) and 0xFF) + 25 * (p10 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
                    if (i + 1 < width) {
                        val p11 = argb[nextRowOffset + i + 1]
                        out[nextRowOffset + i + 1] = ((((66 * ((p11 shr 16) and 0xFF) + 129 * ((p11 shr 8) and 0xFF) + 25 * (p11 and 0xFF) + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
                    }
                }
                i += 2
            }
            rowOffset += width * 2
        }
    }

    private fun computeDimensions(ratio: AspectRatioPreset, shortSide: Int): Pair<Int, Int> {
        val w: Int
        val h: Int
        if (ratio.widthRatio >= ratio.heightRatio) {
            h = shortSide
            w = (shortSide * (ratio.widthRatio / ratio.heightRatio)).toInt()
        } else {
            w = shortSide
            h = (shortSide * (ratio.heightRatio / ratio.widthRatio)).toInt()
        }
        return ((w / 16) * 16).coerceAtLeast(320) to ((h / 16) * 16).coerceAtLeast(320)
    }

    private fun publishMedia(sourceFile: File, fileName: String, format: ExportFormat): PublishedMedia {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            error("Export output file is missing or empty")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val (collection, dirName) = when (format) {
                ExportFormat.VIDEO_MP4 -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES
                ExportFormat.AUDIO_M4A -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MUSIC
                ExportFormat.IMAGE_PNG, ExportFormat.IMAGE_JPG -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$dirName/SonoraStudio")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
            if (uri != null) {
                val published = runCatching {
                    val outStream = resolver.openOutputStream(uri)
                        ?: error("MediaStore returned null output stream")
                    outStream.use { out ->
                        sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                if (published.isSuccess) {
                    sourceFile.delete()
                    return PublishedMedia("$dirName/SonoraStudio/$fileName", uri.toString())
                } else {
                    Log.w(TAG, "MediaStore publish failed; falling back to app storage", published.exceptionOrNull())
                    runCatching { resolver.delete(uri, null, null) }
                }
            }
        }
        val baseDir = when (format) {
            ExportFormat.VIDEO_MP4 -> Environment.DIRECTORY_MOVIES
            ExportFormat.AUDIO_M4A -> Environment.DIRECTORY_MUSIC
            else -> Environment.DIRECTORY_PICTURES
        }
        val rootDir = context.getExternalFilesDir(baseDir) ?: context.filesDir
        val destDir = File(rootDir, "SonoraStudio")
        destDir.mkdirs()
        val dest = File(destDir, fileName)
        sourceFile.copyTo(dest, overwrite = true)
        if (!dest.exists() || dest.length() == 0L) {
            error("Failed to save exported file to storage")
        }
        sourceFile.delete()
        return PublishedMedia(dest.absolutePath, Uri.fromFile(dest).toString())
    }
}
