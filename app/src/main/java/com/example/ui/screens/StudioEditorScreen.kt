package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.FftSnapshot
import com.example.audio.WhisperModelInfo
import com.example.model.AspectRatioPreset
import com.example.model.ExportJob
import com.example.model.Keyframe
import com.example.model.KeyframeEasing
import com.example.model.ModTarget
import com.example.model.ModulationBinding
import com.example.model.PreviewQuality
import com.example.model.SonoraProject
import com.example.model.StudioTool
import com.example.model.formatTimecode
import com.example.ui.canvas.CanvasSelection
import com.example.ui.canvas.LiveStudioCanvas
import com.example.data.GifSearchState
import com.example.data.GifStickerResult
import com.example.model.StickerOverlayItem
import com.example.model.TextOverlayItem
import com.example.model.TurntableStyle
import com.example.ui.components.HypicBottomBar
import com.example.ui.components.InteractiveTimelinePanel
import com.example.ui.components.ModulationBindingDialog
import com.example.ui.sheets.AudioToolSheet
import com.example.ui.sheets.ExportQueueBanner
import com.example.ui.sheets.FxToolSheet
import com.example.ui.sheets.LayersToolSheet
import com.example.ui.sheets.LyricsToolSheet
import com.example.ui.sheets.MediaToolSheet
import com.example.ui.sheets.SpectrumToolSheet
import com.example.ui.sheets.StickerToolSheet
import com.example.ui.sheets.TextOverlayToolSheet
import com.example.ui.sheets.WidgetsToolSheet
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors

