package com.example.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.WhisperModelInfo
import com.example.model.EqPresets
import com.example.model.FadeCurve
import com.example.model.LrcSrtParser
import com.example.model.LyricAnimationStyle
import com.example.model.LyricFontChoice
import com.example.model.LyricLine
import com.example.model.NoiseType
import com.example.model.SonoraProject
import com.example.model.formatTimecode
import com.example.ui.components.PrecisionSlider
import com.example.ui.components.SectionHeader
import com.example.ui.components.SelectablePill
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors

@Composable
fun LyricsToolSheet(
    project: SonoraProject,
    positionMs: Long,
    isPlaying: Boolean,
    hapticsEnabled: Boolean,
    whisperModelInfo: WhisperModelInfo? = null,
    isGeneratingLyrics: Boolean = false,
    onTogglePlay: () -> Unit,
    onImportLrcFile: () -> Unit,
    onExportLrcFile: () -> Unit = {},
    onExportEnhancedLrc: () -> Unit = {},
    onOpenTapToSync: () -> Unit = {},
    onImportWhisperJson: () -> Unit = {},
    onSelectWhisperModel: () -> Unit = {},
    onAlignWordsOffline: () -> Unit = {},
    onUpdate: (SonoraProject) -> Unit,
    onAutoSyncLyrics: () -> Unit = {},
    onGenerateSectionLyrics: () -> Unit = {},
    onSpreadLyricsEvenly: () -> Unit = {},
    onShiftAllLyrics: (Long) -> Unit = {},
) {
    var mode by remember { mutableIntStateOf(0) } // 0=Edit, 1=Sync, 2=Style
    var syncCursor by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    val lrc = project.lyrics

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Segmented Control
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(SonoraColors.BgSurface)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            listOf("Edit Text", "Sync Timing", "Style").forEachIndexed { idx, label ->
                val selected = mode == idx
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) SonoraColors.AccentPrimary else SonoraColors.BgSurface)
                        .clickable { mode = idx }
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (selected) SonoraColors.TextPrimary else SonoraColors.TextSecondary,
                    )
                }
            }
        }

        when (mode) {
            0 -> {
                var editingTimestampLine by remember { mutableStateOf<LyricLine?>(null) }
                var showPasteDialog by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onImportLrcFile,
                        colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.BgElevatedHigh),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Subtitles, null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Import", fontSize = 11.sp, maxLines = 1)
                    }
                    Button(
                        onClick = { showPasteDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimarySoft),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("lyrics_paste_button"),
                    ) {
                        Icon(Icons.Outlined.ContentPaste, null, tint = SonoraColors.AccentPrimary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Paste", fontSize = 11.sp, color = SonoraColors.TextPrimary, maxLines = 1)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (lrc.enabled) "On" else "Off", fontSize = 11.sp, color = SonoraColors.TextSecondary)
                        Spacer(modifier = Modifier.width(4.dp))
                        Switch(
                            checked = lrc.enabled,
                            onCheckedChange = { onUpdate(project.copy(lyrics = lrc.copy(enabled = it))) },
                            colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentPrimary),
                        )
                    }
                }

                // Offline Auto Lyrics & Sync Quick Strip
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item(key = "open_tap_sync_pill") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SonoraColors.AccentPrimarySoft)
                                .border(1.dp, SonoraColors.AccentPrimary.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenTapToSync)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("lyrics_open_tap_sync_pill"),
                        ) {
                            Icon(Icons.Rounded.TouchApp, null, tint = SonoraColors.AccentPrimary, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tap-to-Sync", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SonoraColors.TextPrimary)
                        }
                    }
                    item(key = "auto_sync_vocal") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SonoraColors.AccentReactiveSoft)
                                .border(1.dp, SonoraColors.AccentReactive.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onAutoSyncLyrics)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("lyrics_auto_sync_button"),
                        ) {
                            Icon(Icons.Outlined.Sync, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Auto-Sync", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SonoraColors.AccentReactive)
                        }
                    }
                    item(key = "gen_sections") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SonoraColors.BgSurface)
                                .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(8.dp))
                                .clickable(enabled = !isGeneratingLyrics, onClick = onGenerateSectionLyrics)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("lyrics_gen_sections_button"),
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isGeneratingLyrics) "Transcribing..." else "Auto Lyrics",
                                fontSize = 11.sp,
                                color = if (isGeneratingLyrics) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
                            )
                        }
                    }
                    item(key = "spread_even") {
                        SelectablePill(
                            label = "Spread Evenly",
                            selected = false,
                            onClick = onSpreadLyricsEvenly,
                        )
                    }
                    if (lrc.lines.isNotEmpty()) {
                        item(key = "word_align_offline") {
                            SelectablePill(
                                label = "Word Align",
                                selected = false,
                                accent = SonoraColors.AccentPrimary,
                                onClick = onAlignWordsOffline,
                            )
                        }
                        item(key = "export_lrc") {
                            SelectablePill(
                                label = "Export .LRC",
                                selected = false,
                                accent = SonoraColors.AccentReactive,
                                onClick = onExportLrcFile,
                            )
                        }
                        item(key = "export_enhanced_lrc") {
                            SelectablePill(
                                label = "Word .LRC",
                                selected = false,
                                accent = SonoraColors.AccentPrimary,
                                onClick = onExportEnhancedLrc,
                            )
                        }
                    }
                }

                // Auto Lyrics & Open-Source Whisper Bridge Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SonoraColors.BgSurface)
                        .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Whisper Auto Lyrics",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = SonoraColors.TextPrimary,
                        )
                        Text(
                            text = whisperModelInfo?.modelTier?.uppercase() ?: "READY",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            color = if (whisperModelInfo?.isValidGgmlHeader == true) SonoraColors.AccentReactive else SonoraColors.TextMuted,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onImportWhisperJson,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lyrics_import_whisper_json"),
                        ) {
                            Text("Import .JSON", fontSize = 10.sp, color = SonoraColors.AccentReactive, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onSelectWhisperModel,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lyrics_load_whisper_bin"),
                        ) {
                            Text("Load .BIN Model", fontSize = 10.sp, color = SonoraColors.TextPrimary, maxLines = 1)
                        }
                    }
                    Text(
                        text = whisperModelInfo?.statusNote
                            ?: "Supports openai-whisper, whisper.cpp --output-json-full & Enhanced .LRC word timestamps. Vocal-Band Align runs 100% locally.",
                        fontSize = 10.sp,
                        color = if (whisperModelInfo != null && !whisperModelInfo.isValidGgmlHeader) SonoraColors.StatusWarning else SonoraColors.TextMuted,
                        lineHeight = 13.sp,
                    )
                }

                // Structured Per-Line Lyric Rows (timestamp is an interactive UI pill, NOT literal text!)
                if (lrc.lines.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SonoraColors.BgCanvas)
                            .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp))
                            .padding(vertical = 20.dp, horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "No lyric lines yet",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = SonoraColors.TextPrimary,
                        )
                        Text(
                            text = "Paste plain lyrics or import .LRC/.SRT. Timestamps stay separate as clickable chips.",
                            fontSize = 11.sp,
                            color = SonoraColors.TextMuted,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lyrics_structured_list"),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        lrc.lines.forEach { line ->
                            key(line.id) {
                                LyricLineEditorRow(
                                    line = line,
                                    isActive = (lrc.lines.lastOrNull { it.timestampMs <= positionMs }?.id == line.id),
                                    onTapTimestamp = {
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        editingTimestampLine = line
                                    },
                                    onTextChange = { newText ->
                                        val nextLines = lrc.lines.map {
                                            if (it.id == line.id) it.copy(text = newText) else it
                                        }
                                        onUpdate(project.copy(lyrics = lrc.copy(lines = nextLines, enabled = true)))
                                    },
                                    onDelete = {
                                        val nextLines = lrc.lines.filterNot { it.id == line.id }
                                        onUpdate(project.copy(lyrics = lrc.copy(lines = nextLines, enabled = nextLines.isNotEmpty() && lrc.enabled)))
                                    },
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${lrc.lines.size} line${if (lrc.lines.size == 1) "" else "s"} • tap time to adjust",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = SonoraColors.AccentReactive,
                    )
                    OutlinedButton(
                        onClick = {
                            val nextTime = if (positionMs > (lrc.lines.lastOrNull()?.timestampMs ?: -1L)) {
                                positionMs
                            } else {
                                ((lrc.lines.lastOrNull()?.timestampMs ?: 0L) + 4000L)
                                    .coerceAtMost(project.audio.durationMs.coerceAtLeast(1000L))
                            }
                            val newLine = LyricLine(timestampMs = nextTime, text = "")
                            val sorted = (lrc.lines + newLine).sortedBy { it.timestampMs }
                            onUpdate(project.copy(lyrics = lrc.copy(lines = sorted, enabled = true)))
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("lyrics_add_line_button"),
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Line", fontSize = 11.sp, color = SonoraColors.TextPrimary)
                    }
                }

                editingTimestampLine?.let { target ->
                    LyricTimestampDialog(
                        lineText = target.text.ifBlank { "(Empty lyric line)" },
                        initialMs = target.timestampMs,
                        currentPlaybackMs = positionMs,
                        durationMs = project.audio.durationMs.coerceAtLeast(1000L),
                        hapticsEnabled = hapticsEnabled,
                        onSave = { updatedMs ->
                            val updated = lrc.lines
                                .map { if (it.id == target.id) it.copy(timestampMs = updatedMs) else it }
                                .sortedBy { it.timestampMs }
                            onUpdate(project.copy(lyrics = lrc.copy(lines = updated)))
                            editingTimestampLine = null
                        },
                        onDismiss = { editingTimestampLine = null },
                    )
                }

                if (showPasteDialog) {
                    PasteLyricsDialog(
                        durationMs = project.audio.durationMs.coerceAtLeast(1000L),
                        existingCount = lrc.lines.size,
                        onApply = { raw, replaceAll ->
                            val parsed = LrcSrtParser.parse(raw)
                            if (parsed.isNotEmpty()) {
                                val nextLines = if (replaceAll) {
                                    parsed
                                } else {
                                    val baseMs = (lrc.lines.maxOfOrNull { it.timestampMs } ?: 0L) + 4000L
                                    val shifted = if (raw.contains("[") || raw.contains("-->")) {
                                        parsed
                                    } else {
                                        parsed.mapIndexed { idx, line ->
                                            line.copy(timestampMs = (baseMs + idx * 4000L).coerceAtMost(project.audio.durationMs))
                                        }
                                    }
                                    (lrc.lines + shifted).sortedBy { it.timestampMs }
                                }
                                onUpdate(project.copy(lyrics = lrc.copy(lines = nextLines, enabled = true)))
                            }
                            showPasteDialog = false
                        },
                        onDismiss = { showPasteDialog = false },
                    )
                }
            }

            1 -> {
                // Tap-to-Sync Mode
                val safeCursor = syncCursor.coerceIn(0, (lrc.lines.size - 1).coerceAtLeast(0))
                val activeLine = lrc.lines.getOrNull(safeCursor)
                val nextLine = lrc.lines.getOrNull(safeCursor + 1)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SonoraColors.BgCanvas)
                        .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "LINE ${safeCursor + 1} / ${lrc.lines.size}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = SonoraColors.AccentReactive,
                        )
                        Text(
                            text = formatTimecode(positionMs, showMillis = true),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = SonoraColors.TextSecondary,
                        )
                    }
                    Text(
                        text = activeLine?.text ?: "Add lyric lines in Edit Text first",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = SonoraColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (nextLine != null) {
                        Text(
                            text = nextLine.text,
                            fontSize = 12.sp,
                            color = SonoraColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Prominent launcher into dedicated full-height Tap-to-Sync Studio
                Button(
                    onClick = onOpenTapToSync,
                    colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimarySoft),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_tap_sync_studio_button"),
                ) {
                    Icon(Icons.Rounded.TouchApp, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open Tap-to-Sync Studio (Waveform + Word Mode)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SonoraColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Giant tactile TAP LINE trigger
                Button(
                    onClick = {
                        if (lrc.lines.isNotEmpty()) {
                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val updated = lrc.lines.toMutableList()
                            updated[safeCursor] = updated[safeCursor].copy(timestampMs = positionMs)
                            onUpdate(project.copy(lyrics = lrc.copy(lines = updated)))
                            syncCursor = (safeCursor + 1).coerceAtMost(lrc.lines.lastIndex)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentReactive),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("tap_sync_line_button"),
                ) {
                    Icon(Icons.Rounded.TouchApp, null, tint = SonoraColors.BgCanvas)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "TAP LINE",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = SonoraColors.BgCanvas,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            if (lrc.lines.isNotEmpty()) {
                                val updated = lrc.lines.toMutableList()
                                updated[safeCursor] = updated[safeCursor].copy(
                                    timestampMs = (updated[safeCursor].timestampMs - 100L).coerceAtLeast(0L),
                                )
                                onUpdate(project.copy(lyrics = lrc.copy(lines = updated)))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("-0.1s", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = SonoraColors.TextPrimary) }
                    OutlinedButton(
                        onClick = onTogglePlay,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (isPlaying) "Pause" else "Play", fontSize = 12.sp, color = SonoraColors.AccentPrimary) }
                    OutlinedButton(
                        onClick = {
                            if (lrc.lines.isNotEmpty()) {
                                val updated = lrc.lines.toMutableList()
                                updated[safeCursor] = updated[safeCursor].copy(
                                    timestampMs = updated[safeCursor].timestampMs + 100L,
                                )
                                onUpdate(project.copy(lyrics = lrc.copy(lines = updated)))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("+0.1s", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = SonoraColors.TextPrimary) }
                }

                SectionHeader(title = "Auto Sync & Global Shift")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAutoSyncLyrics,
                        colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimarySoft),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Sync, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Auto-Sync", fontSize = 11.sp, color = SonoraColors.TextPrimary)
                    }
                    Button(
                        onClick = onGenerateSectionLyrics,
                        enabled = !isGeneratingLyrics,
                        colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.BgElevatedHigh),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isGeneratingLyrics) "Transcribing..." else "Auto Lyrics",
                            fontSize = 11.sp,
                            color = SonoraColors.TextPrimary,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("All -0.5s" to -500L, "All -0.1s" to -100L, "All +0.1s" to 100L, "All +0.5s" to 500L).forEach { (lbl, delta) ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SonoraColors.BgSurface)
                                .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(8.dp))
                                .clickable {
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onShiftAllLyrics(delta)
                                }
                                .padding(vertical = 8.dp),
                        ) {
                            Text(lbl, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = SonoraColors.TextPrimary)
                        }
                    }
                }
            }

            2 -> {
                SectionHeader(title = "Animation Style")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LyricAnimationStyle.entries) { anim ->
                        SelectablePill(
                            label = anim.label,
                            selected = lrc.animation == anim,
                            onClick = { onUpdate(project.copy(lyrics = lrc.copy(animation = anim))) },
                        )
                    }
                }
                SectionHeader(title = "Typography")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LyricFontChoice.entries) { f ->
                        SelectablePill(
                            label = f.label,
                            selected = lrc.font == f,
                            onClick = { onUpdate(project.copy(lyrics = lrc.copy(font = f))) },
                        )
                    }
                }
                PrecisionSlider(
                    label = "Font Size",
                    value = lrc.fontSizeSp,
                    defaultValue = 22f,
                    range = 14f..42f,
                    unit = "sp",
                    decimals = 0,
                    onValueChange = { onUpdate(project.copy(lyrics = lrc.copy(fontSizeSp = it))) },
                )
                PrecisionSlider(
                    label = "Horizontal Position",
                    value = lrc.offsetX,
                    defaultValue = 0f,
                    range = -0.4f..0.4f,
                    onValueChange = { onUpdate(project.copy(lyrics = lrc.copy(offsetX = it))) },
                )
                PrecisionSlider(
                    label = "Vertical Position",
                    value = lrc.offsetY,
                    defaultValue = 0.30f,
                    range = -0.45f..0.45f,
                    onValueChange = { onUpdate(project.copy(lyrics = lrc.copy(offsetY = it))) },
                )
                PrecisionSlider(
                    label = "Tracking",
                    value = lrc.letterSpacing,
                    defaultValue = 0.02f,
                    range = -0.05f..0.25f,
                    onValueChange = { onUpdate(project.copy(lyrics = lrc.copy(letterSpacing = it))) },
                )

                val lyricSwatches = listOf(
                    0xFFF4F6FAL, 0xFF00E5C3L, 0xFF7C5CFFL, 0xFFF5A623L, 0xFFFF4D6AL, 0xFF38BDF8L, 0xFFA3E635L,
                )
                SectionHeader(title = "Text Color")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(lyricSwatches) { hex ->
                        val selected = lrc.textColorHex == hex
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) SonoraColors.AccentReactive else SonoraColors.BorderHairline,
                                    shape = CircleShape,
                                )
                                .clickable { onUpdate(project.copy(lyrics = lrc.copy(textColorHex = hex))) },
                        )
                    }
                }
                SectionHeader(title = "Karaoke Highlight Color")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(lyricSwatches) { hex ->
                        val selected = lrc.highlightColorHex == hex
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) Color.White else SonoraColors.BorderHairline,
                                    shape = CircleShape,
                                )
                                .clickable { onUpdate(project.copy(lyrics = lrc.copy(highlightColorHex = hex))) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Word-Level Karaoke Sweep", fontSize = 13.sp, color = SonoraColors.TextPrimary)
                        Text("Smooth word-by-word highlight & subtle active pop", fontSize = 10.sp, color = SonoraColors.TextMuted)
                    }
                    Switch(
                        checked = lrc.wordLevelKaraoke,
                        onCheckedChange = { onUpdate(project.copy(lyrics = lrc.copy(wordLevelKaraoke = it))) },
                        colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentReactive),
                        modifier = Modifier.testTag("lyrics_word_karaoke_switch"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Drop Shadow", fontSize = 13.sp, color = SonoraColors.TextPrimary)
                    Switch(
                        checked = lrc.dropShadow,
                        onCheckedChange = { onUpdate(project.copy(lyrics = lrc.copy(dropShadow = it))) },
                        colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentReactive),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Backdrop Pill", fontSize = 13.sp, color = SonoraColors.TextPrimary)
                    Switch(
                        checked = lrc.showPillBackground,
                        onCheckedChange = { onUpdate(project.copy(lyrics = lrc.copy(showPillBackground = it))) },
                        colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentPrimary),
                    )
                }
                if (lrc.offsetX != 0f || lrc.offsetY != 0.30f) {
                    OutlinedButton(
                        onClick = { onUpdate(project.copy(lyrics = lrc.copy(offsetX = 0f, offsetY = 0.30f))) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Reset Lyric Position", fontSize = 11.sp, color = SonoraColors.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
fun AudioToolSheet(
    project: SonoraProject,
    dspBypass: Boolean = false,
    isDspActive: Boolean = false,
    onToggleDspBypass: () -> Unit = {},
    onImportAudioFile: () -> Unit,
    onUpdate: (SonoraProject) -> Unit,
) {
    val a = project.audio
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Live DSP Status + A/B Bypass Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (dspBypass) SonoraColors.BgCanvas else SonoraColors.BgSurface)
                .border(
                    1.dp,
                    if (isDspActive && !dspBypass) SonoraColors.AccentReactive.copy(alpha = 0.55f) else SonoraColors.BorderHairline,
                    RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                dspBypass -> SonoraColors.StatusWarning
                                isDspActive -> SonoraColors.AccentReactive
                                else -> SonoraColors.TextMuted
                            },
                        ),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = when {
                            dspBypass -> "DSP Bypassed (Dry A/B)"
                            isDspActive -> "DSP Live · Match Export"
                            else -> "DSP Flat (Unity Gain)"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = if (dspBypass) SonoraColors.StatusWarning else SonoraColors.TextPrimary,
                    )
                    Text(
                        text = "EQ · Ambient Bed · Fades · -14 LUFS",
                        fontSize = 9.sp,
                        color = SonoraColors.TextMuted,
                    )
                }
            }
            SelectablePill(
                label = if (dspBypass) "BYPASS" else "ACTIVE",
                selected = !dspBypass,
                accent = if (dspBypass) SonoraColors.StatusWarning else SonoraColors.AccentReactive,
                onClick = onToggleDspBypass,
            )
        }
        // Track Import Banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SonoraColors.BgSurface)
                .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.AudioFile, null, tint = SonoraColors.AccentReactive)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = a.audioFileName,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = SonoraColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatTimecode(a.durationMs)} • Local PCM/ID3",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = SonoraColors.TextMuted,
                    )
                }
            }
            Button(
                onClick = onImportAudioFile,
                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimary),
                shape = RoundedCornerShape(8.dp),
            ) { Text("Import", fontSize = 11.sp) }
        }

        PrecisionSlider(
            label = "Playback Speed",
            value = a.speed,
            defaultValue = 1.0f,
            range = 0.25f..2.5f,
            unit = "×",
            onValueChange = { onUpdate(project.copy(audio = a.copy(speed = it))) },
        )
        PrecisionSlider(
            label = "Pitch Shift",
            value = a.pitchSemitones.toFloat(),
            defaultValue = 0f,
            range = -12f..12f,
            unit = " st",
            decimals = 0,
            onValueChange = { onUpdate(project.copy(audio = a.copy(pitchSemitones = it.toInt()))) },
        )

        val durSec = (a.durationMs / 1000f).coerceAtLeast(2f)
        val trimStartSec = (a.trimStartMs / 1000f).coerceIn(0f, durSec - 1f)
        val trimEndSec = (a.trimEndMs / 1000f).coerceIn(trimStartSec + 1f, durSec)
        SectionHeader(
            title = "Trim Range (Export Clip)",
            trailing = {
                Text(
                    text = "${formatTimecode((trimStartSec * 1000).toLong())} – ${formatTimecode((trimEndSec * 1000).toLong())}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = SonoraColors.AccentReactive,
                )
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrecisionSlider(
                label = "Start",
                value = trimStartSec,
                defaultValue = 0f,
                range = 0f..(durSec - 1f),
                unit = "s",
                decimals = 0,
                onValueChange = { v ->
                    val startMs = (v * 1000L).toLong().coerceIn(0L, a.durationMs - 1000L)
                    val endMs = a.trimEndMs.coerceAtLeast(startMs + 1000L).coerceAtMost(a.durationMs)
                    onUpdate(project.copy(audio = a.copy(trimStartMs = startMs, trimEndMs = endMs)))
                },
                modifier = Modifier.weight(1f),
            )
            PrecisionSlider(
                label = "End",
                value = trimEndSec,
                defaultValue = durSec,
                range = 1f..durSec,
                unit = "s",
                decimals = 0,
                onValueChange = { v ->
                    val endMs = (v * 1000L).toLong().coerceIn(1000L, a.durationMs)
                    val startMs = a.trimStartMs.coerceAtMost(endMs - 1000L).coerceAtLeast(0L)
                    onUpdate(project.copy(audio = a.copy(trimStartMs = startMs, trimEndMs = endMs)))
                },
                modifier = Modifier.weight(1f),
            )
        }

        SectionHeader(title = "Fade Curves")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FadeCurve.entries.forEach { curve ->
                SelectablePill(
                    label = curve.label,
                    selected = a.fadeCurve == curve,
                    onClick = { onUpdate(project.copy(audio = a.copy(fadeCurve = curve))) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrecisionSlider(
                label = "Fade In",
                value = a.fadeInMs / 1000f,
                defaultValue = 1.5f,
                range = 0f..8f,
                unit = "s",
                decimals = 1,
                onValueChange = { onUpdate(project.copy(audio = a.copy(fadeInMs = (it * 1000).toLong()))) },
                modifier = Modifier.weight(1f),
            )
            PrecisionSlider(
                label = "Fade Out",
                value = a.fadeOutMs / 1000f,
                defaultValue = 2.5f,
                range = 0f..10f,
                unit = "s",
                decimals = 1,
                onValueChange = { onUpdate(project.copy(audio = a.copy(fadeOutMs = (it * 1000).toLong()))) },
                modifier = Modifier.weight(1f),
            )
        }

        SectionHeader(title = "10-Band Equalizer")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(EqPresets.presets.keys.toList()) { preset ->
                SelectablePill(
                    label = preset,
                    selected = a.eqPreset == preset,
                    accent = SonoraColors.AccentReactive,
                    onClick = {
                        onUpdate(
                            project.copy(
                                audio = a.copy(
                                    eqPreset = preset,
                                    eqBands = EqPresets.presets[preset] ?: a.eqBands,
                                ),
                            ),
                        )
                    },
                )
            }
        }
        val bandLabels = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(SonoraColors.BgCanvas)
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            a.eqBands.forEachIndexed { idx, gain ->
                val norm = ((gain + 12f) / 24f).coerceIn(0.08f, 1f)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clickable {
                            val next = a.eqBands.toMutableList()
                            next[idx] = if (gain >= 10f) -10f else (gain + 2f).coerceIn(-12f, 12f)
                            onUpdate(project.copy(audio = a.copy(eqBands = next, eqPreset = "Custom")))
                        }
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        text = if (gain >= 0f) "+${gain.toInt()}" else "${gain.toInt()}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 8.sp,
                        color = if (kotlin.math.abs(gain) > 0.1f) SonoraColors.AccentReactive else SonoraColors.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(52.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(SonoraColors.BgElevatedHigh),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((52f * norm).dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(
                                    if (dspBypass) SonoraColors.TextMuted.copy(alpha = 0.6f)
                                    else SonoraColors.AccentReactive,
                                ),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = bandLabels.getOrElse(idx) { "" },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 8.sp,
                        color = SonoraColors.TextMuted,
                    )
                }
            }
        }

        SectionHeader(title = "Ambient Texture Layer")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(NoiseType.entries) { nt ->
                SelectablePill(
                    label = nt.label,
                    selected = a.ambientNoise == nt,
                    onClick = { onUpdate(project.copy(audio = a.copy(ambientNoise = nt))) },
                )
            }
        }
        if (a.ambientNoise != NoiseType.NONE) {
            PrecisionSlider(
                label = "Texture Mix",
                value = a.ambientNoiseMix,
                defaultValue = 0.14f,
                range = 0f..0.6f,
                onValueChange = { onUpdate(project.copy(audio = a.copy(ambientNoiseMix = it))) },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Loudness Normalizer", fontSize = 13.sp, color = SonoraColors.TextPrimary)
                Text("Target -14 LUFS for YouTube / Streaming", fontSize = 10.sp, color = SonoraColors.TextMuted)
            }
            Switch(
                checked = a.normalizeLufs,
                onCheckedChange = { onUpdate(project.copy(audio = a.copy(normalizeLufs = it))) },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentReactive),
            )
        }
        OutlinedButton(
            onClick = {
                onUpdate(
                    project.copy(
                        audio = a.copy(
                            speed = 1.0f,
                            pitchSemitones = 0,
                            trimStartMs = 0L,
                            trimEndMs = a.durationMs,
                            eqPreset = "Flat",
                            eqBands = EqPresets.presets["Flat"] ?: List(10) { 0f },
                        ),
                    ),
                )
            },
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Reset Audio Adjustments & Trim", fontSize = 11.sp, color = SonoraColors.TextPrimary)
        }
    }
}

