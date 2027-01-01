package com.example.ui.canvas

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.audio.FftSnapshot
import com.example.model.LayerBlendMode
import com.example.model.SpectrumLayer
import com.example.model.SpectrumType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

fun LayerBlendMode.toComposeBlendMode(): BlendMode = when (this) {
    LayerBlendMode.NORMAL -> BlendMode.SrcOver
    LayerBlendMode.ADD -> BlendMode.Plus
    LayerBlendMode.SCREEN -> BlendMode.Screen
    LayerBlendMode.OVERLAY -> BlendMode.Overlay
    LayerBlendMode.MULTIPLY -> BlendMode.Multiply
}

fun DrawScope.drawSpectrumLayer(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    timeSec: Float,
    bloomBoost: Float,
    modScale: Float,
) {
    if (!layer.visible) return
    val bandEnergy = fft.energyFor(layer.reactiveBand)
    val startColor = Color(layer.startColorHex).copy(alpha = layer.opacity.coerceIn(0f, 1f))
    val endColor = Color(layer.endColorHex).copy(alpha = layer.opacity.coerceIn(0f, 1f))
    val blend = layer.blendMode.toComposeBlendMode()

    val center = Offset(
        x = size.width * (0.5f + layer.offsetX),
        y = size.height * (0.5f + layer.offsetY),
    )
    val dynamicScale = (layer.scale * (1f + bandEnergy * 0.14f * layer.reactivity + modScale)).coerceIn(0.25f, 2.5f)
    val glowAlpha = ((layer.glowIntensity + bloomBoost) * 0.42f * layer.opacity).coerceIn(0f, 0.85f)

    withTransform({
        translate(left = center.x - size.width * 0.5f, top = center.y - size.height * 0.5f)
        rotate(degrees = layer.rotationDeg, pivot = Offset(size.width * 0.5f, size.height * 0.5f))
        scale(scaleX = dynamicScale, scaleY = dynamicScale, pivot = Offset(size.width * 0.5f, size.height * 0.5f))
    }) {
        when (layer.type) {
            SpectrumType.LINEAR_BARS -> drawLinearBars(layer, fft, startColor, endColor, glowAlpha, blend, mirrored = false)
            SpectrumType.MIRRORED_BARS -> drawLinearBars(layer, fft, startColor, endColor, glowAlpha, blend, mirrored = true)
            SpectrumType.CIRCULAR_RING -> drawCircularRing(layer, fft, startColor, endColor, glowAlpha, blend, halo = false)
            SpectrumType.RADIAL_HALO -> drawCircularRing(layer, fft, startColor, endColor, glowAlpha, blend, halo = true)
            SpectrumType.BEZIER_WAVE -> drawBezierWave(layer, fft, startColor, endColor, glowAlpha, blend, timeSec)
            SpectrumType.DOT_MATRIX -> drawDotMatrix(layer, fft, startColor, endColor, glowAlpha, blend)
            SpectrumType.LED_VU -> drawLedVuMeter(layer, fft, startColor, endColor, blend)
            SpectrumType.PARTICLE_ORBITALS -> drawParticleOrbitals(layer, fft, startColor, endColor, glowAlpha, blend, timeSec)
            SpectrumType.OSCILLOSCOPE -> drawOscilloscope(layer, fft, startColor, endColor, glowAlpha, blend)
            SpectrumType.LINE_ART -> drawMinimalLineArt(layer, fft, startColor, endColor, blend, timeSec)
            SpectrumType.FLUID_BLOBS -> drawFluidBlobs(layer, fft, startColor, endColor, glowAlpha, blend, timeSec)
            SpectrumType.WIREFRAME_TERRAIN -> drawWireframeTerrain(layer, fft, startColor, endColor, blend, timeSec)
        }
    }
}

private fun sampleBin(fft: FftSnapshot, index: Int, total: Int, mirror: Boolean): Float {
    val srcIdx = if (mirror) {
        val half = total / 2f
        val d = kotlin.math.abs(index - half) / half.coerceAtLeast(1f)
        (d * (fft.bins.size - 1)).toInt()
    } else {
        (index.toFloat() / total.coerceAtLeast(1) * (fft.bins.size - 1)).toInt()
    }
    return fft.bins[srcIdx.coerceIn(0, fft.bins.lastIndex)]
}