@Composable
fun StudioEditorScreen(
    project: SonoraProject,
    fft: FftSnapshot,
    isPlaying: Boolean,
    loopEnabled: Boolean,
    positionMs: Long,
    timeSec: Float,
    canUndo: Boolean,
    canRedo: Boolean,
    hapticsEnabled: Boolean,
    exportJobs: List<ExportJob> = emptyList(),
    dspBypass: Boolean = false,
    isDspActive: Boolean = false,
    previewQuality: PreviewQuality = PreviewQuality.FULL,
    whisperModelInfo: WhisperModelInfo? = null,
    isGeneratingLyrics: Boolean = false,
    onCyclePreviewQuality: () -> Unit = {},
    onToggleDspBypass: () -> Unit = {},
    onBack: () -> Unit,
    onUpdateProject: (SonoraProject) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleLoop: () -> Unit,
    onSeek: (Long) -> Unit,
    onScrubStateChange: (Boolean) -> Unit = {},
    onScrubPreview: (Long) -> Unit = {},
    onOpenExport: () -> Unit,
    onOpenExportQueue: () -> Unit = {},
    onPickBackgroundPhoto: () -> Unit,
    onPickCoverPhoto: () -> Unit,
    onImportAudioFile: () -> Unit,
    onImportLrcFile: () -> Unit,
    onExportLrcFile: () -> Unit = {},
    onExportEnhancedLrc: () -> Unit = {},
    onOpenTapToSync: () -> Unit = {},
    onImportWhisperJson: () -> Unit = {},
    onSelectWhisperModel: () -> Unit = {},
    onAlignWordsOffline: () -> Unit = {},
    onSaveTemplate: () -> Unit,
    onSaveModulation: (ModulationBinding) -> Unit,
    onRemoveModulation: (ModTarget) -> Unit,
    onAutoExtractPalette: (Int) -> Unit = {},
    onAutoSyncLyrics: () -> Unit = {},
    onGenerateSectionLyrics: () -> Unit = {},
    onSpreadLyricsEvenly: () -> Unit = {},
    onShiftAllLyrics: (Long) -> Unit = {},
    onAddKeyframe: (String, Long, Float?, KeyframeEasing) -> Keyframe? = { _, _, _, _ -> null },
    onUpdateKeyframe: (Keyframe) -> Unit = {},
    onDeleteKeyframe: (String) -> Unit = {},
    onUpdateLyricLine: (String, String, Long) -> Unit = { _, _, _ -> },
    onDeleteLyricLine: (String) -> Unit = {},
    gifSearchState: GifSearchState = GifSearchState.Idle,
    gifCaching: Boolean = false,
    onAddTextOverlay: () -> TextOverlayItem? = { null },
    onUpdateTextOverlay: (TextOverlayItem) -> Unit = {},
    onDeleteTextOverlay: (String) -> Unit = {},
    onAddEmojiSticker: (String) -> StickerOverlayItem? = { null },
    onLoadTrendingGifs: () -> Unit = {},
    onSearchGifs: (String) -> Unit = {},
    onSelectGif: (GifStickerResult, (String) -> Unit) -> Unit = { _, _ -> },
    onImportLocalSticker: () -> Unit = {},
    onUpdateSticker: (StickerOverlayItem) -> Unit = {},
    onDeleteSticker: (String) -> Unit = {},
) {
    val activeExportCount = remember(exportJobs) { exportJobs.count { it.isActive } }
    var activeTool by remember { mutableStateOf<StudioTool?>(null) }
    var mobileCategory by remember { mutableStateOf(StudioTool.SPECTRUM) }
    var externalSubToolId by remember { mutableStateOf<String?>(null) }
    var selectedTextId by remember { mutableStateOf<String?>(null) }
    var selectedStickerId by remember { mutableStateOf<String?>(null) }
    var activeLayerIndex by remember { mutableIntStateOf(0) }
    var selectedElement by remember { mutableStateOf<CanvasSelection>(CanvasSelection.None) }
    var timelineExpanded by remember { mutableStateOf(false) }
    var showGrid by remember { mutableStateOf(false) }
    var showSafeZones by remember { mutableStateOf(false) }
    var fullscreenPreview by remember { mutableStateOf(false) }
    var showRatioMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var modDialogTarget by remember { mutableStateOf<ModTarget?>(null) }

    // Decoupled scrub state so MediaPlayer polling never fights the user's finger while dragging
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(positionMs) }
    val displayPositionMs = if (isScrubbing) scrubPositionMs else positionMs
    val currentHaptic = LocalHapticFeedback.current
    var lastCrossedLyricId by remember { mutableStateOf<String?>(null) }

    fun handleScrubStart(initialMs: Long) {
        if (!isScrubbing) {
            isScrubbing = true
            onScrubStateChange(true)
            if (hapticsEnabled) currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        scrubPositionMs = initialMs
        lastCrossedLyricId = project.lyrics.lines.lastOrNull { it.timestampMs <= initialMs }?.id
    }

    fun handleScrubMove(nextMs: Long) {
        scrubPositionMs = nextMs
        val crossedId = project.lyrics.lines.lastOrNull { it.timestampMs <= nextMs }?.id
        if (crossedId != null && crossedId != lastCrossedLyricId) {
            lastCrossedLyricId = crossedId
            if (hapticsEnabled) currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onScrubPreview(nextMs)
    }

    fun handleScrubEnd(finalMs: Long) {
        scrubPositionMs = finalMs
        onSeek(finalMs)
        isScrubbing = false
        onScrubStateChange(false)
        if (hapticsEnabled) currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun handleRemoveElement(selection: CanvasSelection) {
        when (selection) {
            CanvasSelection.Background ->
                onUpdateProject(project.copy(media = project.media.copy(backgroundHidden = true)))
            CanvasSelection.Cover -> {
                if (project.widgets.turntableStyle != TurntableStyle.NONE) {
                    onUpdateProject(project.copy(widgets = project.widgets.copy(turntableStyle = TurntableStyle.NONE)))
                } else {
                    onUpdateProject(project.copy(media = project.media.copy(showCoverFrame = false)))
                }
            }
            CanvasSelection.TrackCard ->
                onUpdateProject(project.copy(widgets = project.widgets.copy(showTrackCard = false)))
            CanvasSelection.Lyrics ->
                onUpdateProject(project.copy(lyrics = project.lyrics.copy(enabled = false)))
            is CanvasSelection.Spectrum -> {
                val remaining = project.spectrumLayers.filterNot { it.id == selection.layerId }
                onUpdateProject(project.copy(spectrumLayers = remaining))
                activeLayerIndex = activeLayerIndex.coerceIn(0, (remaining.size - 1).coerceAtLeast(0))
            }
            is CanvasSelection.TextOverlay -> {
                onDeleteTextOverlay(selection.id)
                if (selectedTextId == selection.id) selectedTextId = null
            }
            is CanvasSelection.Sticker -> {
                onDeleteSticker(selection.id)
                if (selectedStickerId == selection.id) selectedStickerId = null
            }
            CanvasSelection.None -> Unit
        }
    }

    BackHandler(enabled = selectedElement != CanvasSelection.None || activeTool != null || fullscreenPreview) {
        when {
            fullscreenPreview -> fullscreenPreview = false
            selectedElement != CanvasSelection.None -> selectedElement = CanvasSelection.None
            else -> activeTool = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SonoraColors.BgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // ZONE 1: Top Utility Bar (Height ~48dp)
        if (!fullscreenPreview) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .background(SonoraColors.BgSurface)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Hub", tint = SonoraColors.TextPrimary)
                    }
                    Text(
                        text = project.name,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = SonoraColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable { showRenameDialog = true }
                            .padding(end = 6.dp),
                    )
                }

                // Aspect Ratio Quick-Switch Pill
                Box {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(SonoraColors.BgElevated)
                            .border(1.dp, SonoraColors.BorderHairline, CircleShape)
                            .clickable { showRatioMenu = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("ratio_picker_pill"),
                    ) {
                        Text(
                            text = project.aspectRatio.label,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            color = SonoraColors.AccentReactive,
                        )
                    }
                    DropdownMenu(
                        expanded = showRatioMenu,
                        onDismissRequest = { showRatioMenu = false },
                        containerColor = SonoraColors.BgElevated,
                    ) {
                        AspectRatioPreset.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "${preset.label}  ·  ${preset.platformHint}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 12.sp,
                                        color = if (preset == project.aspectRatio) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
                                    )
                                },
                                onClick = {
                                    showRatioMenu = false
                                    onUpdateProject(project.copy(aspectRatio = preset))
                                },
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onUndo, enabled = canUndo) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Undo,
                            "Undo",
                            tint = if (canUndo) SonoraColors.TextPrimary else SonoraColors.TextMuted,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(onClick = onRedo, enabled = canRedo) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Redo,
                            "Redo",
                            tint = if (canRedo) SonoraColors.TextPrimary else SonoraColors.TextMuted,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Box(contentAlignment = Alignment.Center) {
                        IconButton(
                            onClick = onOpenExportQueue,
                            modifier = Modifier.testTag("editor_export_queue_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = "Export queue",
                                tint = if (activeExportCount > 0) SonoraColors.AccentReactive else SonoraColors.TextSecondary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        if (activeExportCount > 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 6.dp, end = 6.dp)
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .background(SonoraColors.AccentPrimary),
                            ) {
                                Text(
                                    text = if (activeExportCount > 9) "9+" else activeExportCount.toString(),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 8.sp,
                                    color = SonoraColors.TextPrimary,
                                )
                            }
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(SonoraColors.AccentPrimary)
                            .clickable(onClick = onOpenExport)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("editor_export_button"),
                    ) {
                        Text(
                            text = "Export",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = SonoraColors.TextPrimary,
                        )
                    }
                }
            }
            if (activeExportCount > 0) {
                ExportQueueBanner(
                    jobs = exportJobs,
                    onClick = onOpenExportQueue,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        @Composable
        fun RenderToolSheetContent(tool: StudioTool) {
            when (tool) {
                StudioTool.MEDIA -> MediaToolSheet(
                    project = project,
                    onUpdate = onUpdateProject,
                    onPickBackgroundPhoto = onPickBackgroundPhoto,
                    onPickCoverPhoto = onPickCoverPhoto,
                )
                StudioTool.TEXT -> TextOverlayToolSheet(
                    project = project,
                    selectedTextId = selectedTextId,
                    onSelectText = { selectedTextId = it },
                    onAddText = {
                        val added = onAddTextOverlay()
                        if (added != null) selectedTextId = added.id
                    },
                    onUpdateText = onUpdateTextOverlay,
                    onDeleteText = { id ->
                        onDeleteTextOverlay(id)
                        if (selectedTextId == id) selectedTextId = null
                    },
                )
                StudioTool.STICKERS -> StickerToolSheet(
                    project = project,
                    selectedStickerId = selectedStickerId,
                    gifState = gifSearchState,
                    gifCaching = gifCaching,
                    onSelectSticker = { selectedStickerId = it },
                    onAddEmoji = { emoji ->
                        val added = onAddEmojiSticker(emoji)
                        if (added != null) selectedStickerId = added.id
                    },
                    onLoadTrendingGifs = onLoadTrendingGifs,
                    onSearchGifs = onSearchGifs,
                    onSelectGif = { gif -> onSelectGif(gif) { selectedStickerId = it } },
                    onImportLocalSticker = onImportLocalSticker,
                    onUpdateSticker = onUpdateSticker,
                    onDeleteSticker = { id ->
                        onDeleteSticker(id)
                        if (selectedStickerId == id) selectedStickerId = null
                    },
                )
                StudioTool.SPECTRUM -> SpectrumToolSheet(
                    project = project,
                    activeLayerIndex = activeLayerIndex,
                    onSelectLayerIndex = { activeLayerIndex = it },
                    onUpdate = onUpdateProject,
                    onOpenModulation = { modDialogTarget = it },
                    onAutoExtractPalette = onAutoExtractPalette,
                )
                StudioTool.FX -> FxToolSheet(
                    project = project,
                    onUpdate = onUpdateProject,
                    onOpenModulation = { modDialogTarget = it },
                )
                StudioTool.LYRICS -> LyricsToolSheet(
                    project = project,
                    positionMs = displayPositionMs,
                    isPlaying = isPlaying,
                    hapticsEnabled = hapticsEnabled,
                    whisperModelInfo = whisperModelInfo,
                    isGeneratingLyrics = isGeneratingLyrics,
                    onTogglePlay = onTogglePlay,
                    onImportLrcFile = onImportLrcFile,
                    onExportLrcFile = onExportLrcFile,
                    onExportEnhancedLrc = onExportEnhancedLrc,
                    onOpenTapToSync = onOpenTapToSync,
                    onImportWhisperJson = onImportWhisperJson,
                    onSelectWhisperModel = onSelectWhisperModel,
                    onAlignWordsOffline = onAlignWordsOffline,
                    onUpdate = onUpdateProject,
                    onAutoSyncLyrics = onAutoSyncLyrics,
                    onGenerateSectionLyrics = onGenerateSectionLyrics,
                    onSpreadLyricsEvenly = onSpreadLyricsEvenly,
                    onShiftAllLyrics = onShiftAllLyrics,
                )
                StudioTool.WIDGETS -> WidgetsToolSheet(
                    project = project,
                    onUpdate = onUpdateProject,
                    onSaveTemplate = onSaveTemplate,
                )
                StudioTool.AUDIO -> AudioToolSheet(
                    project = project,
                    dspBypass = dspBypass,
                    isDspActive = isDspActive,
                    onToggleDspBypass = onToggleDspBypass,
                    onImportAudioFile = onImportAudioFile,
                    onUpdate = onUpdateProject,
                )
                StudioTool.LAYERS -> LayersToolSheet(
                    project = project,
                    activeLayerIndex = activeLayerIndex,
                    onSelectLayerIndex = { activeLayerIndex = it },
                    onUpdate = onUpdateProject,
                )
            }
        }

        @Composable
        fun RenderCanvasAndTransport(stageModifier: Modifier) {
            Column(modifier = stageModifier) {
                // ZONE 2: Center Live GPU-Style Canvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LiveStudioCanvas(
                        project = project,
                        fft = fft,
                        positionMs = displayPositionMs,
                        timeSec = timeSec,
                        showGrid = showGrid,
                        showSafeZones = showSafeZones,
                        interactive = true,
                        hapticsEnabled = hapticsEnabled,
                        previewQuality = previewQuality,
                        isPlaying = isPlaying,
                        selectedElement = selectedElement,
                        onSelectElement = { sel ->
                            selectedElement = sel
                            when (sel) {
                                is CanvasSelection.Spectrum -> {
                                    val idx = project.spectrumLayers.indexOfFirst { it.id == sel.layerId }
                                    if (idx >= 0) activeLayerIndex = idx
                                }
                                is CanvasSelection.TextOverlay -> {
                                    selectedTextId = sel.id
                                    mobileCategory = StudioTool.TEXT
                                    externalSubToolId = "text_edit"
                                }
                                is CanvasSelection.Sticker -> {
                                    selectedStickerId = sel.id
                                    mobileCategory = StudioTool.STICKERS
                                    externalSubToolId = "stk_size"
                                }
                                else -> Unit
                            }
                        },
                        onUpdateProject = onUpdateProject,
                        onRemoveElement = ::handleRemoveElement,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Floating Canvas HUD (Top-Right)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(SonoraColors.BgGlass)
                            .border(1.dp, SonoraColors.BorderHairline, CircleShape),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = onCyclePreviewQuality)
                                .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                                .testTag("preview_quality_pill"),
                        ) {
                            Text(
                                text = previewQuality.label.uppercase(),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 9.sp,
                                color = when (previewQuality) {
                                    PreviewQuality.FULL -> SonoraColors.AccentReactive
                                    PreviewQuality.HALF -> SonoraColors.StatusWarning
                                    PreviewQuality.DRAFT -> SonoraColors.TextSecondary
                                },
                            )
                        }
                        IconButton(onClick = { showSafeZones = !showSafeZones }) {
                            Icon(
                                Icons.Rounded.CropFree,
                                "Toggle safe zones",
                                tint = if (showSafeZones) SonoraColors.StatusWarning else SonoraColors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(onClick = { showGrid = !showGrid }) {
                            Icon(
                                Icons.Outlined.GridOn,
                                "Toggle grid",
                                tint = if (showGrid) SonoraColors.AccentReactive else SonoraColors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(onClick = { fullscreenPreview = !fullscreenPreview }) {
                            Icon(
                                if (fullscreenPreview) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                "Toggle fullscreen preview",
                                tint = SonoraColors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Live FFT Telemetry Strip (Top-Left)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(SonoraColors.BgGlass)
                            .border(1.dp, SonoraColors.BorderHairline, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        MiniFftMeter(label = "SUB", level = fft.sub)
                        MiniFftMeter(label = "BAS", level = fft.bass)
                        MiniFftMeter(label = "MID", level = fft.mid)
                        MiniFftMeter(label = "HI", level = fft.high)
                    }
                }

                // ZONE 3: Transport & Collapsible Interactive Multi-Track Timeline
                if (!fullscreenPreview) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SonoraColors.BgSurface)
                            .border(width = 0.5.dp, color = SonoraColors.BorderHairline),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onTogglePlay,
                                modifier = Modifier
                                    .background(SonoraColors.AccentPrimarySoft, CircleShape)
                                    .testTag("transport_play_button"),
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    if (isPlaying) "Pause" else "Play",
                                    tint = SonoraColors.AccentPrimary,
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${formatTimecode(displayPositionMs)} / ${formatTimecode(project.audio.durationMs)}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = if (isScrubbing) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            SmoothScrubBar(
                                positionMs = displayPositionMs,
                                durationMs = project.audio.durationMs,
                                isScrubbing = isScrubbing,
                                lyricMarkersMs = project.lyrics.lines.map { it.timestampMs },
                                onScrubStart = ::handleScrubStart,
                                onScrubMove = ::handleScrubMove,
                                onScrubEnd = ::handleScrubEnd,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("transport_scrub_bar"),
                            )
                            IconButton(onClick = onToggleLoop) {
                                Icon(
                                    Icons.Rounded.Repeat,
                                    "Toggle loop",
                                    tint = if (loopEnabled) SonoraColors.AccentReactive else SonoraColors.TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(onClick = { timelineExpanded = !timelineExpanded }) {
                                Icon(
                                    if (timelineExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                    "Expand timeline",
                                    tint = SonoraColors.TextSecondary,
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = timelineExpanded,
                            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                        ) {
                            InteractiveTimelinePanel(
                                project = project,
                                positionMs = displayPositionMs,
                                isScrubbing = isScrubbing,
                                hapticsEnabled = hapticsEnabled,
                                onScrubStart = ::handleScrubStart,
                                onScrubMove = ::handleScrubMove,
                                onScrubEnd = ::handleScrubEnd,
                                onUpdateTrim = { s, e ->
                                    onUpdateProject(project.copy(audio = project.audio.copy(trimStartMs = s, trimEndMs = e)))
                                },
                                onUpdateLyric = onUpdateLyricLine,
                                onDeleteLyric = onDeleteLyricLine,
                                onAddKeyframe = onAddKeyframe,
                                onUpdateKeyframe = onUpdateKeyframe,
                                onDeleteKeyframe = onDeleteKeyframe,
                            )
                        }
                    }
                }
            }
        }

        // Adaptive Body: Side-by-side studio layout on tablets / landscape (>= 600dp), compact portrait below
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val isWide = maxWidth >= 600.dp
            if (isWide && !fullscreenPreview) {
                val inspectorTool = activeTool ?: StudioTool.SPECTRUM
                Row(modifier = Modifier.fillMaxSize()) {
                    RenderCanvasAndTransport(
                        stageModifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                    )
                    // Persistent Right Studio Inspector Pane
                    Column(
                        modifier = Modifier
                            .width(344.dp)
                            .fillMaxSize()
                            .background(SonoraColors.BgElevated)
                            .border(width = 0.5.dp, color = SonoraColors.BorderHairline),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .background(SonoraColors.BgSurface)
                                .border(0.5.dp, SonoraColors.BorderHairline)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            ToolRailItem(StudioTool.MEDIA, Icons.Outlined.PhotoLibrary, inspectorTool) { activeTool = it }
                            ToolRailItem(StudioTool.TEXT, Icons.Outlined.TextFields, inspectorTool) { activeTool = it }
                            ToolRailItem(StudioTool.STICKERS, Icons.Outlined.EmojiEmotions, inspectorTool) { activeTool = it }
                            ToolRailItem(StudioTool.SPECTRUM, Icons.Outlined.GraphicEq, inspectorTool) { activeTool = it }
                            ToolRailItem(StudioTool.FX, Icons.Outlined.AutoAwesome, inspectorTool) { activeTool = it }
                            ToolRailItem(StudioTool.LYRICS, Icons.Outlined.Subtitles, inspectorTool) { activeTool = it }
                            ToolRailItem(StudioTool.WIDGETS, Icons.Outlined.Widgets, inspectorTool) { activeTool = it }
                            ToolRailItem(StudioTool.AUDIO, Icons.Outlined.MusicNote, inspectorTool) { activeTool = it }
                            ToolRailItem(StudioTool.LAYERS, Icons.Outlined.Layers, inspectorTool) { activeTool = it }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = inspectorTool.label,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = SonoraColors.TextPrimary,
                            )
                            Text(
                                text = "INSPECTOR",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = SonoraColors.TextMuted,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp)
                                .padding(bottom = 16.dp),
                        ) {
                            RenderToolSheetContent(inspectorTool)
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    RenderCanvasAndTransport(
                        stageModifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )

                    // Mobile ONLY (< 600dp): Hypic-style dual-tier sub-category bottom bar
                    if (!fullscreenPreview) {
                        HypicBottomBar(
                            project = project,
                            activeCategory = mobileCategory,
                            onSelectCategory = { mobileCategory = it },
                            activeLayerIndex = activeLayerIndex,
                            onSelectLayerIndex = { activeLayerIndex = it },
                            selectedTextId = selectedTextId,
                            onSelectTextId = { selectedTextId = it },
                            selectedStickerId = selectedStickerId,
                            onSelectStickerId = { selectedStickerId = it },
                            gifState = gifSearchState,
                            gifCaching = gifCaching,
                            positionMs = displayPositionMs,
                            isPlaying = isPlaying,
                            hapticsEnabled = hapticsEnabled,
                            dspBypass = dspBypass,
                            isDspActive = isDspActive,
                            whisperModelInfo = whisperModelInfo,
                            isGeneratingLyrics = isGeneratingLyrics,
                            onUpdateProject = onUpdateProject,
                            onPickBackgroundPhoto = onPickBackgroundPhoto,
                            onPickCoverPhoto = onPickCoverPhoto,
                            onAddText = {
                                val added = onAddTextOverlay()
                                if (added != null) {
                                    selectedTextId = added.id
                                    selectedElement = CanvasSelection.TextOverlay(added.id)
                                }
                            },
                            onUpdateText = onUpdateTextOverlay,
                            onDeleteText = { id ->
                                onDeleteTextOverlay(id)
                                if (selectedTextId == id) selectedTextId = null
                            },
                            onAddEmoji = { emoji ->
                                val added = onAddEmojiSticker(emoji)
                                if (added != null) {
                                    selectedStickerId = added.id
                                    selectedElement = CanvasSelection.Sticker(added.id)
                                }
                            },
                            onLoadTrendingGifs = onLoadTrendingGifs,
                            onSearchGifs = onSearchGifs,
                            onSelectGif = { gif ->
                                onSelectGif(gif) { id ->
                                    selectedStickerId = id
                                    selectedElement = CanvasSelection.Sticker(id)
                                }
                            },
                            onImportLocalSticker = onImportLocalSticker,
                            onUpdateSticker = onUpdateSticker,
                            onDeleteSticker = { id ->
                                onDeleteSticker(id)
                                if (selectedStickerId == id) selectedStickerId = null
                            },
                            onOpenModulation = { modDialogTarget = it },
                            onAutoExtractPalette = onAutoExtractPalette,
                            onTogglePlay = onTogglePlay,
                            onImportAudioFile = onImportAudioFile,
                            onImportLrcFile = onImportLrcFile,
                            onExportLrcFile = onExportLrcFile,
                            onExportEnhancedLrc = onExportEnhancedLrc,
                            onOpenTapToSync = onOpenTapToSync,
                            onImportWhisperJson = onImportWhisperJson,
                            onSelectWhisperModel = onSelectWhisperModel,
                            onAlignWordsOffline = onAlignWordsOffline,
                            onAutoSyncLyrics = onAutoSyncLyrics,
                            onGenerateSectionLyrics = onGenerateSectionLyrics,
                            onSpreadLyricsEvenly = onSpreadLyricsEvenly,
                            onShiftAllLyrics = onShiftAllLyrics,
                            onSaveTemplate = onSaveTemplate,
                            onToggleDspBypass = onToggleDspBypass,
                            externalOpenSubToolId = externalSubToolId,
                            onExternalSubToolConsumed = { externalSubToolId = null },
                        )
                    }
                }
            }
        }
    }

    // Audio Modulation Binding Popover
    modDialogTarget?.let { target ->
        val existing = project.modulations.firstOrNull { it.target == target }
        ModulationBindingDialog(
            target = target,
            existing = existing,
            fft = fft,
            onSave = onSaveModulation,
            onRemove = { onRemoveModulation(target) },
            onDismiss = { modDialogTarget = null },
        )
    }

    if (showRenameDialog) {
        var newName by remember(project.name) { mutableStateOf(project.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = SonoraColors.BgElevated,
            title = { Text("Rename Session", color = SonoraColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) onUpdateProject(project.copy(name = newName.trim()))
                    showRenameDialog = false
                }) { Text("Save", color = SonoraColors.AccentPrimary) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = SonoraColors.TextSecondary) }
            },
        )
    }
}

@Composable
private fun ToolRailItem(
    tool: StudioTool,
    icon: ImageVector,
    activeTool: StudioTool?,
    onClick: (StudioTool) -> Unit,
) {
    val active = activeTool == tool
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(58.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) SonoraColors.AccentPrimarySoft else Color.Transparent)
            .clickable { onClick(tool) }
            .padding(vertical = 8.dp)
            .testTag("tool_${tool.name.lowercase()}"),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tool.label,
            tint = if (active) SonoraColors.AccentPrimary else SonoraColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = tool.label,
            fontFamily = InterFontFamily,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) SonoraColors.TextPrimary else SonoraColors.TextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun MiniFftMeter(label: String, level: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(14.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((14f * level.coerceIn(0.1f, 1f)).dp)
                    .clip(CircleShape)
                    .background(SonoraColors.AccentReactive),
            )
        }
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 8.sp,
            color = SonoraColors.TextSecondary,
        )
    }
}

