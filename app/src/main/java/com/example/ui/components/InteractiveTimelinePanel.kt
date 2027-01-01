package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Keyframe
import com.example.model.KeyframeEasing
import com.example.model.KeyframeEvaluator
import com.example.model.LyricLine
import com.example.model.SonoraProject
import com.example.model.formatTimecode
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors
import kotlin.math.abs

/**
 * Interactive multi-track studio timeline with:
 * - Zoom toggle (1x / 2x / 4x) with smooth horizontal scrolling
 * - AUDIO lane: draggable In/Out trim handles + dimmed excluded regions + beat-snap haptics
 * - LYRIC lane: tappable/draggable timed lyric blocks + inline quick editor
 * - KEYFR lane: color-coded draggable/selectable keyframe diamonds + keyframe inspector
 */
@Composable
fun InteractiveTimelinePanel(
    project: SonoraProject,
    positionMs: Long,
    isScrubbing: Boolean,
    hapticsEnabled: Boolean,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    onUpdateTrim: (startMs: Long, endMs: Long) -> Unit,
    onUpdateLyric: (id: String, text: String, timestampMs: Long) -> Unit,
    onDeleteLyric: (id: String) -> Unit,
    onAddKeyframe: (property: String, timeMs: Long, value: Float?, easing: KeyframeEasing) -> Keyframe?,
    onUpdateKeyframe: (Keyframe) -> Unit,
    onDeleteKeyframe: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val dur = project.audio.durationMs.coerceAtLeast(1000L)
    val playheadFrac = (positionMs.toFloat() / dur).coerceIn(0f, 1f)
    val trimStartMs = project.audio.trimStartMs.coerceIn(0L, (dur - 1000L).coerceAtLeast(0L))
    val trimEndMs = project.audio.trimEndMs.coerceIn(trimStartMs + 1000L, dur)
    val trimStartFrac = (trimStartMs.toFloat() / dur).coerceIn(0f, 1f)
    val trimEndFrac = (trimEndMs.toFloat() / dur).coerceIn(trimStartFrac, 1f)

    var zoomFactor by remember { mutableIntStateOf(1) }
    var selectedLyricId by remember { mutableStateOf<String?>(null) }
    var selectedKeyframeId by remember { mutableStateOf<String?>(null) }
    var dragTrimLabel by remember { mutableStateOf<String?>(null) }

    val selectedLyric = project.lyrics.lines.firstOrNull { it.id == selectedLyricId }
    val selectedKeyframe = project.keyframes.firstOrNull { it.id == selectedKeyframeId }

    val latestStart by rememberUpdatedState(onScrubStart)
    val latestMove by rememberUpdatedState(onScrubMove)
    val latestEnd by rememberUpdatedState(onScrubEnd)
    val latestTrim by rememberUpdatedState(onUpdateTrim)
    val latestUpdateLyric by rememberUpdatedState(onUpdateLyric)
    val latestUpdateKf by rememberUpdatedState(onUpdateKeyframe)
    val latestBeats by rememberUpdatedState(project.audio.beatMarkersMs)
    val latestHaptics by rememberUpdatedState(hapticsEnabled)

    var dragMs by remember { mutableLongStateOf(positionMs) }
    var activeHandle by remember { mutableStateOf<String?>(null) } // "start" | "end" | "scrub"

    fun snapToBeatIfClose(rawMs: Long): Long {
        val threshold = (dur * 0.015f).toLong().coerceIn(80L, 450L)
        val nearest = latestBeats.minByOrNull { abs(it - rawMs) }
        return if (nearest != null && abs(nearest - rawMs) <= threshold) {
            if (latestHaptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            nearest
        } else rawMs
    }

    val hScroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SonoraColors.BgCanvas)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Timeline Utility Bar: Trim readout, + Keyframe, Zoom 1x/2x/4x
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = dragTrimLabel ?: "TRIM ${formatTimecode(trimStartMs)}–${formatTimecode(trimEndMs)}",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.sp,
                color = if (dragTrimLabel != null) SonoraColors.StatusWarning else SonoraColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SonoraColors.BgElevated)
                        .border(0.5.dp, SonoraColors.AccentReactive.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .clickable {
                            val prop = selectedKeyframe?.property ?: KeyframeEvaluator.PROP_SCALE
                            val added = onAddKeyframe(prop, positionMs, null, selectedKeyframe?.easing ?: KeyframeEasing.EASE_IN_OUT)
                            if (added != null) {
                                selectedKeyframeId = added.id
                                selectedLyricId = null
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("timeline_add_keyframe_btn"),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add keyframe", tint = SonoraColors.AccentReactive, modifier = Modifier.size(12.dp))
                        Text("KF", fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp, color = SonoraColors.AccentReactive)
                    }
                }
                listOf(1, 2, 4).forEach { z ->
                    val active = zoomFactor == z
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) SonoraColors.AccentPrimary.copy(alpha = 0.25f) else SonoraColors.BgSurface)
                            .border(
                                0.5.dp,
                                if (active) SonoraColors.AccentPrimary else SonoraColors.BorderHairline,
                                RoundedCornerShape(6.dp),
                            )
                            .clickable { zoomFactor = z }
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${z}x",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) SonoraColors.TextPrimary else SonoraColors.TextMuted,
                        )
                    }
                }
            }
        }

        // Scrollable zoomed lanes
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val labelWidth = 42.dp
            val viewportW = (maxWidth - labelWidth).coerceAtLeast(180.dp)
            val contentW = viewportW * zoomFactor

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Lane 1: AUDIO Waveform + Beat Markers + Draggable In/Out Trim Handles
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("AUDIO", fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = SonoraColors.TextMuted, modifier = Modifier.width(labelWidth))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(SonoraColors.BgSurface)
                            .border(0.5.dp, SonoraColors.BorderHairline, RoundedCornerShape(6.dp))
                            .horizontalScroll(hScroll),
                    ) {
                        Canvas(
                            modifier = Modifier
                                .width(contentW)
                                .height(32.dp)
                                .pointerInput(dur, trimStartMs, trimEndMs) {
                                    detectTapGestures { offset ->
                                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        latestEnd((frac * dur).toLong())
                                    }
                                }
                                .pointerInput(dur) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { startOffset ->
                                            val w = size.width.coerceAtLeast(1).toFloat()
                                            val sx = trimStartFrac * w
                                            val ex = trimEndFrac * w
                                            val hitPx = 22.dp.toPx()
                                            activeHandle = when {
                                                abs(startOffset.x - sx) <= hitPx -> "start"
                                                abs(startOffset.x - ex) <= hitPx -> "end"
                                                else -> "scrub"
                                            }
                                            if (activeHandle == "scrub") {
                                                dragMs = ((startOffset.x / w).coerceIn(0f, 1f) * dur).toLong()
                                                latestStart(dragMs)
                                            }
                                        },
                                        onDragCancel = {
                                            if (activeHandle == "scrub") latestEnd(dragMs)
                                            activeHandle = null
                                            dragTrimLabel = null
                                        },
                                        onDragEnd = {
                                            if (activeHandle == "scrub") latestEnd(dragMs)
                                            activeHandle = null
                                            dragTrimLabel = null
                                        },
                                        onHorizontalDrag = { change, _ ->
                                            change.consume()
                                            val w = size.width.coerceAtLeast(1).toFloat()
                                            val frac = (change.position.x / w).coerceIn(0f, 1f)
                                            val rawMs = (frac * dur).toLong()
                                            when (activeHandle) {
                                                "start" -> {
                                                    val s = snapToBeatIfClose(rawMs).coerceIn(0L, (trimEndMs - 1000L).coerceAtLeast(0L))
                                                    latestTrim(s, trimEndMs)
                                                    dragTrimLabel = "IN ${formatTimecode(s, showMillis = true)}"
                                                }
                                                "end" -> {
                                                    val e = snapToBeatIfClose(rawMs).coerceIn(trimStartMs + 1000L, dur)
                                                    latestTrim(trimStartMs, e)
                                                    dragTrimLabel = "OUT ${formatTimecode(e, showMillis = true)}"
                                                }
                                                else -> {
                                                    dragMs = rawMs
                                                    latestMove(dragMs)
                                                }
                                            }
                                        },
                                    )
                                },
                        ) {
                            val peaks = project.audio.waveformPeaks
                            val step = size.width / peaks.size.coerceAtLeast(1)
                            val midY = size.height * 0.5f
                            val startX = trimStartFrac * size.width
                            val endX = trimEndFrac * size.width

                            // Waveform peaks
                            peaks.forEachIndexed { idx, p ->
                                val h = (p * size.height * 0.78f).coerceAtLeast(2f)
                                val x = idx * step + step * 0.5f
                                val inTrim = x in startX..endX
                                val col = when {
                                    !inTrim -> Color.White.copy(alpha = 0.12f)
                                    idx.toFloat() / peaks.size <= playheadFrac -> SonoraColors.AccentReactive
                                    else -> Color.White.copy(alpha = 0.34f)
                                }
                                drawLine(col, Offset(x, midY - h * 0.5f), Offset(x, midY + h * 0.5f), (step * 0.55f).coerceAtLeast(2f), cap = StrokeCap.Round)
                            }
                            // Beat markers
                            project.audio.beatMarkersMs.take(60).forEach { bMs ->
                                val bx = (bMs.toFloat() / dur).coerceIn(0f, 1f) * size.width
                                drawCircle(SonoraColors.StatusWarning.copy(alpha = 0.72f), 2f, Offset(bx, 4f))
                            }
                            // Dim excluded trim regions
                            if (startX > 1f) {
                                drawRect(Color.Black.copy(alpha = 0.48f), Offset.Zero, Size(startX, size.height))
                            }
                            if (endX < size.width - 1f) {
                                drawRect(Color.Black.copy(alpha = 0.48f), Offset(endX, 0f), Size(size.width - endX, size.height))
                            }
                            // Amber Trim In / Out Handles
                            val handleW = 5.dp.toPx()
                            drawRoundRect(SonoraColors.StatusWarning, Offset(startX - handleW * 0.3f, 0f), Size(handleW, size.height), CornerRadius(3f, 3f))
                            drawRoundRect(SonoraColors.StatusWarning, Offset(endX - handleW * 0.7f, 0f), Size(handleW, size.height), CornerRadius(3f, 3f))
                            // Playhead
                            drawLine(
                                color = if (isScrubbing) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
                                start = Offset(playheadFrac * size.width, 0f),
                                end = Offset(playheadFrac * size.width, size.height),
                                strokeWidth = if (isScrubbing) 3f else 2f,
                            )
                        }
                    }
                }

                // Lane 2: Interactive LYRIC blocks (Tap to edit & seek, Drag to retime)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("LYRIC", fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = SonoraColors.TextMuted, modifier = Modifier.width(labelWidth))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(SonoraColors.BgSurface)
                            .border(0.5.dp, SonoraColors.BorderHairline, RoundedCornerShape(6.dp))
                            .horizontalScroll(hScroll),
                    ) {
                        var draggingLyricId by remember { mutableStateOf<String?>(null) }
                        Canvas(
                            modifier = Modifier
                                .width(contentW)
                                .height(28.dp)
                                .pointerInput(project.lyrics.lines, dur) {
                                    detectTapGestures { offset ->
                                        val w = size.width.coerceAtLeast(1).toFloat()
                                        val tapMs = ((offset.x / w).coerceIn(0f, 1f) * dur).toLong()
                                        val sorted = project.lyrics.lines.sortedBy { it.timestampMs }
                                        val hit = sorted.findLast { it.timestampMs <= tapMs }
                                        if (hit != null) {
                                            selectedLyricId = if (selectedLyricId == hit.id) null else hit.id
                                            selectedKeyframeId = null
                                            latestEnd(hit.timestampMs)
                                        } else {
                                            selectedLyricId = null
                                            latestEnd(tapMs)
                                        }
                                    }
                                }
                                .pointerInput(project.lyrics.lines, dur) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { startOffset ->
                                            val w = size.width.coerceAtLeast(1).toFloat()
                                            val hitPx = 18.dp.toPx()
                                            draggingLyricId = project.lyrics.lines.minByOrNull { line ->
                                                val lx = (line.timestampMs.toFloat() / dur) * w
                                                abs(startOffset.x - lx)
                                            }?.takeIf { line ->
                                                val lx = (line.timestampMs.toFloat() / dur) * w
                                                abs(startOffset.x - lx) <= hitPx
                                            }?.id
                                            if (draggingLyricId != null) {
                                                selectedLyricId = draggingLyricId
                                                selectedKeyframeId = null
                                            }
                                        },
                                        onDragEnd = { draggingLyricId = null },
                                        onDragCancel = { draggingLyricId = null },
                                        onHorizontalDrag = { change, _ ->
                                            val id = draggingLyricId ?: return@detectHorizontalDragGestures
                                            change.consume()
                                            val line = project.lyrics.lines.firstOrNull { it.id == id } ?: return@detectHorizontalDragGestures
                                            val w = size.width.coerceAtLeast(1).toFloat()
                                            val nextMs = snapToBeatIfClose(((change.position.x / w).coerceIn(0f, 1f) * dur).toLong())
                                            latestUpdateLyric(line.id, line.text, nextMs)
                                        },
                                    )
                                },
                        ) {
                            val sorted = project.lyrics.lines.sortedBy { it.timestampMs }
                            sorted.forEachIndexed { idx, line ->
                                val startX = (line.timestampMs.toFloat() / dur).coerceIn(0f, 1f) * size.width
                                val endMs = sorted.getOrNull(idx + 1)?.timestampMs ?: dur
                                val endX = (endMs.toFloat() / dur).coerceIn(0f, 1f) * size.width
                                val isSel = line.id == selectedLyricId
                                drawRoundRect(
                                    color = if (isSel) SonoraColors.AccentPrimary.copy(alpha = 0.85f) else SonoraColors.AccentPrimary.copy(alpha = 0.42f),
                                    topLeft = Offset(startX + 1f, 3f),
                                    size = Size((endX - startX - 2f).coerceAtLeast(8f), size.height - 6f),
                                    cornerRadius = CornerRadius(4f, 4f),
                                )
                                if (isSel) {
                                    drawRoundRect(
                                        color = Color.White,
                                        topLeft = Offset(startX + 1f, 3f),
                                        size = Size((endX - startX - 2f).coerceAtLeast(8f), size.height - 6f),
                                        cornerRadius = CornerRadius(4f, 4f),
                                        style = Stroke(1.5f),
                                    )
                                }
                            }
                            drawLine(SonoraColors.TextPrimary, Offset(playheadFrac * size.width, 0f), Offset(playheadFrac * size.width, size.height), 2f)
                        }
                    }
                }

                // Lane 3: Interactive KEYFR Diamonds (Color-coded, Tap to select, Drag to retime)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("KEYFR", fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = SonoraColors.TextMuted, modifier = Modifier.width(labelWidth))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(SonoraColors.BgSurface)
                            .border(0.5.dp, SonoraColors.BorderHairline, RoundedCornerShape(6.dp))
                            .horizontalScroll(hScroll),
                    ) {
                        var draggingKfId by remember { mutableStateOf<String?>(null) }
                        Canvas(
                            modifier = Modifier
                                .width(contentW)
                                .height(28.dp)
                                .pointerInput(project.keyframes, dur) {
                                    detectTapGestures { offset ->
                                        val w = size.width.coerceAtLeast(1).toFloat()
                                        val hitPx = 18.dp.toPx()
                                        val hit = project.keyframes.minByOrNull { kf ->
                                            abs(offset.x - (kf.timeMs.toFloat() / dur) * w)
                                        }?.takeIf { kf ->
                                            abs(offset.x - (kf.timeMs.toFloat() / dur) * w) <= hitPx
                                        }
                                        if (hit != null) {
                                            selectedKeyframeId = if (selectedKeyframeId == hit.id) null else hit.id
                                            selectedLyricId = null
                                            latestEnd(hit.timeMs)
                                        } else {
                                            selectedKeyframeId = null
                                            val tapMs = ((offset.x / w).coerceIn(0f, 1f) * dur).toLong()
                                            latestEnd(tapMs)
                                        }
                                    }
                                }
                                .pointerInput(project.keyframes, dur) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { startOffset ->
                                            val w = size.width.coerceAtLeast(1).toFloat()
                                            val hitPx = 18.dp.toPx()
                                            draggingKfId = project.keyframes.minByOrNull { kf ->
                                                abs(startOffset.x - (kf.timeMs.toFloat() / dur) * w)
                                            }?.takeIf { kf ->
                                                abs(startOffset.x - (kf.timeMs.toFloat() / dur) * w) <= hitPx
                                            }?.id
                                            if (draggingKfId != null) {
                                                selectedKeyframeId = draggingKfId
                                                selectedLyricId = null
                                            }
                                        },
                                        onDragEnd = { draggingKfId = null },
                                        onDragCancel = { draggingKfId = null },
                                        onHorizontalDrag = { change, _ ->
                                            val id = draggingKfId ?: return@detectHorizontalDragGestures
                                            change.consume()
                                            val kf = project.keyframes.firstOrNull { it.id == id } ?: return@detectHorizontalDragGestures
                                            val w = size.width.coerceAtLeast(1).toFloat()
                                            val nextMs = snapToBeatIfClose(((change.position.x / w).coerceIn(0f, 1f) * dur).toLong())
                                            latestUpdateKf(kf.copy(timeMs = nextMs))
                                        },
                                    )
                                },
                        ) {
                            val midY = size.height * 0.5f
                            drawLine(Color.White.copy(alpha = 0.12f), Offset(0f, midY), Offset(size.width, midY), 1.5f)
                            project.keyframes.forEach { kf ->
                                val kx = (kf.timeMs.toFloat() / dur).coerceIn(0f, 1f) * size.width
                                val spec = KeyframeEvaluator.specFor(kf.property)
                                val isSel = kf.id == selectedKeyframeId
                                val r = if (isSel) 8f else 6f
                                val path = Path().apply {
                                    moveTo(kx, midY - r)
                                    lineTo(kx + r, midY)
                                    lineTo(kx, midY + r)
                                    lineTo(kx - r, midY)
                                    close()
                                }
                                drawPath(path, Color(spec.colorHex))
                                if (isSel) {
                                    drawPath(path, Color.White, style = Stroke(1.8f))
                                }
                            }
                            drawLine(SonoraColors.TextPrimary, Offset(playheadFrac * size.width, 0f), Offset(playheadFrac * size.width, size.height), 2f)
                        }
                    }
                }
            }
        }

        // Inline Quick Lyric Editor Bar
        AnimatedVisibility(visible = selectedLyric != null) {
            selectedLyric?.let { line ->
                var draftText by remember(line.id) { mutableStateOf(line.text) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SonoraColors.BgElevated)
                        .border(1.dp, SonoraColors.AccentPrimary.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "LYRIC @ ${formatTimecode(line.timestampMs, showMillis = true)}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SonoraColors.AccentPrimary,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TinyActionPill("-100ms") {
                                onUpdateLyric(line.id, draftText, (line.timestampMs - 100L).coerceAtLeast(0L))
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            TinyActionPill("+100ms") {
                                onUpdateLyric(line.id, draftText, (line.timestampMs + 100L).coerceAtMost(dur))
                            }
                            IconButton(onClick = { onDeleteLyric(line.id); selectedLyricId = null }) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete lyric", tint = SonoraColors.StatusError, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { selectedLyricId = null }) {
                                Icon(Icons.Rounded.Close, "Close lyric editor", tint = SonoraColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = {
                            draftText = it
                            onUpdateLyric(line.id, it, line.timestampMs)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SonoraColors.AccentPrimary,
                            unfocusedBorderColor = SonoraColors.BorderHairline,
                            focusedTextColor = SonoraColors.TextPrimary,
                            unfocusedTextColor = SonoraColors.TextPrimary,
                        ),
                    )
                }
            }
        }

        // Compact Keyframe Inspector Bar
        AnimatedVisibility(visible = selectedKeyframe != null) {
            selectedKeyframe?.let { kf ->
                val spec = KeyframeEvaluator.specFor(kf.property)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SonoraColors.BgElevated)
                        .border(1.dp, Color(spec.colorHex).copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${spec.name.uppercase()} @ ${formatTimecode(kf.timeMs, showMillis = true)}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(spec.colorHex),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TinyActionPill("-100ms") { onUpdateKeyframe(kf.copy(timeMs = (kf.timeMs - 100L).coerceAtLeast(0L))) }
                            Spacer(modifier = Modifier.width(4.dp))
                            TinyActionPill("+100ms") { onUpdateKeyframe(kf.copy(timeMs = (kf.timeMs + 100L).coerceAtMost(dur))) }
                            IconButton(onClick = {
                                val dup = onAddKeyframe(kf.property, (kf.timeMs + 1500L).coerceAtMost(dur), kf.value, kf.easing)
                                if (dup != null) selectedKeyframeId = dup.id
                            }) {
                                Icon(Icons.Rounded.ContentCopy, "Duplicate keyframe", tint = SonoraColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onDeleteKeyframe(kf.id); selectedKeyframeId = null }) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete keyframe", tint = SonoraColors.StatusError, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { selectedKeyframeId = null }) {
                                Icon(Icons.Rounded.Close, "Close keyframe inspector", tint = SonoraColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // Property selector chips
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(KeyframeEvaluator.properties) { propSpec ->
                            SelectablePill(
                                label = propSpec.name,
                                selected = kf.property.equals(propSpec.name, ignoreCase = true),
                                accent = Color(propSpec.colorHex),
                                onClick = {
                                    onUpdateKeyframe(kf.copy(property = propSpec.name, value = propSpec.defaultValue))
                                },
                            )
                        }
                    }

                    PrecisionSlider(
                        label = spec.name,
                        value = kf.value.coerceIn(spec.minValue, spec.maxValue),
                        defaultValue = spec.defaultValue,
                        range = spec.minValue..spec.maxValue,
                        unit = spec.unit,
                        decimals = spec.decimals,
                        onValueChange = { onUpdateKeyframe(kf.copy(value = it)) },
                    )

                    // Easing pills
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        KeyframeEasing.entries.forEach { easing ->
                            val short = when (easing) {
                                KeyframeEasing.LINEAR -> "Linear"
                                KeyframeEasing.EASE_IN_OUT -> "Ease"
                                KeyframeEasing.CUBIC_BEZIER -> "Bezier"
                                KeyframeEasing.BOUNCE -> "Bounce"
                            }
                            SelectablePill(
                                label = short,
                                selected = kf.easing == easing,
                                accent = Color(spec.colorHex),
                                onClick = { onUpdateKeyframe(kf.copy(easing = easing)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TinyActionPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(6.dp))
            .background(SonoraColors.BgSurface)
            .border(0.5.dp, SonoraColors.BorderHairline, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.sp,
            color = SonoraColors.TextSecondary,
        )
    }
}
