package com.example.ui.sheets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.WordSyncAligner
import com.example.model.LyricLine
import com.example.model.LyricWord
import com.example.model.SonoraProject
import com.example.model.formatTimecode
import com.example.ui.components.SelectablePill
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TapToSyncSheet(
    project: SonoraProject,
    positionMs: Long,
    isPlaying: Boolean,
    hapticsEnabled: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onUpdateLyricsLines: (List<LyricLine>) -> Unit,
    onUpdateTrim: (Long, Long) -> Unit,
    onUpdateSpeed: (Float) -> Unit,
    onAlignWordsOffline: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val density = LocalDensity.current

    val lines = project.lyrics.lines
    val durationMs = project.audio.durationMs.coerceAtLeast(1000L)
    val trimStartMs = project.audio.trimStartMs.coerceIn(0L, durationMs - 500L)
    val trimEndMs = project.audio.trimEndMs.coerceIn(trimStartMs + 500L, durationMs)

    var wordMode by remember { mutableStateOf(true) }
    var activeLineIdx by remember { mutableIntStateOf(0) }
    var activeWordIdx by remember { mutableIntStateOf(0) }
    var zoomLevel by remember { mutableFloatStateOf(1f) }
    var leadCompensation by remember { mutableStateOf(true) }
    var autoAdvance by remember { mutableStateOf(true) }
    val undoSnapshots = remember { mutableStateListOf<List<LyricLine>>() }

    val safeLineIdx = activeLineIdx.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
    val activeLine = lines.getOrNull(safeLineIdx)
    val activeWords: List<LyricWord> = remember(activeLine, safeLineIdx, lines.size, durationMs) {
        if (activeLine == null) {
            emptyList()
        } else if (activeLine.words.isNotEmpty()) {
            activeLine.words
        } else {
            val nextStart = lines.getOrNull(safeLineIdx + 1)?.timestampMs ?: durationMs
            WordSyncAligner.alignWordsForLine(activeLine, nextStart.coerceAtLeast(activeLine.timestampMs + 600L))
        }
    }
    val safeWordIdx = activeWordIdx.coerceIn(0, (activeWords.size - 1).coerceAtLeast(0))

    // Scroll active line into view in queue
    LaunchedEffect(safeLineIdx) {
        if (lines.isNotEmpty()) {
            runCatching { listState.animateScrollToItem((safeLineIdx - 1).coerceAtLeast(0)) }
        }
    }

    fun pushUndo() {
        undoSnapshots.add(lines.map { it.copy(words = it.words.toList()) })
        if (undoSnapshots.size > 40) undoSnapshots.removeAt(0)
    }

    fun effectiveStampMs(): Long {
        val offset = if (leadCompensation) 80L else 0L
        return (positionMs - offset).coerceIn(0L, durationMs)
    }

    fun performTapSync() {
        if (lines.isEmpty() || activeLine == null) return
        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        pushUndo()
        val stampMs = effectiveStampMs()
        val updated = lines.toMutableList()

        if (wordMode && activeWords.isNotEmpty()) {
            val mutableWords = activeWords.toMutableList()
            // Close out previous word cleanly
            if (safeWordIdx > 0) {
                val prev = mutableWords[safeWordIdx - 1]
                mutableWords[safeWordIdx - 1] = prev.copy(
                    endMs = stampMs.coerceAtLeast(prev.startMs + 60L),
                )
            }
            val cur = mutableWords[safeWordIdx]
            val estimatedEnd = (stampMs + 320L).coerceAtMost(durationMs)
            mutableWords[safeWordIdx] = cur.copy(startMs = stampMs, endMs = estimatedEnd.coerceAtLeast(stampMs + 80L))
            val newLineStart = if (safeWordIdx == 0) stampMs else activeLine.timestampMs
            updated[safeLineIdx] = activeLine.copy(
                timestampMs = newLineStart,
                words = mutableWords,
            )
            onUpdateLyricsLines(updated)

            if (autoAdvance) {
                if (safeWordIdx < mutableWords.lastIndex) {
                    activeWordIdx = safeWordIdx + 1
                } else if (safeLineIdx < lines.lastIndex) {
                    activeLineIdx = safeLineIdx + 1
                    activeWordIdx = 0
                }
            }
        } else {
            // Line-mode stamp
            val nextStart = lines.getOrNull(safeLineIdx + 1)?.timestampMs ?: durationMs
            val lineEnd = nextStart.coerceAtLeast(stampMs + 600L).coerceAtMost(durationMs)
            val reAlignedWords = WordSyncAligner.alignWordsForLine(
                activeLine.copy(timestampMs = stampMs),
                lineEnd,
            )
            updated[safeLineIdx] = activeLine.copy(timestampMs = stampMs, words = reAlignedWords)
            onUpdateLyricsLines(updated)

            if (autoAdvance && safeLineIdx < lines.lastIndex) {
                activeLineIdx = safeLineIdx + 1
                activeWordIdx = 0
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SonoraColors.BgElevated,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tap-to-Sync Studio",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = SonoraColors.TextPrimary,
                    )
                    Text(
                        text = "${formatTimecode(positionMs, showMillis = true)}  ·  Trim ${formatTimecode(trimStartMs)}–${formatTimecode(trimEndMs)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = SonoraColors.AccentReactive,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val snap = undoSnapshots.removeLastOrNull() ?: return@IconButton
                            onUpdateLyricsLines(snap)
                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        enabled = undoSnapshots.isNotEmpty(),
                        modifier = Modifier.testTag("tap_sync_undo_button"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Undo,
                            "Undo last tap",
                            tint = if (undoSnapshots.isNotEmpty()) SonoraColors.TextPrimary else SonoraColors.TextMuted,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close Tap-to-Sync", tint = SonoraColors.TextSecondary)
                    }
                }
            }

            // Mode & Zoom Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(SonoraColors.BgSurface)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    listOf(true to "Word Mode", false to "Line Mode").forEach { (isWord, label) ->
                        val sel = wordMode == isWord
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) SonoraColors.AccentPrimary else Color.Transparent)
                                .clickable {
                                    wordMode = isWord
                                    activeWordIdx = 0
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag(if (isWord) "tap_sync_word_mode" else "tap_sync_line_mode"),
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (sel) SonoraColors.TextPrimary else SonoraColors.TextSecondary,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(1f to "1×", 2f to "2×", 4f to "4×").forEach { (z, lbl) ->
                        SelectablePill(
                            label = lbl,
                            selected = abs(zoomLevel - z) < 0.1f,
                            accent = SonoraColors.AccentReactive,
                            onClick = { zoomLevel = z },
                        )
                    }
                }
            }

            // Interactive Zoomable Waveform Timeline with Draggable In/Out Trim Handles
            SyncWaveformTimeline(
                waveform = project.audio.waveformPeaks,
                beatMarkersMs = project.audio.beatMarkersMs,
                lyricMarkersMs = lines.map { it.timestampMs },
                durationMs = durationMs,
                positionMs = positionMs,
                trimStartMs = trimStartMs,
                trimEndMs = trimEndMs,
                zoomLevel = zoomLevel,
                onSeek = onSeek,
                onUpdateTrim = onUpdateTrim,
            )

            // Active Cue Stage (shows words in Word Mode or line preview in Line Mode)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SonoraColors.BgCanvas)
                    .border(1.dp, SonoraColors.BorderSubtle, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (lines.isEmpty()) "NO LYRICS" else "LINE ${safeLineIdx + 1} / ${lines.size}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SonoraColors.AccentReactive,
                    )
                    Text(
                        text = activeLine?.let { formatTimecode(it.timestampMs, showMillis = true) } ?: "--:--.--",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = SonoraColors.TextSecondary,
                    )
                }

                if (activeLine == null) {
                    Text(
                        text = "Add or import lyrics first, then tap words in rhythm to lock timestamps.",
                        fontSize = 13.sp,
                        color = SonoraColors.TextMuted,
                    )
                } else if (wordMode && activeWords.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        activeWords.forEachIndexed { idx, w ->
                            val isCurrent = idx == safeWordIdx
                            val isStamped = idx < safeWordIdx || (w.startMs > 0L && positionMs >= w.startMs)
                            val pillBg by animateColorAsState(
                                targetValue = when {
                                    isCurrent -> SonoraColors.AccentReactive
                                    isStamped -> SonoraColors.AccentPrimarySoft
                                    else -> SonoraColors.BgSurface
                                },
                                label = "word_pill_bg",
                            )
                            val pillScale by animateFloatAsState(
                                targetValue = if (isCurrent) 1.07f else 1f,
                                animationSpec = spring(stiffness = 500f),
                                label = "word_pill_scale",
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .graphicsLayer {
                                        scaleX = pillScale
                                        scaleY = pillScale
                                    }
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(pillBg)
                                    .border(
                                        width = if (isCurrent) 1.5.dp else 1.dp,
                                        color = if (isCurrent) SonoraColors.AccentReactive else SonoraColors.BorderHairline,
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .clickable {
                                        activeWordIdx = idx
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = w.text,
                                    fontFamily = InterFontFamily,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = if (isCurrent) SonoraColors.BgCanvas else SonoraColors.TextPrimary,
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = activeLine.text,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = SonoraColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                lines.getOrNull(safeLineIdx + 1)?.let { next ->
                    Text(
                        text = "Next: ${next.text}",
                        fontSize = 11.sp,
                        color = SonoraColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Primary Giant Tactile Tap Button
            Button(
                onClick = ::performTapSync,
                enabled = lines.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (wordMode) SonoraColors.AccentReactive else SonoraColors.AccentPrimary,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("tap_sync_studio_trigger"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.TouchApp,
                    contentDescription = null,
                    tint = if (wordMode) SonoraColors.BgCanvas else SonoraColors.TextPrimary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                val targetLabel = if (wordMode && activeWords.isNotEmpty()) {
                    "TAP \"${activeWords.getOrNull(safeWordIdx)?.text ?: "WORD"}\""
                } else {
                    "TAP LINE ${safeLineIdx + 1}"
                }
                Text(
                    text = targetLabel,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = if (wordMode) SonoraColors.BgCanvas else SonoraColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Transport & Pro Timing Options Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { onSeek((positionMs - 3000L).coerceAtLeast(0L)) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.FastRewind, "Rewind 3 seconds", tint = SonoraColors.TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("-3s", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = SonoraColors.TextPrimary)
                }
                Button(
                    onClick = onTogglePlay,
                    colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.BgElevatedHigh),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.1f),
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (isPlaying) "Pause" else "Play",
                        tint = SonoraColors.AccentReactive,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isPlaying) "Pause" else "Play", fontSize = 12.sp, color = SonoraColors.TextPrimary)
                }
                OutlinedButton(
                    onClick = {
                        if (wordMode && safeWordIdx > 0) {
                            activeWordIdx = safeWordIdx - 1
                        } else if (safeLineIdx > 0) {
                            activeLineIdx = safeLineIdx - 1
                            activeWordIdx = 0
                        }
                        lines.getOrNull(activeLineIdx)?.let { onSeek(it.timestampMs) }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous cue", tint = SonoraColors.TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("Prev", fontSize = 11.sp, color = SonoraColors.TextPrimary)
                }
            }

            // Speed, Lead Offset (-80ms), Auto-Advance, Vocal Align Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(0.5f, 0.75f, 1.0f, 1.25f).forEach { spd ->
                    SelectablePill(
                        label = "${spd}×".replace(".0×", "×"),
                        selected = abs(project.audio.speed - spd) < 0.05f,
                        onClick = { onUpdateSpeed(spd) },
                    )
                }
                SelectablePill(
                    label = if (leadCompensation) "Lead -80ms" else "Lead 0ms",
                    selected = leadCompensation,
                    accent = SonoraColors.StatusWarning,
                    onClick = { leadCompensation = !leadCompensation },
                )
                SelectablePill(
                    label = if (autoAdvance) "Auto-Next ON" else "Auto-Next OFF",
                    selected = autoAdvance,
                    accent = SonoraColors.AccentReactive,
                    onClick = { autoAdvance = !autoAdvance },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SonoraColors.AccentPrimarySoft)
                        .border(1.dp, SonoraColors.AccentPrimary.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .clickable {
                            pushUndo()
                            onAlignWordsOffline()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = SonoraColors.AccentPrimary, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Vocal Align", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SonoraColors.TextPrimary)
                }
            }

            // Scrollable Lyric Cue Queue
            Text(
                text = "CUE QUEUE (tap any line to jump & seek)",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.sp,
                color = SonoraColors.TextMuted,
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                itemsIndexed(lines, key = { _, l -> l.id }) { idx, line ->
                    val isSelected = idx == safeLineIdx
                    val isPlayingLine = lines.lastOrNull { it.timestampMs <= positionMs }?.id == line.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    isSelected -> SonoraColors.AccentPrimarySoft
                                    isPlayingLine -> SonoraColors.AccentReactiveSoft
                                    else -> SonoraColors.BgSurface
                                },
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) SonoraColors.AccentPrimary else SonoraColors.BorderHairline,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable {
                                activeLineIdx = idx
                                activeWordIdx = 0
                                onSeek(line.timestampMs)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = formatTimecode(line.timestampMs, showMillis = true),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected || isPlayingLine) SonoraColors.AccentReactive else SonoraColors.TextMuted,
                        )
                        Text(
                            text = line.text.ifBlank { "(Empty)" },
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = SonoraColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (line.words.isNotEmpty()) {
                            Text(
                                text = "${line.words.size}w",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = SonoraColors.AccentReactive,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncWaveformTimeline(
    waveform: List<Float>,
    beatMarkersMs: List<Long>,
    lyricMarkersMs: List<Long>,
    durationMs: Long,
    positionMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    zoomLevel: Float,
    onSeek: (Long) -> Unit,
    onUpdateTrim: (Long, Long) -> Unit,
) {
    val safeDur = durationMs.coerceAtLeast(1000L)
    val latestDur by rememberUpdatedState(safeDur)
    val latestTrimStart by rememberUpdatedState(trimStartMs)
    val latestTrimEnd by rememberUpdatedState(trimEndMs)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestOnTrim by rememberUpdatedState(onUpdateTrim)
    val hScroll = rememberScrollState()

    val peaks = if (waveform.isNotEmpty()) waveform else List(64) { 0.35f }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SonoraColors.BgCanvas)
            .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp)),
    ) {
        val trackWidthDp = maxWidth * zoomLevel.coerceIn(1f, 4f)
        val trackWidthPx = with(LocalDensity.current) { trackWidthDp.toPx() }.coerceAtLeast(1f)
        val handlePx = with(LocalDensity.current) { 18.dp.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll),
        ) {
            Box(
                modifier = Modifier
                    .width(trackWidthDp)
                    .fillMaxHeight()
                    .pointerInput(safeDur, trackWidthPx) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            latestOnSeek((frac * latestDur).toLong())
                        }
                    }
                    .pointerInput(safeDur, trackWidthPx) {
                        var dragMode = 0 // 0=scrub, 1=trimStart, 2=trimEnd
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val startX = (latestTrimStart.toFloat() / latestDur) * trackWidthPx
                                val endX = (latestTrimEnd.toFloat() / latestDur) * trackWidthPx
                                dragMode = when {
                                    abs(offset.x - startX) <= handlePx * 1.4f -> 1
                                    abs(offset.x - endX) <= handlePx * 1.4f -> 2
                                    else -> 0
                                }
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val frac = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                                val ms = (frac * latestDur).toLong()
                                when (dragMode) {
                                    1 -> latestOnTrim(
                                        ms.coerceIn(0L, latestTrimEnd - 1000L),
                                        latestTrimEnd,
                                    )
                                    2 -> latestOnTrim(
                                        latestTrimStart,
                                        ms.coerceIn(latestTrimStart + 1000L, latestDur),
                                    )
                                    else -> latestOnSeek(ms)
                                }
                            },
                        )
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val midY = h * 0.54f

                    // Trim shade regions
                    val startX = (trimStartMs.toFloat() / safeDur) * w
                    val endX = (trimEndMs.toFloat() / safeDur) * w
                    drawRect(Color.Black.copy(alpha = 0.62f), Offset.Zero, Size(startX, h))
                    drawRect(Color.Black.copy(alpha = 0.62f), Offset(endX, 0f), Size((w - endX).coerceAtLeast(0f), h))

                    // Waveform bars
                    val barStep = w / peaks.size.coerceAtLeast(1)
                    val barW = (barStep * 0.56f).coerceIn(1.5f, 6f)
                    peaks.forEachIndexed { i, p ->
                        val bx = i * barStep + barStep * 0.22f
                        val bh = (p.coerceIn(0.08f, 1f) * h * 0.64f)
                        val inTrim = bx in startX..endX
                        drawRoundRect(
                            color = if (inTrim) SonoraColors.AccentPrimary.copy(alpha = 0.72f) else SonoraColors.TextMuted.copy(alpha = 0.28f),
                            topLeft = Offset(bx, midY - bh * 0.5f),
                            size = Size(barW, bh),
                            cornerRadius = CornerRadius(2f, 2f),
                        )
                    }

                    // Beat ticks (top lane)
                    beatMarkersMs.take(240).forEach { bt ->
                        val x = (bt.toFloat() / safeDur) * w
                        drawLine(Color.White.copy(alpha = 0.16f), Offset(x, 0f), Offset(x, 8f), strokeWidth = 1.2f)
                    }

                    // Lyric cue markers (dots along bottom)
                    lyricMarkersMs.forEach { lt ->
                        val x = (lt.toFloat() / safeDur) * w
                        drawLine(SonoraColors.AccentReactive.copy(alpha = 0.5f), Offset(x, 8f), Offset(x, h - 8f), strokeWidth = 1.2f)
                        drawCircle(SonoraColors.AccentReactive, radius = 3.5f, center = Offset(x, h - 7f))
                    }

                    // Draggable In/Out Trim Handles
                    drawRect(SonoraColors.StatusWarning, Offset(startX - 2f, 0f), Size(4f, h))
                    drawRoundRect(
                        SonoraColors.StatusWarning,
                        Offset((startX - 6f).coerceAtLeast(0f), h * 0.30f),
                        Size(12f, h * 0.40f),
                        CornerRadius(4f, 4f),
                    )
                    drawRect(SonoraColors.StatusWarning, Offset(endX - 2f, 0f), Size(4f, h))
                    drawRoundRect(
                        SonoraColors.StatusWarning,
                        Offset((endX - 6f).coerceAtMost(w - 12f), h * 0.30f),
                        Size(12f, h * 0.40f),
                        CornerRadius(4f, 4f),
                    )

                    // Playhead
                    val playX = (positionMs.toFloat() / safeDur) * w
                    drawLine(Color.White, Offset(playX, 0f), Offset(playX, h), strokeWidth = 2.6f)
                    drawCircle(Color.White, radius = 5f, center = Offset(playX, 6f))
                }
            }
        }
    }
}