private fun DrawScope.drawLinearBars(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    glowAlpha: Float,
    blend: BlendMode,
    mirrored: Boolean,
) {
    val count = layer.barCount.coerceIn(12, 96)
    val totalW = size.width * 0.84f
    val startX = (size.width - totalW) * 0.5f
    val slotW = totalW / count
    val barW = (slotW * (1f - layer.barSpacing.coerceIn(0.05f, 0.78f))).coerceAtLeast(2f)
    val maxH = size.height * (if (mirrored) 0.24f else 0.34f)
    val baseY = if (mirrored) size.height * 0.5f else size.height * 0.70f
    val brush = Brush.horizontalGradient(listOf(startColor, endColor), startX = startX, endX = startX + totalW)
    val radius = CornerRadius(barW * 0.5f * layer.cornerRadius, barW * 0.5f * layer.cornerRadius)

    for (i in 0 until count) {
        val amp = sampleBin(fft, i, count, layer.mirror) * (0.45f + layer.reactivity * 0.9f)
        val h = (amp * maxH).coerceIn(barW * 0.8f, maxH)
        val x = startX + i * slotW + (slotW - barW) * 0.5f
        val top = if (mirrored) baseY - h else baseY - h
        val rectH = if (mirrored) h * 2f else h

        if (glowAlpha > 0.04f) {
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x - barW * 0.45f, top - 3f),
                size = Size(barW * 1.9f, rectH + 6f),
                cornerRadius = radius,
                alpha = glowAlpha * 0.35f,
                blendMode = blend,
            )
        }
        drawRoundRect(
            brush = brush,
            topLeft = Offset(x, top),
            size = Size(barW, rectH),
            cornerRadius = radius,
            blendMode = blend,
        )
    }
}

private fun DrawScope.drawCircularRing(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    glowAlpha: Float,
    blend: BlendMode,
    halo: Boolean,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val baseRadius = min(size.width, size.height) * (if (halo) 0.30f else 0.23f)
    val count = layer.barCount.coerceIn(24, 96)
    val maxLen = baseRadius * (if (halo) 0.55f else 0.44f)
    val brush = Brush.sweepGradient(
        listOf(startColor, endColor, startColor),
        center = Offset(cx, cy),
    )

    if (glowAlpha > 0.05f) {
        drawCircle(
            brush = Brush.radialGradient(
                listOf(startColor.copy(alpha = glowAlpha * 0.35f), endColor.copy(alpha = glowAlpha * 0.14f), Color.Transparent),
                center = Offset(cx, cy),
                radius = baseRadius * 1.65f,
            ),
            radius = baseRadius * 1.65f,
            center = Offset(cx, cy),
            blendMode = blend,
        )
    }

    drawCircle(
        brush = brush,
        radius = baseRadius,
        center = Offset(cx, cy),
        style = Stroke(width = if (halo) 2.5f else 2f),
        alpha = if (halo) 0.45f else 0.8f,
        blendMode = blend,
    )

    val strokeW = ((2f * PI.toFloat() * baseRadius / count) * (1f - layer.barSpacing * 0.7f)).coerceIn(2f, 16f)
    for (i in 0 until count) {
        val normIdx = if (layer.mirror) {
            if (i < count / 2) i else count - 1 - i
        } else i
        val amp = sampleBin(fft, normIdx, count / 2, false) * (0.4f + layer.reactivity * 0.85f)
        val len = (amp * maxLen).coerceAtLeast(if (halo) 8f else 4f)
        val angle = (i.toFloat() / count) * 2f * PI.toFloat() - PI.toFloat() * 0.5f
        val r0 = if (halo) baseRadius - len * 0.25f else baseRadius + 4f
        val r1 = r0 + len
        val p0 = Offset(cx + cos(angle) * r0, cy + sin(angle) * r0)
        val p1 = Offset(cx + cos(angle) * r1, cy + sin(angle) * r1)

        val t = i.toFloat() / count
        val c = lerpColor(startColor, endColor, kotlin.math.abs(sin(t * PI.toFloat())))
        if (halo) {
            drawLine(
                color = c.copy(alpha = (c.alpha * 0.36f).coerceIn(0.05f, 0.55f)),
                start = p0,
                end = p1,
                strokeWidth = strokeW * 1.85f,
                cap = StrokeCap.Round,
                blendMode = blend,
            )
        } else {
            drawLine(
                color = c,
                start = p0,
                end = p1,
                strokeWidth = strokeW * (0.5f + layer.thickness * 0.65f),
                cap = StrokeCap.Round,
                blendMode = blend,
            )
        }
    }
}