@Composable
private fun SmoothScrubBar(
    positionMs: Long,
    durationMs: Long,
    isScrubbing: Boolean,
    lyricMarkersMs: List<Long>,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDur = durationMs.coerceAtLeast(1000L)
    val fraction = (positionMs.toFloat() / safeDur).coerceIn(0f, 1f)
    val density = LocalDensity.current

    val trackHeight by animateDpAsState(
        targetValue = if (isScrubbing) 7.dp else 3.5.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "scrub_track_h",
    )
    val thumbRadius by animateDpAsState(
        targetValue = if (isScrubbing) 8.5.dp else 5.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 480f),
        label = "scrub_thumb_r",
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (isScrubbing) 0.34f else 0f,
        animationSpec = spring(stiffness = 400f),
        label = "scrub_halo_a",
    )

    val latestStart by rememberUpdatedState(onScrubStart)
    val latestMove by rememberUpdatedState(onScrubMove)
    val latestEnd by rememberUpdatedState(onScrubEnd)
    val latestDur by rememberUpdatedState(safeDur)
    var dragMs by remember { mutableLongStateOf(positionMs) }

    BoxWithConstraints(
        modifier = modifier
            .height(48.dp)
            .pointerInput(safeDur) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val target = (frac * latestDur).toLong()
                    latestEnd(target)
                }
            }
            .pointerInput(safeDur) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        val frac = (startOffset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        dragMs = (frac * latestDur).toLong()
                        latestStart(dragMs)
                    },
                    onDragCancel = {
                        latestEnd(dragMs)
                    },
                    onDragEnd = {
                        latestEnd(dragMs)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        dragMs = (frac * latestDur).toLong()
                        latestMove(dragMs)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val barWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val trackHeightPx = with(density) { trackHeight.toPx() }
        val thumbRadiusPx = with(density) { thumbRadius.toPx() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val midY = size.height * 0.5f
            val padX = thumbRadiusPx.coerceAtLeast(6f)
            val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
            val thumbX = padX + fraction * usableW

            // Inactive track
            drawLine(
                color = SonoraColors.BgElevatedHigh,
                start = Offset(padX, midY),
                end = Offset(size.width - padX, midY),
                strokeWidth = trackHeightPx,
                cap = StrokeCap.Round,
            )

            // Subtle lyric marker ticks along the track
            lyricMarkersMs.forEach { markerMs ->
                val mf = (markerMs.toFloat() / safeDur).coerceIn(0f, 1f)
                val mx = padX + mf * usableW
                if (mx > thumbX + 3f) {
                    drawCircle(
                        color = Color.White.copy(alpha = if (isScrubbing) 0.42f else 0.18f),
                        radius = if (isScrubbing) 2.2f else 1.4f,
                        center = Offset(mx, midY),
                    )
                }
            }

            // Active gradient played track
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(SonoraColors.AccentPrimary, SonoraColors.AccentReactive),
                    startX = padX,
                    endX = (thumbX).coerceAtLeast(padX + 1f),
                ),
                start = Offset(padX, midY),
                end = Offset(thumbX, midY),
                strokeWidth = trackHeightPx,
                cap = StrokeCap.Round,
            )

            // Soft luminous halo ring while dragging
            if (haloAlpha > 0.01f) {
                drawCircle(
                    color = SonoraColors.AccentReactive.copy(alpha = haloAlpha),
                    radius = thumbRadiusPx * 1.9f,
                    center = Offset(thumbX, midY),
                )
            }

            // Crisp thumb knob
            drawCircle(
                color = if (isScrubbing) Color.White else SonoraColors.AccentReactive,
                radius = thumbRadiusPx,
                center = Offset(thumbX, midY),
            )
            if (isScrubbing) {
                drawCircle(
                    color = SonoraColors.AccentReactive,
                    radius = thumbRadiusPx * 0.52f,
                    center = Offset(thumbX, midY),
                )
            }
        }

        // Floating precision timecode bubble centered directly above the thumb
        if (isScrubbing) {
            val halfSpan = ((barWidthPx - with(density) { 56.dp.toPx() }) * 0.5f).coerceAtLeast(0f)
            val bubbleOffsetX = ((fraction * 2f - 1f) * halfSpan).roundToInt()
            Popup(
                alignment = Alignment.TopCenter,
                offset = IntOffset(
                    x = bubbleOffsetX,
                    y = with(density) { (-36.dp).roundToPx() },
                ),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(SonoraColors.BgElevated)
                        .border(1.dp, SonoraColors.AccentReactive.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = formatTimecode(positionMs, showMillis = true),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        color = SonoraColors.AccentReactive,
                    )
                }
            }
        }
    }
}

