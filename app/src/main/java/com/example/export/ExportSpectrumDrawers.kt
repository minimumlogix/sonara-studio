package com.example.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import com.example.audio.FftSnapshot
import com.example.model.LayerBlendMode
import com.example.model.SpectrumLayer
import com.example.model.SpectrumType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private fun sampleExportBin(fft: FftSnapshot, index: Int, total: Int, mirror: Boolean): Float {
    val srcIdx = if (mirror) {
        val half = total / 2f
        val d = abs(index - half) / half.coerceAtLeast(1f)
        (d * (fft.bins.size - 1)).toInt()
    } else {
        (index.toFloat() / total.coerceAtLeast(1) * (fft.bins.size - 1)).toInt()
    }
    return fft.bins[srcIdx.coerceIn(0, fft.bins.lastIndex)]
}

private fun blendArgb(c1: Int, c2: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    val a = (Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * k).toInt().coerceIn(0, 255)
    val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt().coerceIn(0, 255)
    val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt().coerceIn(0, 255)
    val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt().coerceIn(0, 255)
    return Color.argb(a, r, g, b)
}

private fun withAlpha(c: Int, alphaMul: Float): Int {
    val a = (Color.alpha(c) * alphaMul.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
    return Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))
}

private fun LayerBlendMode.toPorterDuff(): PorterDuff.Mode? = when (this) {
    LayerBlendMode.NORMAL -> null
    LayerBlendMode.ADD -> PorterDuff.Mode.ADD
    LayerBlendMode.SCREEN -> PorterDuff.Mode.SCREEN
    LayerBlendMode.OVERLAY -> PorterDuff.Mode.OVERLAY
    LayerBlendMode.MULTIPLY -> PorterDuff.Mode.MULTIPLY
}

/**
 * Full-parity Android Canvas renderer for all 12 Sonora Studio spectrum visualizers.
 * Matches Compose SpectrumDrawers.kt geometry, band reactivity, mirror symmetry, glow, and blend modes.
 */
fun drawExportSpectrumLayerParity(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    timeSec: Float,
    bloomBoost: Float,
    modScale: Float,
) {
    if (!layer.visible) return
    val bandEnergy = fft.energyFor(layer.reactiveBand)
    val startCol = withAlpha(layer.startColorHex.toInt(), layer.opacity)
    val endCol = withAlpha(layer.endColorHex.toInt(), layer.opacity)
    val cx = fw * (0.5f + layer.offsetX)
    val cy = fh * (0.5f + layer.offsetY)
    val dynamicScale = (layer.scale * (1f + bandEnergy * 0.14f * layer.reactivity + modScale)).coerceIn(0.25f, 2.5f)
    val glowAlpha = ((layer.glowIntensity + bloomBoost) * 0.42f * layer.opacity).coerceIn(0f, 0.85f)
    val pdMode = layer.blendMode.toPorterDuff()
    val xfer = pdMode?.let { PorterDuffXfermode(it) }

    canvas.save()
    canvas.translate(cx - fw * 0.5f, cy - fh * 0.5f)
    canvas.rotate(layer.rotationDeg, fw * 0.5f, fh * 0.5f)
    canvas.scale(dynamicScale, dynamicScale, fw * 0.5f, fh * 0.5f)

    when (layer.type) {
        SpectrumType.LINEAR_BARS -> drawBars(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer, mirrored = false)
        SpectrumType.MIRRORED_BARS -> drawBars(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer, mirrored = true)
        SpectrumType.CIRCULAR_RING -> drawRing(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer, halo = false)
        SpectrumType.RADIAL_HALO -> drawRing(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer, halo = true)
        SpectrumType.BEZIER_WAVE -> drawBezierWave(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer, timeSec)
        SpectrumType.DOT_MATRIX -> drawDotMatrix(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer)
        SpectrumType.LED_VU -> drawLedVu(canvas, layer, fw, fh, fft, startCol, endCol, xfer)
        SpectrumType.PARTICLE_ORBITALS -> drawOrbitals(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer, timeSec)
        SpectrumType.OSCILLOSCOPE -> drawOscilloscope(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer)
        SpectrumType.LINE_ART -> drawMinimalLineArt(canvas, layer, fw, fh, fft, startCol, endCol, xfer, timeSec)
        SpectrumType.FLUID_BLOBS -> drawFluidBlobs(canvas, layer, fw, fh, fft, startCol, endCol, glowAlpha, xfer, timeSec)
        SpectrumType.WIREFRAME_TERRAIN -> drawWireframeTerrain(canvas, layer, fw, fh, fft, startCol, endCol, xfer, timeSec)
    }

    canvas.restore()
}