private fun DrawScope.drawBezierWave(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    glowAlpha: Float,
    blend: BlendMode,
    timeSec: Float,
) {
    val w = size.width * 0.92f
    val startX = (size.width - w) * 0.5f
    val midY = size.height * 0.5f
    val maxAmp = size.height * 0.24f
    val pts = 32
    val brush = Brush.horizontalGradient(listOf(startColor, endColor))

    repeat(if (layer.mirror) 2 else 1) { pass ->
        val sign = if (pass == 0) 1f else -1f
        val path = Path()
        val fillPath = Path()
        var prevX = startX
        var prevY = midY
        path.moveTo(startX, midY)
        fillPath.moveTo(startX, midY)

        for (i in 0..pts) {
            val t = i.toFloat() / pts
            val env = sin(t * PI.toFloat())
            val bin = sampleBin(fft, i, pts + 1, layer.mirror)
            val ripple = sin(t * 10f + timeSec * 3.5f + pass * 1.8f) * 0.12f
            val y = midY + sign * (bin * maxAmp + ripple * maxAmp * 0.3f) * env * (0.5f + layer.reactivity * 0.7f)
            val x = startX + t * w
            if (i == 0) {
                path.moveTo(x, y)
                fillPath.lineTo(x, y)
            } else {
                val cx = (prevX + x) * 0.5f
                path.cubicTo(cx, prevY, cx, y, x, y)
                fillPath.cubicTo(cx, prevY, cx, y, x, y)
            }
            prevX = x
            prevY = y
        }
        fillPath.lineTo(startX + w, midY)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(startColor.copy(alpha = 0.26f), Color.Transparent),
                startY = midY - sign * maxAmp,
                endY = midY,
            ),
            blendMode = blend,
        )
        if (glowAlpha > 0.05f) {
            drawPath(
                path = path,
                brush = brush,
                style = Stroke(width = 10f + layer.thickness * 8f, cap = StrokeCap.Round),
                alpha = glowAlpha * 0.35f,
                blendMode = blend,
            )
        }
        drawPath(
            path = path,
            brush = brush,
            style = Stroke(width = 3f + layer.thickness * 4f, cap = StrokeCap.Round),
            blendMode = blend,
        )
    }
}

private fun DrawScope.drawDotMatrix(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    glowAlpha: Float,
    blend: BlendMode,
) {
    val cols = (layer.barCount / 2).coerceIn(16, 36)
    val rows = 12
    val areaW = size.width * 0.80f
    val areaH = size.height * 0.34f
    val startX = (size.width - areaW) * 0.5f
    val startY = size.height * 0.5f - areaH * 0.5f
    val stepX = areaW / cols
    val stepY = areaH / rows
    val r = (min(stepX, stepY) * (0.28f + layer.thickness * 0.16f)).coerceAtLeast(2.5f)

    for (c in 0 until cols) {
        val amp = sampleBin(fft, c, cols, layer.mirror) * (0.5f + layer.reactivity * 0.8f)
        val activeRows = (amp * rows).toInt().coerceIn(1, rows)
        for (row in 0 until rows) {
            val fromBottom = rows - 1 - row
            val lit = fromBottom < activeRows
            val cx = startX + c * stepX + stepX * 0.5f
            val cy = startY + row * stepY + stepY * 0.5f
            val t = c.toFloat() / cols
            val col = lerpColor(startColor, endColor, t)
            if (lit) {
                if (glowAlpha > 0.08f) {
                    drawCircle(col.copy(alpha = glowAlpha * 0.3f), r * 1.9f, Offset(cx, cy), blendMode = blend)
                }
                drawCircle(col, r, Offset(cx, cy), blendMode = blend)
            } else {
                drawCircle(Color.White.copy(alpha = 0.06f), r * 0.55f, Offset(cx, cy))
            }
        }
    }
}