@Composable
private fun LyricLineEditorRow(
    line: LyricLine,
    isActive: Boolean,
    onTapTimestamp: () -> Unit,
    onTextChange: (String) -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) SonoraColors.AccentPrimarySoft.copy(alpha = 0.45f) else SonoraColors.BgCanvas)
            .border(
                width = 1.dp,
                color = if (isActive) SonoraColors.AccentReactive.copy(alpha = 0.55f) else SonoraColors.BorderHairline,
                shape = RoundedCornerShape(10.dp),
            )
            .padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Dedicated clickable Timestamp Pill (NOT part of literal editable text!)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .background(if (isActive) SonoraColors.AccentReactive.copy(alpha = 0.16f) else SonoraColors.BgElevated)
                .border(
                    width = 1.dp,
                    color = if (isActive) SonoraColors.AccentReactive.copy(alpha = 0.7f) else SonoraColors.BorderHairline,
                    shape = RoundedCornerShape(8.dp),
                )
                .clickable(onClick = onTapTimestamp)
                .padding(horizontal = 8.dp, vertical = 7.dp)
                .testTag("lyric_timestamp_chip"),
        ) {
            Text(
                text = formatTimecode(line.timestampMs, showMillis = true),
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                color = if (isActive) SonoraColors.AccentReactive else SonoraColors.TextSecondary,
                maxLines = 1,
            )
        }

        // Plain lyric text input — zero literal [mm:ss] brackets
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (line.text.isEmpty()) {
                Text(
                    text = "Type lyric line…",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = SonoraColors.TextMuted,
                )
            }
            BasicTextField(
                value = line.text,
                onValueChange = { updated -> onTextChange(updated.replace('\n', ' ')) },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = SonoraColors.TextPrimary,
                ),
                cursorBrush = SolidColor(SonoraColors.AccentReactive),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Remove lyric line",
                tint = SonoraColors.TextMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun LyricTimestampDialog(
    lineText: String,
    initialMs: Long,
    currentPlaybackMs: Long,
    durationMs: Long,
    hapticsEnabled: Boolean,
    onSave: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedMs by remember(initialMs) { mutableLongStateOf(initialMs.coerceIn(0L, durationMs)) }
    val haptic = LocalHapticFeedback.current

    fun adjustBy(deltaMs: Long) {
        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        selectedMs = (selectedMs + deltaMs).coerceIn(0L, durationMs)
    }

    val mins = (selectedMs / 60_000L).toInt()
    val secs = ((selectedMs % 60_000L) / 1000L).toInt()
    val tenths = ((selectedMs % 1000L) / 100L).toInt()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SonoraColors.BgElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Schedule, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(20.dp))
                Text("Set Timestamp", color = SonoraColors.TextPrimary, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = lineText,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = SonoraColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )

                // Large live timecode readout
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SonoraColors.BgCanvas)
                        .border(1.dp, SonoraColors.AccentReactive.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        text = formatTimecode(selectedMs, showMillis = true),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        color = SonoraColors.AccentReactive,
                    )
                }

                // Min / Sec / Tenths Steppers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TimeStepperColumn(
                        label = "MIN",
                        value = "%02d".format(mins),
                        onInc = { adjustBy(60_000L) },
                        onDec = { adjustBy(-60_000L) },
                    )
                    Text(":", fontFamily = JetBrainsMonoFontFamily, fontSize = 22.sp, color = SonoraColors.TextMuted)
                    TimeStepperColumn(
                        label = "SEC",
                        value = "%02d".format(secs),
                        onInc = { adjustBy(1000L) },
                        onDec = { adjustBy(-1000L) },
                    )
                    Text(".", fontFamily = JetBrainsMonoFontFamily, fontSize = 22.sp, color = SonoraColors.TextMuted)
                    TimeStepperColumn(
                        label = "10TH",
                        value = "$tenths",
                        onInc = { adjustBy(100L) },
                        onDec = { adjustBy(-100L) },
                    )
                }

                // Fine Nudge Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("-1s" to -1000L, "-0.1s" to -100L, "+0.1s" to 100L, "+1s" to 1000L).forEach { (label, delta) ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SonoraColors.BgSurface)
                                .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(8.dp))
                                .clickable { adjustBy(delta) }
                                .padding(vertical = 8.dp),
                        ) {
                            Text(
                                text = label,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = SonoraColors.TextPrimary,
                            )
                        }
                    }
                }

                // Snap to Current Playback Time
                OutlinedButton(
                    onClick = {
                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        selectedMs = currentPlaybackMs.coerceIn(0L, durationMs)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Use Current Time (${formatTimecode(currentPlaybackMs, showMillis = true)})",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = SonoraColors.AccentReactive,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedMs) },
                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimary),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("lyric_timestamp_save_button"),
            ) {
                Text("Save", color = SonoraColors.TextPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SonoraColors.TextSecondary)
            }
        },
    )
}