private fun drawBars(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    glowAlpha: Float,
    xfer: PorterDuffXfermode?,
    mirrored: Boolean,
) {
    val count = layer.barCount.coerceIn(12, 96)
    val totalW = fw * 0.84f
    val startX = (fw - totalW) * 0.5f
    val slotW = totalW / count
    val barW = (slotW * (1f - layer.barSpacing.coerceIn(0.05f, 0.78f))).coerceAtLeast(2f)
    val maxH = fh * (if (mirrored) 0.24f else 0.34f)
    val baseY = if (mirrored) fh * 0.5f else fh * 0.70f
    val rad = barW * 0.5f * layer.cornerRadius

    val grad = LinearGradient(startX, 0f, startX + totalW, 0f, startCol, endCol, Shader.TileMode.CLAMP)
    val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad; xfermode = xfer }
    val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = grad
        alpha = (glowAlpha * 0.35f * 255).toInt().coerceIn(0, 255)
        xfermode = xfer
    }

    for (i in 0 until count) {
        val amp = sampleExportBin(fft, i, count, layer.mirror) * (0.45f + layer.reactivity * 0.9f)
        val h = (amp * maxH).coerceIn(barW * 0.8f, maxH)
        val x = startX + i * slotW + (slotW - barW) * 0.5f
        val top = baseY - h
        val rectH = if (mirrored) h * 2f else h

        if (glowAlpha > 0.04f) {
            canvas.drawRoundRect(RectF(x - barW * 0.45f, top - 3f, x + barW * 1.45f, top + rectH + 3f), rad, rad, glowP)
        }
        canvas.drawRoundRect(RectF(x, top, x + barW, top + rectH), rad, rad, fillP)
    }
}

private fun drawRing(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    glowAlpha: Float,
    xfer: PorterDuffXfermode?,
    halo: Boolean,
) {
    val cx = fw * 0.5f
    val cy = fh * 0.5f
    val baseRadius = min(fw, fh) * (if (halo) 0.30f else 0.23f)
    val count = layer.barCount.coerceIn(24, 96)
    val maxLen = baseRadius * (if (halo) 0.55f else 0.44f)

    if (glowAlpha > 0.05f) {
        val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, baseRadius * 1.65f,
                intArrayOf(withAlpha(startCol, glowAlpha * 0.35f), withAlpha(endCol, glowAlpha * 0.14f), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP,
            )
            xfermode = xfer
        }
        canvas.drawCircle(cx, cy, baseRadius * 1.65f, glowP)
    }

    val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = if (halo) 2.5f else 2f
        shader = SweepGradient(cx, cy, intArrayOf(startCol, endCol, startCol), null)
        alpha = ((if (halo) 0.45f else 0.8f) * 255).toInt()
        xfermode = xfer
    }
    canvas.drawCircle(cx, cy, baseRadius, ringP)

    val strokeW = ((2f * PI.toFloat() * baseRadius / count) * (1f - layer.barSpacing * 0.7f)).coerceIn(2f, 18f)
    val barP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = if (halo) strokeW * 1.85f else strokeW * (0.5f + layer.thickness * 0.65f)
        xfermode = xfer
    }
    for (i in 0 until count) {
        val normIdx = if (layer.mirror) {
            if (i < count / 2) i else count - 1 - i
        } else i
        val amp = sampleExportBin(fft, normIdx, count / 2, false) * (0.4f + layer.reactivity * 0.85f)
        val len = (amp * maxLen).coerceAtLeast(if (halo) 8f else 4f)
        val angle = (i.toFloat() / count) * 2f * PI.toFloat() - PI.toFloat() * 0.5f
        val r0 = if (halo) baseRadius - len * 0.25f else baseRadius + 4f
        val r1 = r0 + len
        val t = i.toFloat() / count
        val col = blendArgb(startCol, endCol, abs(sin(t * PI.toFloat())))
        barP.color = if (halo) withAlpha(col, 0.36f) else col
        canvas.drawLine(
            cx + cos(angle) * r0, cy + sin(angle) * r0,
            cx + cos(angle) * r1, cy + sin(angle) * r1,
            barP,
        )
    }
}