private fun DrawScope.drawLedVuMeter(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    blend: BlendMode,
) {
    val bands = 14
    val segments = 16
    val w = size.width * 0.82f
    val h = size.height * 0.38f
    val startX = (size.width - w) * 0.5f
    val startY = size.height * 0.5f - h * 0.5f
    val colW = w / bands
    val segH = h / segments
    for (b in 0 until bands) {
        val amp = sampleBin(fft, b, bands, layer.mirror) * (0.55f + layer.reactivity * 0.75f)
        val litCount = (amp * segments).toInt().coerceIn(1, segments)
        for (s in 0 until segments) {
            val ratio = s.toFloat() / segments
            val color = when {
                ratio > 0.82f -> Color(0xFFFF4D6A)
                ratio > 0.62f -> Color(0xFFF5A623)
                else -> lerpColor(startColor, endColor, ratio)
            }
            val y = startY + (segments - 1 - s) * segH
            val isLit = s < litCount
            drawRoundRect(
                color = if (isLit) color else Color.White.copy(alpha = 0.05f),
                topLeft = Offset(startX + b * colW + 3f, y + 2f),
                size = Size((colW - 6f).coerceAtLeast(4f), (segH - 4f).coerceAtLeast(2f)),
                cornerRadius = CornerRadius(3f, 3f),
                blendMode = if (isLit) blend else BlendMode.SrcOver,
            )
        }
    }
}

private fun DrawScope.drawParticleOrbitals(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    glowAlpha: Float,
    blend: BlendMode,
    timeSec: Float,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val baseR = min(size.width, size.height) * 0.25f
    val count = layer.barCount.coerceIn(20, 72)

    for (ring in 0 until 2) {
        val dir = if (ring == 0) 1f else -1f
        val rMult = if (ring == 0) 1f else 1.28f
        for (i in 0 until count) {
            val amp = sampleBin(fft, i, count, false)
            val angle = (i.toFloat() / count) * 2f * PI.toFloat() + timeSec * (0.45f + ring * 0.22f) * dir
            val radius = baseR * rMult + amp * baseR * 0.36f * layer.reactivity
            val px = cx + cos(angle) * radius
            val py = cy + sin(angle) * radius
            val orbR = (2.5f + amp * 9f * (0.5f + layer.thickness)).coerceAtLeast(2f)
            val col = lerpColor(startColor, endColor, i.toFloat() / count)
            if (glowAlpha > 0.05f) {
                drawCircle(col.copy(alpha = glowAlpha * 0.35f), orbR * 2.2f, Offset(px, py), blendMode = blend)
            }
            drawCircle(col, orbR, Offset(px, py), blendMode = blend)
        }
    }
}