@Composable
private fun MultiTrackTimelinePanel(
    project: SonoraProject,
    positionMs: Long,
    isScrubbing: Boolean,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
) {
    val dur = project.audio.durationMs.coerceAtLeast(1000L)
    val playheadFrac = (positionMs.toFloat() / dur).coerceIn(0f, 1f)
    val latestStart by rememberUpdatedState(onScrubStart)
    val latestMove by rememberUpdatedState(onScrubMove)
    val latestEnd by rememberUpdatedState(onScrubEnd)
    var dragMs by remember { mutableLongStateOf(positionMs) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SonoraColors.BgCanvas)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Lane 1: Audio Waveform + Beat Markers (Smooth decoupled scrubbing!)
        TimelineLane(label = "AUDIO") {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(dur) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            latestEnd((frac * dur).toLong())
                        }
                    }
                    .pointerInput(dur) {
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                val frac = (startOffset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                dragMs = (frac * dur).toLong()
                                latestStart(dragMs)
                            },
                            onDragCancel = { latestEnd(dragMs) },
                            onDragEnd = { latestEnd(dragMs) },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                dragMs = (frac * dur).toLong()
                                latestMove(dragMs)
                            },
                        )
                    },
            ) {
                val peaks = project.audio.waveformPeaks
                val step = size.width / peaks.size.coerceAtLeast(1)
                val midY = size.height * 0.5f
                peaks.forEachIndexed { idx, p ->
                    val h = (p * size.height * 0.78f).coerceAtLeast(2f)
                    val x = idx * step + step * 0.5f
                    drawLine(
                        color = if (idx.toFloat() / peaks.size <= playheadFrac) SonoraColors.AccentReactive else Color.White.copy(alpha = 0.25f),
                        start = Offset(x, midY - h * 0.5f),
                        end = Offset(x, midY + h * 0.5f),
                        strokeWidth = (step * 0.55f).coerceAtLeast(2f),
                        cap = StrokeCap.Round,
                    )
                }
                project.audio.beatMarkersMs.take(40).forEach { bMs ->
                    val bx = (bMs.toFloat() / dur).coerceIn(0f, 1f) * size.width
                    drawCircle(SonoraColors.StatusWarning.copy(alpha = 0.7f), 2f, Offset(bx, 4f))
                }
                drawLine(
                    color = if (isScrubbing) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
                    start = Offset(playheadFrac * size.width, 0f),
                    end = Offset(playheadFrac * size.width, size.height),
                    strokeWidth = if (isScrubbing) 3f else 2f,
                )
            }
        }

        // Lane 2: Lyrics blocks
        TimelineLane(label = "LYRIC") {
            Canvas(modifier = Modifier.fillMaxSize()) {
                project.lyrics.lines.forEachIndexed { idx, line ->
                    val startX = (line.timestampMs.toFloat() / dur).coerceIn(0f, 1f) * size.width
                    val endMs = project.lyrics.lines.getOrNull(idx + 1)?.timestampMs ?: dur
                    val endX = (endMs.toFloat() / dur).coerceIn(0f, 1f) * size.width
                    drawRoundRect(
                        color = SonoraColors.AccentPrimary.copy(alpha = 0.45f),
                        topLeft = Offset(startX + 1f, 4f),
                        size = androidx.compose.ui.geometry.Size((endX - startX - 2f).coerceAtLeast(6f), size.height - 8f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
                    )
                }
                drawLine(SonoraColors.TextPrimary, Offset(playheadFrac * size.width, 0f), Offset(playheadFrac * size.width, size.height), 2f)
            }
        }

        // Lane 3: Keyframe diamonds
        TimelineLane(label = "KEYFR") {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val midY = size.height * 0.5f
                drawLine(Color.White.copy(alpha = 0.12f), Offset(0f, midY), Offset(size.width, midY), 1.5f)
                project.keyframes.forEach { kf ->
                    val kx = (kf.timeMs.toFloat() / dur).coerceIn(0f, 1f) * size.width
                    val path = Path().apply {
                        moveTo(kx, midY - 6f)
                        lineTo(kx + 6f, midY)
                        lineTo(kx, midY + 6f)
                        lineTo(kx - 6f, midY)
                        close()
                    }
                    drawPath(path, SonoraColors.AccentReactive)
                }
                drawLine(SonoraColors.TextPrimary, Offset(playheadFrac * size.width, 0f), Offset(playheadFrac * size.width, size.height), 2f)
            }
        }
    }
}

@Composable
private fun TimelineLane(label: String, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.sp,
            color = SonoraColors.TextMuted,
            modifier = Modifier.width(42.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(26.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(SonoraColors.BgSurface)
                .border(0.5.dp, SonoraColors.BorderHairline, RoundedCornerShape(6.dp)),
        ) {
            content()
        }
    }
}