private fun drawBezierWave(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    glowAlpha: Float,
    xfer: PorterDuffXfermode?,
    timeSec: Float,
) {
    val w = fw * 0.92f
    val startX = (fw - w) * 0.5f
    val midY = fh * 0.5f
    val maxAmp = fh * 0.24f
    val pts = 32
    val lineGrad = LinearGradient(startX, 0f, startX + w, 0f, startCol, endCol, Shader.TileMode.CLAMP)

    repeat(if (layer.mirror) 2 else 1) { pass ->
        val sign = if (pass == 0) 1f else -1f
        val path = Path()
        val fillPath = Path()
        var prevX = startX
        var prevY = midY
        fillPath.moveTo(startX, midY)

        for (i in 0..pts) {
            val t = i.toFloat() / pts
            val env = sin(t * PI.toFloat())
            val bin = sampleExportBin(fft, i, pts + 1, layer.mirror)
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

        val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, midY - sign * maxAmp, 0f, midY, withAlpha(startCol, 0.26f), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            xfermode = xfer
        }
        canvas.drawPath(fillPath, fillP)

        if (glowAlpha > 0.05f) {
            val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = 10f + layer.thickness * 8f
                shader = lineGrad
                alpha = (glowAlpha * 0.35f * 255).toInt().coerceIn(0, 255)
                xfermode = xfer
            }
            canvas.drawPath(path, glowP)
        }
        val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 3f + layer.thickness * 4f
            shader = lineGrad
            xfermode = xfer
        }
        canvas.drawPath(path, strokeP)
    }
}

private fun drawDotMatrix(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    glowAlpha: Float,
    xfer: PorterDuffXfermode?,
) {
    val cols = (layer.barCount / 2).coerceIn(16, 36)
    val rows = 12
    val areaW = fw * 0.80f
    val areaH = fh * 0.34f
    val startX = (fw - areaW) * 0.5f
    val startY = fh * 0.5f - areaH * 0.5f
    val stepX = areaW / cols
    val stepY = areaH / rows
    val r = (min(stepX, stepY) * (0.28f + layer.thickness * 0.16f)).coerceAtLeast(2.5f)
    val dimP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(16, 255, 255, 255) }
    val litP = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = xfer }

    for (c in 0 until cols) {
        val amp = sampleExportBin(fft, c, cols, layer.mirror) * (0.5f + layer.reactivity * 0.8f)
        val activeRows = (amp * rows).toInt().coerceIn(1, rows)
        val col = blendArgb(startCol, endCol, c.toFloat() / cols)
        for (row in 0 until rows) {
            val lit = (rows - 1 - row) < activeRows
            val cx = startX + c * stepX + stepX * 0.5f
            val cy = startY + row * stepY + stepY * 0.5f
            if (lit) {
                if (glowAlpha > 0.08f) {
                    litP.color = withAlpha(col, glowAlpha * 0.3f)
                    canvas.drawCircle(cx, cy, r * 1.9f, litP)
                }
                litP.color = col
                canvas.drawCircle(cx, cy, r, litP)
            } else {
                canvas.drawCircle(cx, cy, r * 0.55f, dimP)
            }
        }
    }
}

