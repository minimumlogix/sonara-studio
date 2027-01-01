package com.example.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.audio.FftSnapshot
import com.example.audio.WordSyncAligner
import com.example.data.AssetMapper
import com.example.model.AspectRatioPreset
import com.example.model.BackgroundClip
import com.example.model.BackgroundMediaKind
import com.example.model.BackgroundTimelineEvaluator
import com.example.model.BackgroundTransition
import com.example.model.KeyframeEvaluator
import com.example.model.LutPreset
import com.example.model.LyricAnimationStyle
import com.example.model.LyricFontChoice
import com.example.model.ModTarget
import com.example.model.ParticleType
import com.example.model.PreviewQuality
import com.example.model.ProgressBarStyle
import com.example.model.SonoraProject
import com.example.model.StickerKind
import com.example.model.TurntableStyle
import com.example.model.formatTimecode
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.SonoraColors
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

sealed class CanvasSelection {
    data object None : CanvasSelection()
    data object Background : CanvasSelection()
    data object Cover : CanvasSelection()
    data object TrackCard : CanvasSelection()
    data object Lyrics : CanvasSelection()
    data class Spectrum(val layerId: String) : CanvasSelection()
    data class TextOverlay(val id: String) : CanvasSelection()
    data class Sticker(val id: String) : CanvasSelection()
}

private data class ParticleSeed(
    val x: Float,
    val y: Float,
    val speed: Float,
    val size: Float,
    val alpha: Float,
    val phase: Float,
)