@Composable
private fun TimeStepperColumn(
    label: String,
    value: String,
    onInc: () -> Unit,
    onDec: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onInc) {
            Icon(Icons.Rounded.Add, "Increase $label", tint = SonoraColors.TextPrimary, modifier = Modifier.size(18.dp))
        }
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            color = SonoraColors.TextPrimary,
        )
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.sp,
            color = SonoraColors.TextMuted,
        )
        IconButton(onClick = onDec) {
            Icon(Icons.Rounded.Remove, "Decrease $label", tint = SonoraColors.TextPrimary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PasteLyricsDialog(
    durationMs: Long,
    existingCount: Int,
    onApply: (rawText: String, replaceAll: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var pasteText by remember { mutableStateOf("") }
    var replaceAll by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SonoraColors.BgElevated,
        title = {
            Text("Paste Lyrics", color = SonoraColors.TextPrimary, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste plain lines (auto-spaced up to ${formatTimecode(durationMs)}) or .LRC/.SRT text. Timestamps become clickable pills automatically.",
                    fontSize = 11.sp,
                    color = SonoraColors.TextSecondary,
                )
                OutlinedTextField(
                    value = pasteText,
                    onValueChange = { pasteText = it },
                    placeholder = { Text("Line 1\nLine 2\nLine 3…", fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .testTag("lyrics_paste_textfield"),
                )
                if (existingCount > 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectablePill(
                            label = "Replace All",
                            selected = replaceAll,
                            onClick = { replaceAll = true },
                            modifier = Modifier.weight(1f),
                        )
                        SelectablePill(
                            label = "Append",
                            selected = !replaceAll,
                            onClick = { replaceAll = false },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(pasteText, replaceAll) },
                enabled = pasteText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimary),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Apply", color = SonoraColors.TextPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SonoraColors.TextSecondary)
            }
        },
    )
}