private fun drawLedVu(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    xfer: PorterDuffXfermode?,
) {
    val bands = 14
    val segments = 16
    val w = fw * 0.82f
    val h = fh * 0.38f
    val startX = (fw - w) * 0.5f
    val startY = fh * 0.5f - h * 0.5f
    val colW = w / bands
    val segH = h / segments
    val litP = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = xfer }
    val offP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(13, 255, 255, 255) }

    for (b in 0 until bands) {
        val amp = sampleExportBin(fft, b, bands, layer.mirror) * (0.55f + layer.reactivity * 0.75f)
        val litCount = (amp * segments).toInt().coerceIn(1, segments)
        for (s in 0 until segments) {
            val ratio = s.toFloat() / segments
            val col = when {
                ratio > 0.82f -> Color.rgb(255, 77, 106)
                ratio > 0.62f -> Color.rgb(245, 166, 35)
                else -> blendArgb(startCol, endCol, ratio)
            }
            val y = startY + (segments - 1 - s) * segH
            val rect = RectF(startX + b * colW + 3f, y + 2f, startX + (b + 1) * colW - 3f, y + segH - 2f)
            if (s < litCount) {
                litP.color = col
                canvas.drawRoundRect(rect, 3f, 3f, litP)
            } else {
                canvas.drawRoundRect(rect, 3f, 3f, offP)
            }
        }
    }
}

private fun drawOrbitals(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    glowAlpha: Float,
    xfer: PorterDuffXfermode?,
    timeSec: Float,
) {
    val cx = fw * 0.5f
    val cy = fh * 0.5f
    val baseR = min(fw, fh) * 0.25f
    val count = layer.barCount.coerceIn(20, 72)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = xfer }

    for (ring in 0 until 2) {
        val dir = if (ring == 0) 1f else -1f
        val rMult = if (ring == 0) 1f else 1.28f
        for (i in 0 until count) {
            val amp = sampleExportBin(fft, i, count, false)
            val angle = (i.toFloat() / count) * 2f * PI.toFloat() + timeSec * (0.45f + ring * 0.22f) * dir
            val radius = baseR * rMult + amp * baseR * 0.36f * layer.reactivity
            val px = cx + cos(angle) * radius
            val py = cy + sin(angle) * radius
            val orbR = (2.5f + amp * 9f * (0.5f + layer.thickness)).coerceAtLeast(2f)
            val col = blendArgb(startCol, endCol, i.toFloat() / count)
            if (glowAlpha > 0.05f) {
                p.color = withAlpha(col, glowAlpha * 0.35f)
                canvas.drawCircle(px, py, orbR * 2.2f, p)
            }
            p.color = col
            canvas.drawCircle(px, py, orbR, p)
        }
    }
}

private fun drawOscilloscope(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    glowAlpha: Float,
    xfer: PorterDuffXfermode?,
) {
    val w = fw * 0.88f
    val startX = (fw - w) * 0.5f
    val midY = fh * 0.5f
    val maxAmp = fh * 0.25f * (0.5f + layer.reactivity * 0.7f)
    val path = Path()
    for (i in fft.waveform.indices) {
        val t = i.toFloat() / fft.waveform.lastIndex.coerceAtLeast(1)
        val x = startX + t * w
        val env = sin(t * PI.toFloat())
        val y = midY + fft.waveform[i] * maxAmp * env
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    val grad = LinearGradient(startX, 0f, startX + w, 0f, startCol, endCol, Shader.TileMode.CLAMP)
    if (glowAlpha > 0.05f) {
        canvas.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = 10f
                shader = grad
                alpha = (glowAlpha * 0.38f * 255).toInt()
                xfermode = xfer
            },
        )
    }
    canvas.drawPath(
        path,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 2.8f + layer.thickness * 3f
            shader = grad
            xfermode = xfer
        },
    )
}