@Composable
fun LiveStudioCanvas(
    project: SonoraProject,
    fft: FftSnapshot,
    positionMs: Long,
    timeSec: Float,
    showGrid: Boolean = false,
    showSafeZones: Boolean = false,
    interactive: Boolean = false,
    hapticsEnabled: Boolean = true,
    previewQuality: PreviewQuality = PreviewQuality.FULL,
    isPlaying: Boolean = false,
    selectedElement: CanvasSelection = CanvasSelection.None,
    onSelectElement: (CanvasSelection) -> Unit = {},
    onUpdateProject: ((SonoraProject) -> Unit)? = null,
    onRemoveElement: ((CanvasSelection) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val latestProject by rememberUpdatedState(project)
    val latestOnUpdate by rememberUpdatedState(onUpdateProject)
    val latestHaptics by rememberUpdatedState(hapticsEnabled)

    var canvasPx by remember { mutableStateOf(IntSize(1, 1)) }
    var snapCenterX by remember { mutableStateOf(false) }
    var snapCenterY by remember { mutableStateOf(false) }

    val particles = remember {
        val rng = Random(42)
        List(72) {
            ParticleSeed(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                speed = 0.25f + rng.nextFloat() * 0.95f,
                size = 1.5f + rng.nextFloat() * 5.2f,
                alpha = 0.2f + rng.nextFloat() * 0.65f,
                phase = rng.nextFloat() * 6.28f,
            )
        }
    }

    fun snapOffset(raw: Float, axisX: Boolean): Float {
        val snapped = if (abs(raw) < 0.025f) 0f else raw.coerceIn(-0.46f, 0.46f)
        if (axisX) {
            if (latestHaptics && snapped == 0f && !snapCenterX) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            snapCenterX = snapped == 0f
        } else {
            if (latestHaptics && snapped == 0f && !snapCenterY) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            snapCenterY = snapped == 0f
        }
        return snapped
    }

    fun modValue(target: ModTarget): Float = project.modulations
        .filter { it.target == target }
        .sumOf { (fft.energyFor(it.band) * it.amount).toDouble() }
        .toFloat()

    val beatZoomScale = 1f + (project.fx.beatZoom * 0.08f * fft.sub) + modValue(ModTarget.BG_SCALE) * 0.07f +
        (if (project.fx.kenBurnsEnabled) sin(timeSec * 0.22f) * 0.025f else 0f)
    val shakePower = project.fx.cameraShake * 8f + abs(modValue(ModTarget.SHAKE)) * 14f
    val shakeX = if (shakePower > 0.2f) sin(timeSec * 37f) * fft.beatPulse * shakePower else 0f
    val shakeY = if (shakePower > 0.2f) cos(timeSec * 41f) * fft.beatPulse * shakePower else 0f
    val bloomBoost = modValue(ModTarget.BLOOM).coerceIn(0f, 0.7f) + project.fx.bloom * 0.5f
    val specModScale = modValue(ModTarget.SPECTRUM_SCALE) * 0.22f
    val albumPulse = 1f + modValue(ModTarget.ALBUM_PULSE) * 0.08f + fft.bass * 0.04f

    val bgRes = AssetMapper.drawableResFor(project.media.backgroundAssetId)
    val coverRes = AssetMapper.drawableResFor(project.media.coverAssetId)
    val bgFrame = remember(project.media, positionMs, project.audio.durationMs) {
        BackgroundTimelineEvaluator.evaluate(project.media, positionMs, project.audio.durationMs)
    }
    val coverModel: Any? = project.media.customCoverUri ?: coverRes.takeIf { it != 0 }
    val isInspection = LocalInspectionMode.current

    val kf = remember(project.keyframes, positionMs) {
        KeyframeEvaluator.evaluate(project.keyframes, positionMs)
    }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val outerMin = minOf(maxWidth.value, maxHeight.value).coerceAtLeast(120f)
        val ratio = project.aspectRatio.widthRatio / project.aspectRatio.heightRatio
        Box(
            modifier = Modifier
                .aspectRatio(ratio, matchHeightConstraintsFirst = maxWidth / maxHeight > ratio)
                .onSizeChanged { canvasPx = it }
                .clip(RoundedCornerShape(12.dp))
                .background(SonoraColors.BgCanvas)
                .border(
                    width = if (selectedElement == CanvasSelection.Background) 1.5.dp else 1.dp,
                    color = if (selectedElement == CanvasSelection.Background) SonoraColors.AccentReactive else SonoraColors.BorderHairline,
                    shape = RoundedCornerShape(12.dp),
                )
                .graphicsLayer {
                    translationX = shakeX + kf.offsetX * size.width
                    translationY = shakeY + kf.offsetY * size.height
                    scaleX = kf.scale
                    scaleY = kf.scale
                    rotationZ = kf.rotationDeg
                    alpha = kf.opacity
                }
                .then(
                    if (interactive) {
                        Modifier.pointerInput(Unit) {
                            detectTapGestures {
                                // Toggle background selection when tapping open area
                                val next = if (selectedElement == CanvasSelection.Background || project.media.backgroundHidden) {
                                    CanvasSelection.None
                                } else {
                                    CanvasSelection.Background
                                }
                                onSelectElement(next)
                            }
                        }
                    } else Modifier,
                ),
        ) {
            // 1. Background Layer: Images, Animated GIFs, Videos (muted by default), Slideshow & Loop Transitions
            if (bgFrame != null) {
                val gradeContrast = (project.fx.contrast * project.fx.lutPreset.contrast).coerceIn(0.4f, 2.2f)
                val gradeSat = (project.fx.saturation * project.fx.lutPreset.saturation).coerceIn(0f, 2.5f)
                val gradeBrightness = (project.fx.exposure * 72f).coerceIn(-96f, 96f)
                val bgColorFilter = remember(gradeContrast, gradeSat, gradeBrightness) {
                    if (abs(gradeContrast - 1f) > 0.02f || abs(gradeSat - 1f) > 0.02f || abs(gradeBrightness) > 1f) {
                        val satMatrix = ColorMatrix().apply { setToSaturation(gradeSat) }
                        val t = 128f * (1f - gradeContrast) + gradeBrightness
                        val contrastMatrix = ColorMatrix(
                            floatArrayOf(
                                gradeContrast, 0f, 0f, 0f, t,
                                0f, gradeContrast, 0f, 0f, t,
                                0f, 0f, gradeContrast, 0f, t,
                                0f, 0f, 0f, 1f, 0f,
                            ),
                        )
                        satMatrix.timesAssign(contrastMatrix)
                        ColorFilter.colorMatrix(satMatrix)
                    } else null
                }
                val blurModifier = if ((project.media.backgroundBlur + kf.blurAdd) * previewQuality.blurScale > 0.04f) {
                    Modifier.blur((((project.media.backgroundBlur + kf.blurAdd) * previewQuality.blurScale).coerceAtMost(1.5f) * 26f).dp)
                } else Modifier

                val t = bgFrame.transitionProgress.coerceIn(0f, 1f)
                val hasTrans = bgFrame.nextClip != null && t > 0f && bgFrame.activeTransition != BackgroundTransition.NONE
                val curAlpha = when {
                    !hasTrans -> 1f
                    bgFrame.activeTransition == BackgroundTransition.CROSSFADE -> 1f - t
                    bgFrame.activeTransition == BackgroundTransition.ZOOM_FADE -> 1f - t
                    else -> 1f
                }
                val curZoom = if (hasTrans && bgFrame.activeTransition == BackgroundTransition.ZOOM_FADE) 1f + t * 0.14f else 1f
                val curShiftX = if (hasTrans && bgFrame.activeTransition == BackgroundTransition.SLIDE_LEFT) -t else 0f

                Box(modifier = Modifier.fillMaxSize().then(blurModifier)) {
                    BackgroundClipSurface(
                        clip = bgFrame.currentClip,
                        localMs = bgFrame.currentLocalMs,
                        isPlaying = isPlaying,
                        isInspection = isInspection,
                        fallbackRes = bgRes,
                        colorFilter = bgColorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = (beatZoomScale * curZoom).coerceAtLeast(1.04f)
                                scaleY = (beatZoomScale * curZoom).coerceAtLeast(1.04f)
                                translationX = curShiftX * size.width
                                alpha = curAlpha
                            },
                    )
                    if (hasTrans && bgFrame.nextClip != null) {
                        val nextAlpha = when (bgFrame.activeTransition) {
                            BackgroundTransition.CROSSFADE, BackgroundTransition.ZOOM_FADE -> t
                            else -> 1f
                        }
                        val nextZoom = if (bgFrame.activeTransition == BackgroundTransition.ZOOM_FADE) 1.12f - t * 0.12f else 1f
                        val nextShiftX = if (bgFrame.activeTransition == BackgroundTransition.SLIDE_LEFT) 1f - t else 0f
                        BackgroundClipSurface(
                            clip = bgFrame.nextClip,
                            localMs = bgFrame.nextLocalMs,
                            isPlaying = isPlaying,
                            isInspection = isInspection,
                            fallbackRes = bgRes,
                            colorFilter = bgColorFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = (beatZoomScale * nextZoom).coerceAtLeast(1.04f)
                                    scaleY = (beatZoomScale * nextZoom).coerceAtLeast(1.04f)
                                    translationX = nextShiftX * size.width
                                    alpha = nextAlpha
                                },
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (project.media.backgroundHidden) {
                                Brush.linearGradient(listOf(Color(0xFF0A0B0E), Color(0xFF090A0C)))
                            } else {
                                Brush.radialGradient(listOf(Color(0xFF1B1930), SonoraColors.BgCanvas))
                            },
                        ),
                )
            }

            // Dim & Color Grade LUT Overlay
            val lutColor = if (project.fx.lutPreset != LutPreset.NONE) Color(project.fx.lutPreset.tintHex) else Color.Transparent
            val tempColor = when {
                project.fx.temperature > 0.05f -> Color(0xFFFFA94D).copy(alpha = project.fx.temperature * 0.16f)
                project.fx.temperature < -0.05f -> Color(0xFF4DABF7).copy(alpha = -project.fx.temperature * 0.16f)
                else -> Color.Transparent
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = project.media.backgroundDim.coerceIn(0f, 0.85f)))
                    .background(lutColor)
                    .background(tempColor),
            )

            // Ambient Center Glow
            if (project.media.ambientGlowEnabled) {
                val firstLayer = project.spectrumLayers.firstOrNull()
                val glowA = firstLayer?.let { Color(it.startColorHex) } ?: SonoraColors.AccentPrimary
                val glowB = firstLayer?.let { Color(it.endColorHex) } ?: SonoraColors.AccentReactive
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pulseR = min(size.width, size.height) * (0.42f + fft.bass * 0.14f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(glowA.copy(alpha = 0.22f * bloomBoost.coerceAtMost(1f)), Color.Transparent),
                            center = center,
                            radius = pulseR,
                        ),
                        radius = pulseR,
                        center = center,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(glowB.copy(alpha = 0.14f * bloomBoost.coerceAtMost(1f)), Color.Transparent),
                            center = Offset(size.width * 0.65f, size.height * 0.45f),
                            radius = pulseR * 0.8f,
                        ),
                        radius = pulseR * 0.8f,
                        center = Offset(size.width * 0.65f, size.height * 0.45f),
                    )
                }
            }

            // 2. Stacked Audio Spectrum Visualizer Layers
            Canvas(modifier = Modifier.fillMaxSize()) {
                project.spectrumLayers.forEach { layer ->
                    drawSpectrumLayer(
                        layer = layer,
                        fft = fft,
                        timeSec = timeSec,
                        bloomBoost = bloomBoost,
                        modScale = specModScale,
                    )
                }
            }

            // Interactive hit-boxes for each visible Spectrum Layer
            if (interactive) {
                project.spectrumLayers.filter { it.visible && !it.locked }.forEach { layer ->
                    val isSel = selectedElement is CanvasSelection.Spectrum && selectedElement.layerId == layer.id
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset {
                                IntOffset(
                                    (layer.offsetX * canvasPx.width).roundToInt(),
                                    (layer.offsetY * canvasPx.height).roundToInt(),
                                )
                            }
                            .size((outerMin * 0.44f * layer.scale.coerceIn(0.6f, 1.4f)).dp)
                            .then(
                                if (isSel) {
                                    Modifier.border(1.2.dp, SonoraColors.AccentReactive, RoundedCornerShape(10.dp))
                                } else Modifier,
                            )
                            .pointerInput(layer.id) {
                                detectTapGestures {
                                    onSelectElement(CanvasSelection.Spectrum(layer.id))
                                }
                            }
                            .pointerInput(layer.id) {
                                detectDragGestures(
                                    onDragStart = { onSelectElement(CanvasSelection.Spectrum(layer.id)) },
                                    onDragEnd = { snapCenterX = false; snapCenterY = false },
                                    onDragCancel = { snapCenterX = false; snapCenterY = false },
                                ) { change, drag ->
                                    change.consume()
                                    val p = latestProject
                                    val wPx = canvasPx.width.coerceAtLeast(1).toFloat()
                                    val hPx = canvasPx.height.coerceAtLeast(1).toFloat()
                                    val updated = p.spectrumLayers.map {
                                        if (it.id == layer.id) {
                                            it.copy(
                                                offsetX = snapOffset(it.offsetX + drag.x / wPx, axisX = true),
                                                offsetY = snapOffset(it.offsetY + drag.y / hPx, axisX = false),
                                            )
                                        } else it
                                    }
                                    latestOnUpdate?.invoke(p.copy(spectrumLayers = updated))
                                }
                            },
                    )
                }
            }

            // 3. GPU-style Atmosphere Particle System (scaled by PreviewQuality)
            if (project.fx.particleType != ParticleType.NONE && project.fx.particleDensity > 0.02f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawAtmosphereParticles(
                        type = project.fx.particleType,
                        seeds = particles,
                        density = (project.fx.particleDensity * previewQuality.particleFactor).coerceIn(0f, 1f),
                        speed = project.fx.particleSpeed * (1f + abs(modValue(ModTarget.PARTICLE_SPEED)) * 0.8f),
                        wind = project.fx.particleWind,
                        timeSec = timeSec,
                        beatPulse = fft.high,
                    )
                }
            }

            // 4. Vinyl Turntable / Cassette Widget OR Rounded Album Cover Art (All Movable & Removable!)
            val coverSizeDp = (outerMin * 0.30f * project.media.coverScale).dp
            val isCoverSelected = selectedElement == CanvasSelection.Cover

            if (project.widgets.turntableStyle == TurntableStyle.VINYL) {
                VinylTurntableWidget(
                    coverModel = coverModel,
                    coverRes = coverRes,
                    timeSec = timeSec,
                    isInspection = isInspection,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                (project.widgets.turntableOffsetX * canvasPx.width).roundToInt(),
                                (project.widgets.turntableOffsetY * canvasPx.height).roundToInt(),
                            )
                        }
                        .size(coverSizeDp * 1.18f)
                        .graphicsLayer {
                            scaleX = albumPulse
                            scaleY = albumPulse
                        }
                        .then(
                            if (isCoverSelected) Modifier.border(1.5.dp, SonoraColors.AccentReactive, CircleShape) else Modifier,
                        )
                        .then(
                            if (interactive) {
                                Modifier
                                    .pointerInput("vinyl_tap") { detectTapGestures { onSelectElement(CanvasSelection.Cover) } }
                                    .pointerInput("vinyl_drag") {
                                        detectDragGestures(
                                            onDragStart = { onSelectElement(CanvasSelection.Cover) },
                                            onDragEnd = { snapCenterX = false; snapCenterY = false },
                                        ) { change, drag ->
                                            change.consume()
                                            val p = latestProject
                                            val wPx = canvasPx.width.coerceAtLeast(1).toFloat()
                                            val hPx = canvasPx.height.coerceAtLeast(1).toFloat()
                                            latestOnUpdate?.invoke(
                                                p.copy(
                                                    widgets = p.widgets.copy(
                                                        turntableOffsetX = snapOffset(p.widgets.turntableOffsetX + drag.x / wPx, true),
                                                        turntableOffsetY = snapOffset(p.widgets.turntableOffsetY + drag.y / hPx, false),
                                                    ),
                                                ),
                                            )
                                        }
                                    }
                            } else Modifier,
                        ),
                )
            } else if (project.widgets.turntableStyle == TurntableStyle.CASSETTE) {
                CassetteReelWidget(
                    title = project.widgets.trackTitle,
                    coverModel = coverModel,
                    coverRes = coverRes,
                    isInspection = isInspection,
                    timeSec = timeSec,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                (project.widgets.turntableOffsetX * canvasPx.width).roundToInt(),
                                (project.widgets.turntableOffsetY * canvasPx.height).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            scaleX = albumPulse
                            scaleY = albumPulse
                        }
                        .then(
                            if (isCoverSelected) Modifier.border(1.5.dp, SonoraColors.AccentReactive, RoundedCornerShape(10.dp)) else Modifier,
                        )
                        .then(
                            if (interactive) {
                                Modifier
                                    .pointerInput("cass_tap") { detectTapGestures { onSelectElement(CanvasSelection.Cover) } }
                                    .pointerInput("cass_drag") {
                                        detectDragGestures(
                                            onDragStart = { onSelectElement(CanvasSelection.Cover) },
                                            onDragEnd = { snapCenterX = false; snapCenterY = false },
                                        ) { change, drag ->
                                            change.consume()
                                            val p = latestProject
                                            val wPx = canvasPx.width.coerceAtLeast(1).toFloat()
                                            val hPx = canvasPx.height.coerceAtLeast(1).toFloat()
                                            latestOnUpdate?.invoke(
                                                p.copy(
                                                    widgets = p.widgets.copy(
                                                        turntableOffsetX = snapOffset(p.widgets.turntableOffsetX + drag.x / wPx, true),
                                                        turntableOffsetY = snapOffset(p.widgets.turntableOffsetY + drag.y / hPx, false),
                                                    ),
                                                ),
                                            )
                                        }
                                    }
                            } else Modifier,
                        ),
                )
            } else if (project.media.showCoverFrame && coverModel != null) {
                val previewPainter = if (isInspection && coverRes != 0) painterResource(coverRes) else null
                val shape = RoundedCornerShape(project.media.coverCornerRadius.dp)
                AsyncImage(
                    model = coverModel,
                    contentDescription = "Album artwork frame",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                (project.media.coverOffsetX * canvasPx.width).roundToInt(),
                                (project.media.coverOffsetY * canvasPx.height).roundToInt(),
                            )
                        }
                        .size(coverSizeDp)
                        .graphicsLayer {
                            scaleX = albumPulse
                            scaleY = albumPulse
                            alpha = project.media.coverOpacity
                        }
                        .clip(shape)
                        .border(
                            width = if (isCoverSelected) 1.8.dp else 1.dp,
                            color = if (isCoverSelected) SonoraColors.AccentReactive else Color.White.copy(alpha = 0.22f),
                            shape = shape,
                        )
                        .then(
                            if (interactive) {
                                Modifier
                                    .pointerInput("cover_tap") { detectTapGestures { onSelectElement(CanvasSelection.Cover) } }
                                    .pointerInput("cover_drag") {
                                        detectDragGestures(
                                            onDragStart = { onSelectElement(CanvasSelection.Cover) },
                                            onDragEnd = { snapCenterX = false; snapCenterY = false },
                                        ) { change, drag ->
                                            change.consume()
                                            val p = latestProject
                                            val wPx = canvasPx.width.coerceAtLeast(1).toFloat()
                                            val hPx = canvasPx.height.coerceAtLeast(1).toFloat()
                                            latestOnUpdate?.invoke(
                                                p.copy(
                                                    media = p.media.copy(
                                                        coverOffsetX = snapOffset(p.media.coverOffsetX + drag.x / wPx, true),
                                                        coverOffsetY = snapOffset(p.media.coverOffsetY + drag.y / hPx, false),
                                                    ),
                                                ),
                                            )
                                        }
                                    }
                            } else Modifier,
                        ),
                )
            }

            // 5. Track Info Card Widget (Now Movable & Removable!)
            if (project.widgets.showTrackCard) {
                val isTrackSel = selectedElement == CanvasSelection.TrackCard
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                (project.widgets.trackCardOffsetX * canvasPx.width).roundToInt(),
                                (project.widgets.trackCardOffsetY * canvasPx.height).roundToInt(),
                            )
                        }
                        .then(
                            if (isTrackSel) {
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.2.dp, SonoraColors.AccentReactive, RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            } else {
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            },
                        )
                        .then(
                            if (interactive) {
                                Modifier
                                    .pointerInput("track_tap") { detectTapGestures { onSelectElement(CanvasSelection.TrackCard) } }
                                    .pointerInput("track_drag") {
                                        detectDragGestures(
                                            onDragStart = { onSelectElement(CanvasSelection.TrackCard) },
                                            onDragEnd = { snapCenterX = false; snapCenterY = false },
                                        ) { change, drag ->
                                            change.consume()
                                            val p = latestProject
                                            val wPx = canvasPx.width.coerceAtLeast(1).toFloat()
                                            val hPx = canvasPx.height.coerceAtLeast(1).toFloat()
                                            latestOnUpdate?.invoke(
                                                p.copy(
                                                    widgets = p.widgets.copy(
                                                        trackCardOffsetX = snapOffset(p.widgets.trackCardOffsetX + drag.x / wPx, true),
                                                        trackCardOffsetY = snapOffset(p.widgets.trackCardOffsetY + drag.y / hPx, false),
                                                    ),
                                                ),
                                            )
                                        }
                                    }
                            } else Modifier,
                        ),
                ) {
                    Text(
                        text = project.widgets.trackTitle.uppercase(),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (project.aspectRatio == AspectRatioPreset.RATIO_9_16) 15.sp else 13.sp,
                        letterSpacing = 2.sp,
                        color = SonoraColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = project.widgets.artistName,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        color = SonoraColors.TextSecondary,
                        maxLines = 1,
                    )
                }
            }

            // 6. Synced Lyrics Overlay (Now Movable & Removable!)
            if (project.lyrics.enabled && project.lyrics.lines.isNotEmpty()) {
                val isLyricSel = selectedElement == CanvasSelection.Lyrics
                SyncedLyricOverlay(
                    project = project,
                    positionMs = positionMs,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                (project.lyrics.offsetX * canvasPx.width).roundToInt(),
                                (project.lyrics.offsetY * canvasPx.height).roundToInt(),
                            )
                        }
                        .padding(horizontal = 16.dp)
                        .then(
                            if (isLyricSel) {
                                Modifier
                                    .border(1.2.dp, SonoraColors.AccentReactive, RoundedCornerShape(8.dp))
                                    .padding(4.dp)
                            } else Modifier,
                        )
                        .then(
                            if (interactive) {
                                Modifier
                                    .pointerInput("lyric_tap") { detectTapGestures { onSelectElement(CanvasSelection.Lyrics) } }
                                    .pointerInput("lyric_drag") {
                                        detectDragGestures(
                                            onDragStart = { onSelectElement(CanvasSelection.Lyrics) },
                                            onDragEnd = { snapCenterX = false; snapCenterY = false },
                                        ) { change, drag ->
                                            change.consume()
                                            val p = latestProject
                                            val wPx = canvasPx.width.coerceAtLeast(1).toFloat()
                                            val hPx = canvasPx.height.coerceAtLeast(1).toFloat()
                                            latestOnUpdate?.invoke(
                                                p.copy(
                                                    lyrics = p.lyrics.copy(
                                                        offsetX = snapOffset(p.lyrics.offsetX + drag.x / wPx, true),
                                                        offsetY = snapOffset(p.lyrics.offsetY + drag.y / hPx, false),
                                                    ),
                                                ),
                                            )
                                        }
                                    }
                            } else Modifier,
                        ),
                )
            }

            // 6b. Custom Text Overlays (Tappable, Draggable, Rotatable)
            project.textOverlays.forEach { overlay ->
                val isSel = selectedElement is CanvasSelection.TextOverlay && selectedElement.id == overlay.id
                val fontFamily = when (overlay.font) {
                    LyricFontChoice.INTER -> InterFontFamily
                    LyricFontChoice.SPACE_GROTESK -> SpaceGroteskFontFamily
                    LyricFontChoice.PLAYFAIR -> PlayfairDisplayFontFamily
                    LyricFontChoice.JETBRAINS_MONO -> JetBrainsMonoFontFamily
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                (overlay.offsetX * canvasPx.width).roundToInt(),
                                (overlay.offsetY * canvasPx.height).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            rotationZ = overlay.rotationDeg
                            alpha = overlay.opacity.coerceIn(0.05f, 1f)
                        }
                        .then(
                            if (overlay.bgPill) {
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(overlay.bgColorHex))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            } else {
                                Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            },
                        )
                        .then(
                            if (isSel) {
                                Modifier
                                    .border(1.3.dp, SonoraColors.AccentReactive, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            } else Modifier,
                        )
                        .then(
                            if (interactive) {
                                Modifier
                                    .pointerInput("txt_tap_${overlay.id}") {
                                        detectTapGestures { onSelectElement(CanvasSelection.TextOverlay(overlay.id)) }
                                    }
                                    .pointerInput("txt_drag_${overlay.id}") {
                                        detectDragGestures(
                                            onDragStart = { onSelectElement(CanvasSelection.TextOverlay(overlay.id)) },
                                            onDragEnd = { snapCenterX = false; snapCenterY = false },
                                            onDragCancel = { snapCenterX = false; snapCenterY = false },
                                        ) { change, drag ->
                                            change.consume()
                                            val p = latestProject
                                            val wPx = canvasPx.width.coerceAtLeast(1).toFloat()
                                            val hPx = canvasPx.height.coerceAtLeast(1).toFloat()
                                            latestOnUpdate?.invoke(
                                                p.copy(
                                                    textOverlays = p.textOverlays.map { item ->
                                                        if (item.id == overlay.id) {
                                                            item.copy(
                                                                offsetX = snapOffset(item.offsetX + drag.x / wPx, true),
                                                                offsetY = snapOffset(item.offsetY + drag.y / hPx, false),
                                                            )
                                                        } else item
                                                    },
                                                ),
                                            )
                                        }
                                    }
                            } else Modifier,
                        ),
                ) {
                    Text(
                        text = overlay.text.ifBlank { "Text" },
                        fontFamily = fontFamily,
                        fontWeight = if (overlay.bold) FontWeight.Bold else FontWeight.Medium,
                        fontSize = (overlay.fontSizeSp * 0.62f).coerceIn(10f, 44f).sp,
                        letterSpacing = (overlay.letterSpacing * 10f).sp,
                        color = Color(overlay.colorHex),
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            shadow = if (overlay.shadow) {
                                Shadow(color = Color.Black.copy(alpha = 0.72f), offset = Offset(0f, 2f), blurRadius = 6f)
                            } else null,
                        ),
                    )
                }
            }

            // 6c. Emoji & Animated GIF / Local Image Stickers (Tappable, Draggable, Rotatable)
            val context = androidx.compose.ui.platform.LocalContext.current
            project.stickers.forEach { sticker ->
                val isSel = selectedElement is CanvasSelection.Sticker && selectedElement.id == sticker.id
                val baseDp = (outerMin * 0.16f * sticker.scale.coerceIn(0.3f, 2.8f)).dp
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                (sticker.offsetX * canvasPx.width).roundToInt(),
                                (sticker.offsetY * canvasPx.height).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            rotationZ = sticker.rotationDeg
                            alpha = sticker.opacity.coerceIn(0.05f, 1f)
                        }
                        .then(
                            if (isSel) {
                                Modifier
                                    .border(1.3.dp, SonoraColors.AccentReactive, RoundedCornerShape(10.dp))
                                    .padding(4.dp)
                            } else Modifier,
                        )
                        .then(
                            if (interactive) {
                                Modifier
                                    .pointerInput("stk_tap_${sticker.id}") {
                                        detectTapGestures { onSelectElement(CanvasSelection.Sticker(sticker.id)) }
                                    }
                                    .pointerInput("stk_drag_${sticker.id}") {
                                        detectDragGestures(
                                            onDragStart = { onSelectElement(CanvasSelection.Sticker(sticker.id)) },
                                            onDragEnd = { snapCenterX = false; snapCenterY = false },
                                            onDragCancel = { snapCenterX = false; snapCenterY = false },
                                        ) { change, drag ->
                                            change.consume()
                                            val p = latestProject
                                            val wPx = canvasPx.width.coerceAtLeast(1).toFloat()
                                            val hPx = canvasPx.height.coerceAtLeast(1).toFloat()
                                            latestOnUpdate?.invoke(
                                                p.copy(
                                                    stickers = p.stickers.map { item ->
                                                        if (item.id == sticker.id) {
                                                            item.copy(
                                                                offsetX = snapOffset(item.offsetX + drag.x / wPx, true),
                                                                offsetY = snapOffset(item.offsetY + drag.y / hPx, false),
                                                            )
                                                        } else item
                                                    },
                                                ),
                                            )
                                        }
                                    }
                            } else Modifier,
                        ),
                ) {
                    if (sticker.kind == StickerKind.EMOJI) {
                        val isWordBadge = sticker.value.length > 2 && sticker.value.all { it.isLetter() }
                        if (isWordBadge) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SonoraColors.AccentPrimary.copy(alpha = 0.88f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = sticker.value,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (12f * sticker.scale.coerceIn(0.4f, 2.5f)).sp,
                                    color = Color.White,
                                )
                            }
                        } else {
                            Text(
                                text = sticker.value,
                                fontSize = (34f * sticker.scale.coerceIn(0.35f, 2.6f)).sp,
                            )
                        }
                    } else {
                        val isGif = sticker.value.lowercase().endsWith(".gif")
                        if (isGif && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                            androidx.compose.ui.viewinterop.AndroidView(
                                factory = { ctx ->
                                    android.widget.ImageView(ctx).apply {
                                        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                                    }
                                },
                                update = { iv ->
                                    val anim = GifFrameHelper.loadAnimatedDrawable(context, sticker.value)
                                    if (anim != null) {
                                        iv.setImageDrawable(anim)
                                    } else {
                                        GifFrameHelper.decodeStaticOrFirstFrame(context, sticker.value)?.let {
                                            iv.setImageBitmap(it)
                                        }
                                    }
                                },
                                modifier = Modifier.size(baseDp),
                            )
                        } else {
                            AsyncImage(
                                model = sticker.value,
                                contentDescription = sticker.label.ifBlank { "Sticker" },
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(baseDp),
                            )
                        }
                    }
                }
            }

            // 7. Playback Progress Bar & Song Timer Widget
            if (project.widgets.progressBarStyle != ProgressBarStyle.NONE || project.widgets.showTimer) {
                val dur = project.audio.durationMs.coerceAtLeast(1000L)
                val progress = (positionMs.toFloat() / dur).coerceIn(0f, 1f)
                val firstLayer = project.spectrumLayers.firstOrNull()
                val barColor = firstLayer?.let { Color(it.endColorHex) } ?: SonoraColors.AccentReactive

                if (project.widgets.progressBarStyle == ProgressBarStyle.CIRCULAR_ARC) {
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(coverSizeDp * 1.48f),
                    ) {
                        drawArc(
                            color = Color.White.copy(alpha = 0.14f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = 3f, cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = barColor,
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            style = Stroke(width = 3.5f, cap = StrokeCap.Round),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    if (project.widgets.progressBarStyle == ProgressBarStyle.THIN_LINE ||
                        project.widgets.progressBarStyle == ProgressBarStyle.PILL
                    ) {
                        val h = if (project.widgets.progressBarStyle == ProgressBarStyle.PILL) 4.dp else 2.dp
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(h)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.18f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .height(h)
                                    .clip(CircleShape)
                                    .background(barColor),
                            )
                        }
                    }
                    if (project.widgets.showTimer) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = formatTimecode(positionMs),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = SonoraColors.TextPrimary.copy(alpha = 0.8f),
                            )
                            Text(
                                text = if (project.widgets.showRemainingTime) {
                                    "-${formatTimecode((dur - positionMs).coerceAtLeast(0L))}"
                                } else {
                                    formatTimecode(dur)
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = SonoraColors.TextSecondary.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }

            // 8. Optics FX Overlay + Snap Guides + Safe Zones
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (project.fx.vignette > 0.02f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = project.fx.vignette * 0.82f)),
                            center = center,
                            radius = size.maxDimension * 0.68f,
                        ),
                    )
                }
                if (project.fx.vhsScanlines > 0.02f) {
                    val alpha = (project.fx.vhsScanlines * 0.25f).coerceAtMost(0.32f)
                    var y = 0f
                    while (y < size.height) {
                        drawLine(Color.Black.copy(alpha = alpha), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
                        y += 5f
                    }
                }
                if (project.fx.filmGrain > 0.03f && previewQuality.grainFactor > 0.05f) {
                    val dots = (project.fx.filmGrain * 180 * previewQuality.grainFactor).toInt()
                    val rng = Random((timeSec * 12f).toInt())
                    for (i in 0 until dots) {
                        drawCircle(
                            color = Color.White.copy(alpha = project.fx.filmGrain * 0.14f),
                            radius = 1.1f,
                            center = Offset(rng.nextFloat() * size.width, rng.nextFloat() * size.height),
                        )
                    }
                }
                if (project.fx.chromaticAberration > 0.08f) {
                    val off = project.fx.chromaticAberration * 5f * (0.4f + fft.beatPulse * 0.8f)
                    drawRect(Color(0xFFFF4D6A).copy(alpha = 0.06f * project.fx.chromaticAberration), Offset(-off, 0f), size, style = Stroke(4f))
                    drawRect(Color(0xFF00E5C3).copy(alpha = 0.06f * project.fx.chromaticAberration), Offset(off, 0f), size, style = Stroke(4f))
                }
                if (showGrid) {
                    val guideColor = Color.White.copy(alpha = 0.18f)
                    drawLine(guideColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1f)
                    drawLine(guideColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1f)
                    drawLine(guideColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1f)
                    drawLine(guideColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1f)
                }
                if (snapCenterX) {
                    drawLine(SonoraColors.AccentReactive, Offset(center.x, 0f), Offset(center.x, size.height), 2f)
                }
                if (snapCenterY) {
                    drawLine(SonoraColors.AccentReactive, Offset(0f, center.y), Offset(size.width, center.y), 2f)
                }
                if (showSafeZones) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    val safeColor = SonoraColors.StatusWarning.copy(alpha = 0.72f)
                    if (project.aspectRatio == AspectRatioPreset.RATIO_9_16) {
                        drawRect(safeColor.copy(alpha = 0.12f), Offset.Zero, Size(size.width, size.height * 0.12f))
                        drawRect(safeColor.copy(alpha = 0.12f), Offset(0f, size.height * 0.78f), Size(size.width, size.height * 0.22f))
                        drawRect(safeColor.copy(alpha = 0.12f), Offset(size.width * 0.82f, size.height * 0.42f), Size(size.width * 0.18f, size.height * 0.36f))
                        drawRect(safeColor, Offset(size.width * 0.06f, size.height * 0.12f), Size(size.width * 0.76f, size.height * 0.66f), style = Stroke(1.5f, pathEffect = dash))
                    } else {
                        drawRect(safeColor, Offset(size.width * 0.08f, size.height * 0.08f), Size(size.width * 0.84f, size.height * 0.84f), style = Stroke(1.5f, pathEffect = dash))
                    }
                }
            }

            if (project.widgets.showWatermark) {
                Text(
                    text = "SONORA STUDIO",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 8.5.sp,
                    letterSpacing = 1.2.sp,
                    color = Color(0x90F0F3F8),
                    style = TextStyle(
                        shadow = Shadow(color = Color.Black.copy(alpha = 0.65f), offset = Offset(0f, 1f), blurRadius = 4f),
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 12.dp),
                )
            }

            // 9. Minimal Selection Transform HUD Bar (Drag label + Center Reset + X Remove button!)
            if (interactive && selectedElement != CanvasSelection.None) {
                val label = when (selectedElement) {
                    CanvasSelection.Background -> "Background"
                    CanvasSelection.Cover -> when (project.widgets.turntableStyle) {
                        TurntableStyle.VINYL -> "Vinyl Disc"
                        TurntableStyle.CASSETTE -> "Cassette"
                        else -> "Cover Art"
                    }
                    CanvasSelection.TrackCard -> "Track Card"
                    CanvasSelection.Lyrics -> "Lyrics"
                    is CanvasSelection.Spectrum ->
                        project.spectrumLayers.firstOrNull { it.id == selectedElement.layerId }?.type?.label ?: "Spectrum"
                    is CanvasSelection.TextOverlay -> "Text"
                    is CanvasSelection.Sticker -> "Sticker"
                    CanvasSelection.None -> ""
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 28.dp)
                        .clip(CircleShape)
                        .background(Color(0xE0121418))
                        .border(1.dp, SonoraColors.AccentReactive, CircleShape)
                        .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                        .testTag("transform_hud_bar"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenWith,
                        contentDescription = null,
                        tint = SonoraColors.AccentReactive,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = SonoraColors.TextPrimary,
                    )
                    if (selectedElement != CanvasSelection.Background) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    val p = latestProject
                                    val reset = when (selectedElement) {
                                        CanvasSelection.Cover -> p.copy(
                                            media = p.media.copy(coverOffsetX = 0f, coverOffsetY = 0f),
                                            widgets = p.widgets.copy(turntableOffsetX = 0f, turntableOffsetY = 0f),
                                        )
                                        CanvasSelection.TrackCard -> p.copy(
                                            widgets = p.widgets.copy(trackCardOffsetX = 0f, trackCardOffsetY = -0.34f),
                                        )
                                        CanvasSelection.Lyrics -> p.copy(
                                            lyrics = p.lyrics.copy(offsetX = 0f, offsetY = 0.30f),
                                        )
                                        is CanvasSelection.Spectrum -> p.copy(
                                            spectrumLayers = p.spectrumLayers.map {
                                                if (it.id == selectedElement.layerId) it.copy(offsetX = 0f, offsetY = 0f) else it
                                            },
                                        )
                                        is CanvasSelection.TextOverlay -> p.copy(
                                            textOverlays = p.textOverlays.map {
                                                if (it.id == selectedElement.id) it.copy(offsetX = 0f, offsetY = -0.14f) else it
                                            },
                                        )
                                        is CanvasSelection.Sticker -> p.copy(
                                            stickers = p.stickers.map {
                                                if (it.id == selectedElement.id) it.copy(offsetX = 0.22f, offsetY = -0.18f) else it
                                            },
                                        )
                                        else -> p
                                    }
                                    latestOnUpdate?.invoke(reset)
                                }
                                .padding(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CenterFocusWeak,
                                contentDescription = "Center element",
                                tint = SonoraColors.TextSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(SonoraColors.StatusError.copy(alpha = 0.18f))
                            .clickable {
                                onRemoveElement?.invoke(selectedElement)
                                onSelectElement(CanvasSelection.None)
                            }
                            .padding(5.dp)
                            .testTag("transform_remove_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove $label",
                            tint = SonoraColors.StatusError,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncedLyricOverlay(
    project: SonoraProject,
    positionMs: Long,
    modifier: Modifier = Modifier,
) {
    val lines = project.lyrics.lines
    val activeIdx = lines.indexOfLast { it.timestampMs <= positionMs }.coerceAtLeast(0)
    val current = lines[activeIdx]
    val nextTime = lines.getOrNull(activeIdx + 1)?.timestampMs ?: project.audio.durationMs
    val lineDur = (nextTime - current.timestampMs).coerceAtLeast(600L)
    val lineProgress = ((positionMs - current.timestampMs).toFloat() / lineDur).coerceIn(0f, 1f)

    val displayText = when (project.lyrics.animation) {
        LyricAnimationStyle.TYPEWRITER -> {
            val count = (current.text.length * (lineProgress * 1.4f).coerceIn(0f, 1f)).toInt().coerceAtLeast(1)
            current.text.take(count)
        }
        else -> current.text
    }

    val fontFamily = when (project.lyrics.font) {
        LyricFontChoice.INTER -> InterFontFamily
        LyricFontChoice.SPACE_GROTESK -> SpaceGroteskFontFamily
        LyricFontChoice.PLAYFAIR -> PlayfairDisplayFontFamily
        LyricFontChoice.JETBRAINS_MONO -> JetBrainsMonoFontFamily
    }

    val animAlpha = when (project.lyrics.animation) {
        LyricAnimationStyle.FADE, LyricAnimationStyle.BLUR_IN ->
            (lineProgress * 5f).coerceIn(0.15f, 1f) * ((1f - lineProgress) * 5f).coerceIn(0.25f, 1f)
        else -> 1f
    }
    val slideY = if (project.lyrics.animation == LyricAnimationStyle.SLIDE) {
        ((1f - (lineProgress * 6f).coerceIn(0f, 1f)) * 12f).dp
    } else 0.dp

    val baseColor = Color(project.lyrics.textColorHex)
    val hlColor = Color(project.lyrics.highlightColorHex)
    val shadowObj = if (project.lyrics.dropShadow) {
        Shadow(color = Color.Black.copy(alpha = 0.85f), offset = Offset(0f, 2f), blurRadius = 8f)
    } else null
    val lyricFontSize = (project.lyrics.fontSizeSp * 0.62f).sp
    val useWordKaraoke = project.lyrics.animation == LyricAnimationStyle.KARAOKE && project.lyrics.wordLevelKaraoke

    Box(
        modifier = modifier
            .offset(y = slideY)
            .alpha(animAlpha)
            .then(
                if (project.lyrics.showPillBackground) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                } else Modifier,
            ),
    ) {
        if (useWordKaraoke) {
            val (timedWords, activeWordIdx) = WordSyncAligner.resolveWordSweep(current, nextTime, positionMs)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                timedWords.forEachIndexed { idx, lw ->
                    when {
                        idx < activeWordIdx -> {
                            Text(
                                text = lw.text,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = lyricFontSize,
                                    letterSpacing = project.lyrics.letterSpacing.sp,
                                    color = hlColor,
                                    shadow = shadowObj,
                                ),
                            )
                        }
                        idx == activeWordIdx -> {
                            val span = (lw.endMs - lw.startMs).coerceAtLeast(80L)
                            val frac = ((positionMs - lw.startMs).toFloat() / span).coerceIn(0f, 1f)
                            val pop = 1f + 0.06f * sin(frac * PI.toFloat())
                            val edgeLow = (frac - 0.08f).coerceIn(0f, 0.99f)
                            val edgeHigh = (frac + 0.08f).coerceIn(edgeLow + 0.01f, 1f)
                            Text(
                                text = lw.text,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = lyricFontSize,
                                    letterSpacing = project.lyrics.letterSpacing.sp,
                                    brush = Brush.horizontalGradient(
                                        colorStops = arrayOf(
                                            0f to hlColor,
                                            edgeLow to hlColor,
                                            edgeHigh to baseColor.copy(alpha = 0.72f),
                                            1f to baseColor.copy(alpha = 0.72f),
                                        ),
                                    ),
                                    shadow = shadowObj,
                                ),
                                modifier = Modifier.graphicsLayer {
                                    scaleX = pop
                                    scaleY = pop
                                },
                            )
                        }
                        else -> {
                            Text(
                                text = lw.text,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = lyricFontSize,
                                    letterSpacing = project.lyrics.letterSpacing.sp,
                                    color = baseColor.copy(alpha = 0.72f),
                                    shadow = shadowObj,
                                ),
                            )
                        }
                    }
                }
            }
        } else {
            val textColor = if (project.lyrics.animation == LyricAnimationStyle.KARAOKE && lineProgress > 0.08f) {
                lerpColor(baseColor, hlColor, (lineProgress * 1.2f).coerceIn(0f, 1f))
            } else baseColor
            Text(
                text = displayText,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = lyricFontSize,
                    letterSpacing = project.lyrics.letterSpacing.sp,
                    color = textColor,
                    textAlign = TextAlign.Center,
                    shadow = shadowObj,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VinylTurntableWidget(
    coverModel: Any?,
    coverRes: Int,
    timeSec: Float,
    isInspection: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = min(size.width, size.height) * 0.46f
            drawCircle(Color(0xFF0A0B0E), r, center)
            for (i in 1..6) {
                drawCircle(
                    color = Color.White.copy(alpha = if (i % 2 == 0) 0.08f else 0.03f),
                    radius = r * (0.48f + i * 0.075f),
                    center = center,
                    style = Stroke(width = 1.2f),
                )
            }
            rotate(degrees = (timeSec * 36f) % 360f, pivot = center) {
                drawArc(
                    color = Color.White.copy(alpha = 0.14f),
                    startAngle = -20f,
                    sweepAngle = 45f,
                    useCenter = false,
                    topLeft = Offset(center.x - r * 0.82f, center.y - r * 0.82f),
                    size = Size(r * 1.64f, r * 1.64f),
                    style = Stroke(width = r * 0.22f),
                )
            }
        }
        if (coverModel != null) {
            val previewPainter = if (isInspection && coverRes != 0) painterResource(coverRes) else null
            AsyncImage(
                model = coverModel,
                contentDescription = "Spinning vinyl center label",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize(0.42f)
                    .graphicsLayer { rotationZ = (timeSec * 42f) % 360f }
                    .clip(CircleShape)
                    .border(2.dp, Color.White.copy(alpha = 0.2f), CircleShape),
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(SonoraColors.BgCanvas)
                .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape),
        )
    }
}