private fun DrawScope.drawOscilloscope(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    glowAlpha: Float,
    blend: BlendMode,
) {
    val w = size.width * 0.88f
    val startX = (size.width - w) * 0.5f
    val midY = size.height * 0.5f
    val maxAmp = size.height * 0.25f * (0.5f + layer.reactivity * 0.7f)
    val path = Path()
    for (i in fft.waveform.indices) {
        val t = i.toFloat() / fft.waveform.lastIndex.coerceAtLeast(1)
        val x = startX + t * w
        val env = sin(t * PI.toFloat())
        val y = midY + fft.waveform[i] * maxAmp * env
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    val brush = Brush.horizontalGradient(listOf(startColor, endColor))
    if (glowAlpha > 0.05f) {
        drawPath(path, brush, style = Stroke(width = 10f, cap = StrokeCap.Round), alpha = glowAlpha * 0.38f, blendMode = blend)
    }
    drawPath(path, brush, style = Stroke(width = 2.8f + layer.thickness * 3f, cap = StrokeCap.Round), blendMode = blend)
}

private fun DrawScope.drawMinimalLineArt(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    blend: BlendMode,
    timeSec: Float,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val baseR = min(size.width, size.height) * 0.24f
    val brush = Brush.linearGradient(listOf(startColor, endColor))

    repeat(5) { idx ->
        val path = Path()
        val steps = 64
        val r = baseR * (0.68f + idx * 0.16f)
        for (i in 0..steps) {
            val angle = (i.toFloat() / steps) * 2f * PI.toFloat()
            val bin = sampleBin(fft, i % steps, steps, true)
            val wobble = sin(angle * (3 + idx) + timeSec * (1.2f + idx * 0.2f)) * (6f + bin * 26f * layer.reactivity)
            val px = cx + cos(angle) * (r + wobble)
            val py = cy + sin(angle) * (r + wobble)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(
            path = path,
            brush = brush,
            style = Stroke(width = 1.6f + layer.thickness * 1.4f),
            alpha = (0.85f - idx * 0.14f).coerceAtLeast(0.2f),
            blendMode = blend,
        )
    }
}

private fun DrawScope.drawFluidBlobs(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    glowAlpha: Float,
    blend: BlendMode,
    timeSec: Float,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val baseR = min(size.width, size.height) * 0.20f
    val blobs = listOf(
        Triple(0f, fft.sub, startColor),
        Triple(2.1f, fft.bass, lerpColor(startColor, endColor, 0.4f)),
        Triple(4.2f, fft.mid, endColor),
    )
    blobs.forEachIndexed { idx, (phase, energy, color) ->
        val ox = cos(timeSec * (0.7f + idx * 0.18f) + phase) * baseR * 0.38f
        val oy = sin(timeSec * (0.9f + idx * 0.15f) + phase) * baseR * 0.24f
        val r = baseR * (0.82f + energy * 0.58f * layer.reactivity)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(color.copy(alpha = (0.58f + glowAlpha * 0.25f).coerceAtMost(0.85f)), Color.Transparent),
                center = Offset(cx + ox, cy + oy),
                radius = r * 1.45f,
            ),
            radius = r * 1.45f,
            center = Offset(cx + ox, cy + oy),
            blendMode = blend,
        )
    }
}

private fun DrawScope.drawWireframeTerrain(
    layer: SpectrumLayer,
    fft: FftSnapshot,
    startColor: Color,
    endColor: Color,
    blend: BlendMode,
    timeSec: Float,
) {
    val rows = 9
    val cols = 22
    val horizonY = size.height * 0.44f
    val bottomY = size.height * 0.94f
    val brush = Brush.horizontalGradient(listOf(startColor, endColor))

    for (r in 0 until rows) {
        val depth = (r + ((timeSec * 0.65f) % 1f)) / rows
        val persp = depth * depth
        val yBase = horizonY + (bottomY - horizonY) * persp
        val spanW = size.width * (0.45f + persp * 0.82f)
        val startX = (size.width - spanW) * 0.5f
        val path = Path()
        for (c in 0..cols) {
            val t = c.toFloat() / cols
            val edgeFactor = kotlin.math.abs(t - 0.5f) * 2f
            val bin = sampleBin(fft, c, cols + 1, true)
            val lift = (bin * 62f * layer.reactivity + edgeFactor * 28f) * (0.35f + persp * 0.75f)
            val x = startX + t * spanW
            val y = yBase - lift
            if (c == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            brush = brush,
            style = Stroke(width = 1.2f + persp * 2.4f),
            alpha = (0.2f + persp * 0.75f).coerceIn(0.15f, 0.95f),
            blendMode = blend,
        )
    }
}

fun lerpColor(a: Color, b: Color, t: Float): Color {
    val k = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * k,
        green = a.green + (b.green - a.green) * k,
        blue = a.blue + (b.blue - a.blue) * k,
        alpha = a.alpha + (b.alpha - a.alpha) * k,
    )
}