private fun drawMinimalLineArt(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    xfer: PorterDuffXfermode?,
    timeSec: Float,
) {
    val cx = fw * 0.5f
    val cy = fh * 0.5f
    val baseR = min(fw, fh) * 0.24f
    val grad = LinearGradient(0f, 0f, fw, fh, startCol, endCol, Shader.TileMode.CLAMP)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f + layer.thickness * 1.4f
        shader = grad
        xfermode = xfer
    }
    repeat(5) { idx ->
        val path = Path()
        val steps = 64
        val r = baseR * (0.68f + idx * 0.16f)
        for (i in 0..steps) {
            val angle = (i.toFloat() / steps) * 2f * PI.toFloat()
            val bin = sampleExportBin(fft, i % steps, steps, true)
            val wobble = sin(angle * (3 + idx) + timeSec * (1.2f + idx * 0.2f)) * (6f + bin * 26f * layer.reactivity)
            val px = cx + cos(angle) * (r + wobble)
            val py = cy + sin(angle) * (r + wobble)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        p.alpha = ((0.85f - idx * 0.14f).coerceAtLeast(0.2f) * 255).toInt()
        canvas.drawPath(path, p)
    }
}

private fun drawFluidBlobs(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    glowAlpha: Float,
    xfer: PorterDuffXfermode?,
    timeSec: Float,
) {
    val cx = fw * 0.5f
    val cy = fh * 0.5f
    val baseR = min(fw, fh) * 0.20f
    val blobs = listOf(
        Triple(0f, fft.sub, startCol),
        Triple(2.1f, fft.bass, blendArgb(startCol, endCol, 0.4f)),
        Triple(4.2f, fft.mid, endCol),
    )
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = xfer }
    blobs.forEachIndexed { idx, (phase, energy, col) ->
        val ox = cos(timeSec * (0.7f + idx * 0.18f) + phase) * baseR * 0.38f
        val oy = sin(timeSec * (0.9f + idx * 0.15f) + phase) * baseR * 0.24f
        val r = baseR * (0.82f + energy * 0.58f * layer.reactivity)
        p.shader = RadialGradient(
            cx + ox, cy + oy, r * 1.45f,
            withAlpha(col, (0.58f + glowAlpha * 0.25f).coerceAtMost(0.85f)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx + ox, cy + oy, r * 1.45f, p)
    }
}

private fun drawWireframeTerrain(
    canvas: Canvas,
    layer: SpectrumLayer,
    fw: Float,
    fh: Float,
    fft: FftSnapshot,
    startCol: Int,
    endCol: Int,
    xfer: PorterDuffXfermode?,
    timeSec: Float,
) {
    val rows = 9
    val cols = 22
    val horizonY = fh * 0.44f
    val bottomY = fh * 0.94f
    val grad = LinearGradient(0f, 0f, fw, 0f, startCol, endCol, Shader.TileMode.CLAMP)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        shader = grad
        xfermode = xfer
    }

    for (r in 0 until rows) {
        val depth = (r + ((timeSec * 0.65f) % 1f)) / rows
        val persp = depth * depth
        val yBase = horizonY + (bottomY - horizonY) * persp
        val spanW = fw * (0.45f + persp * 0.82f)
        val startX = (fw - spanW) * 0.5f
        val path = Path()
        for (c in 0..cols) {
            val t = c.toFloat() / cols
            val edgeFactor = abs(t - 0.5f) * 2f
            val bin = sampleExportBin(fft, c, cols + 1, true)
            val lift = (bin * fh * 0.16f * layer.reactivity + edgeFactor * fh * 0.06f) * (0.35f + persp * 0.75f)
            val x = startX + t * spanW
            val y = yBase - lift
            if (c == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        p.strokeWidth = 1.2f + persp * 2.4f
        p.alpha = ((0.2f + persp * 0.75f).coerceIn(0.15f, 0.95f) * 255).toInt()
        canvas.drawPath(path, p)
    }
}