@Composable
private fun BackgroundClipSurface(
    clip: BackgroundClip,
    localMs: Long,
    isPlaying: Boolean,
    isInspection: Boolean,
    fallbackRes: Int,
    colorFilter: ColorFilter?,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val assetId = BackgroundTimelineEvaluator.assetIdFromUri(clip.uri)
    val resolvedRes = assetId?.let { AssetMapper.drawableResFor(it) } ?: 0
    when {
        assetId != null && resolvedRes != 0 -> {
            val previewPainter = if (isInspection) painterResource(resolvedRes) else null
            AsyncImage(
                model = resolvedRes,
                contentDescription = clip.label,
                placeholder = previewPainter,
                error = previewPainter,
                colorFilter = colorFilter,
                contentScale = ContentScale.Crop,
                modifier = modifier,
            )
        }
        assetId != null -> {
            Box(
                modifier = modifier.background(
                    Brush.radialGradient(listOf(Color(0xFF1B1930), SonoraColors.BgCanvas)),
                ),
            )
        }
        clip.kind == BackgroundMediaKind.VIDEO -> {
            VideoBackgroundView(
                uriString = clip.uri,
                targetLocalMs = localMs,
                muted = clip.muted,
                volume = clip.volume,
                isPlaying = isPlaying,
                modifier = modifier,
            )
        }
        clip.kind == BackgroundMediaKind.GIF && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P -> {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    android.widget.ImageView(ctx).apply {
                        scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    }
                },
                update = { iv ->
                    val anim = GifFrameHelper.loadAnimatedDrawable(context, clip.uri)
                    if (anim != null) {
                        iv.setImageDrawable(anim)
                    } else {
                        GifFrameHelper.decodeStaticOrFirstFrame(context, clip.uri, maxDim = 960)?.let {
                            iv.setImageBitmap(it)
                        }
                    }
                },
                modifier = modifier,
            )
        }
        else -> {
            val previewPainter = if (isInspection && fallbackRes != 0) painterResource(fallbackRes) else null
            AsyncImage(
                model = clip.uri,
                contentDescription = clip.label,
                placeholder = previewPainter,
                error = previewPainter,
                colorFilter = colorFilter,
                contentScale = ContentScale.Crop,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun CassetteReelWidget(
    title: String,
    coverModel: Any?,
    coverRes: Int,
    isInspection: Boolean,
    timeSec: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(152.dp)
            .height(96.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xD815181F))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
            .padding(9.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (coverModel != null) {
                    val previewPainter = if (isInspection && coverRes != 0) painterResource(coverRes) else null
                    AsyncImage(
                        model = coverModel,
                        contentDescription = "Cassette album art",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .border(0.6.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(4.dp)),
                    )
                }
                Text(
                    text = title.uppercase(),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 8.sp,
                    color = SonoraColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF0A0B0E)),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(2) {
                    Canvas(
                        modifier = Modifier
                            .size(26.dp)
                            .graphicsLayer { rotationZ = (timeSec * 90f) % 360f },
                    ) {
                        val r = size.minDimension * 0.45f
                        drawCircle(Color.White.copy(alpha = 0.6f), r, center, style = Stroke(width = 2f))
                        for (k in 0 until 6) {
                            val a = k * PI.toFloat() / 3f
                            drawLine(
                                Color.White.copy(alpha = 0.6f),
                                Offset(center.x + cos(a) * r * 0.4f, center.y + sin(a) * r * 0.4f),
                                Offset(center.x + cos(a) * r, center.y + sin(a) * r),
                                strokeWidth = 2f,
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
            )
        }
    }
}

private fun DrawScope.drawAtmosphereParticles(
    type: ParticleType,
    seeds: List<ParticleSeed>,
    density: Float,
    speed: Float,
    wind: Float,
    timeSec: Float,
    beatPulse: Float,
) {
    val active = (seeds.size * density.coerceIn(0f, 1f)).toInt().coerceAtLeast(4)
    val t = timeSec * (0.4f + speed * 1.4f)
    for (i in 0 until active) {
        val s = seeds[i]
        when (type) {
            ParticleType.RAIN -> {
                val x = ((s.x + t * wind * 0.35f) % 1f + 1f) % 1f * size.width
                val y = ((s.y + t * s.speed * 0.85f) % 1f) * size.height
                drawLine(
                    color = Color(0xFFA5D8FF).copy(alpha = s.alpha * 0.48f),
                    start = Offset(x, y),
                    end = Offset(x + wind * 14f, y + 14f + s.size * 3.5f),
                    strokeWidth = 1.4f,
                    cap = StrokeCap.Round,
                )
            }
            ParticleType.SNOW -> {
                val x = ((s.x + sin(t * 0.7f + s.phase) * 0.04f + t * wind * 0.1f) % 1f + 1f) % 1f * size.width
                val y = ((s.y + t * s.speed * 0.22f) % 1f) * size.height
                drawCircle(Color.White.copy(alpha = s.alpha * 0.65f), s.size * 0.9f, Offset(x, y))
            }
            ParticleType.EMBERS -> {
                val x = ((s.x + sin(t * 1.4f + s.phase) * 0.03f) % 1f + 1f) % 1f * size.width
                val y = (((1f - s.y) - t * s.speed * 0.35f) % 1f + 1f) % 1f * size.height
                drawCircle(Color(0xFFFF8833).copy(alpha = s.alpha * (0.7f + beatPulse * 0.3f)), s.size * 0.9f, Offset(x, y))
            }
            ParticleType.BOKEH -> {
                val x = ((s.x + sin(t * 0.2f + s.phase) * 0.05f) % 1f + 1f) % 1f * size.width
                val y = ((s.y + cos(t * 0.16f + s.phase) * 0.05f) % 1f + 1f) % 1f * size.height
                val col = if (i % 2 == 0) SonoraColors.AccentPrimary else SonoraColors.AccentReactive
                drawCircle(col.copy(alpha = s.alpha * 0.18f), s.size * 4.2f, Offset(x, y))
            }
            ParticleType.PETALS -> {
                val x = ((s.x + sin(t * 0.9f + s.phase) * 0.06f + t * wind * 0.15f) % 1f + 1f) % 1f * size.width
                val y = ((s.y + t * s.speed * 0.28f) % 1f) * size.height
                drawRoundRect(
                    color = Color(0xFFFF9DB8).copy(alpha = s.alpha * 0.65f),
                    topLeft = Offset(x, y),
                    size = Size(s.size * 2.2f, s.size * 1.2f),
                    cornerRadius = CornerRadius(4f, 4f),
                )
            }
            ParticleType.SMOKE -> {
                val x = ((s.x + sin(t * 0.3f + s.phase) * 0.06f) % 1f + 1f) % 1f * size.width
                val y = (((1f - s.y) - t * s.speed * 0.12f) % 1f + 1f) % 1f * size.height
                drawCircle(Color.White.copy(alpha = s.alpha * 0.07f), s.size * 9f, Offset(x, y))
            }
            ParticleType.DUST -> {
                val x = ((s.x + sin(t * 0.45f + s.phase) * 0.04f) % 1f + 1f) % 1f * size.width
                val y = ((s.y + cos(t * 0.35f + s.phase) * 0.04f) % 1f + 1f) % 1f * size.height
                drawCircle(Color.White.copy(alpha = s.alpha * 0.55f), s.size * 0.55f, Offset(x, y))
            }
            ParticleType.NONE -> Unit
        }
    }
}
