package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.BrightnessLow
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.GifBox
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LinearScale
import androidx.compose.material.icons.outlined.MovieFilter
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vignette
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.WhisperModelInfo
import com.example.data.GifSearchState
import com.example.data.GifStickerResult
import com.example.model.BundledAsset
import com.example.model.FrequencyBand
import com.example.model.GradientPalettes
import com.example.model.LayerBlendMode
import com.example.model.LutPreset
import com.example.model.LyricAnimationStyle
import com.example.model.LyricLine
import com.example.model.ModTarget
import com.example.model.NoiseType
import com.example.model.ParticleType
import com.example.model.ProgressBarStyle
import com.example.model.SonoraProject
import com.example.model.SpectrumLayer
import com.example.model.SpectrumType
import com.example.model.StickerOverlayItem
import com.example.model.StudioTool
import com.example.model.TextOverlayItem
import com.example.model.TurntableStyle
import com.example.model.formatTimecode
import com.example.ui.sheets.AudioToolSheet
import com.example.ui.sheets.BackgroundTimelineEditor
import com.example.ui.sheets.CoverAlbumArtEditor
import com.example.ui.sheets.LayersToolSheet
import com.example.ui.sheets.StickerActiveList
import com.example.ui.sheets.StickerEmojiPicker
import com.example.ui.sheets.StickerGiphyPicker
import com.example.ui.sheets.TextColorPicker
import com.example.ui.sheets.TextContentEditor
import com.example.ui.sheets.TextFontPicker
import com.example.ui.sheets.TextOverlayChipsRow
import com.example.ui.sheets.TextStyleToggles
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors
import com.example.ui.theme.SpaceGroteskFontFamily

private val MinimalSurface = Color(0xFF08090C)
private val MinimalHairline = Color(0xFF1F2229)
private val MinimalTrackInactive = Color(0xFF282C34)
private val MinimalStripBg = Color(0xFF060709)

private data class SubToolSpec(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val isActionOnly: Boolean = false,
)

private fun subToolsFor(tool: StudioTool): List<SubToolSpec> = when (tool) {
    StudioTool.MEDIA -> listOf(
        SubToolSpec("media_bg", "Background", Icons.Outlined.Image),
        SubToolSpec("media_cover", "Cover", Icons.Outlined.Album),
        SubToolSpec("media_blur", "Blur", Icons.Outlined.BlurOn),
        SubToolSpec("media_dim", "Dim", Icons.Outlined.BrightnessLow),
        SubToolSpec("media_frame", "Frame", Icons.Outlined.CropSquare),
        SubToolSpec("media_glow", "Glow", Icons.Outlined.WbSunny),
    )
    StudioTool.TEXT -> listOf(
        SubToolSpec("text_add", "Add", Icons.Rounded.Add, isActionOnly = true),
        SubToolSpec("text_edit", "Edit", Icons.Outlined.Edit),
        SubToolSpec("text_font", "Font", Icons.Outlined.TextFields),
        SubToolSpec("text_color", "Color", Icons.Outlined.FormatColorText),
        SubToolSpec("text_size", "Size", Icons.Outlined.FormatSize),
        SubToolSpec("text_style", "Style", Icons.Outlined.Style),
        SubToolSpec("text_opacity", "Opacity", Icons.Outlined.Opacity),
        SubToolSpec("text_rotate", "Rotate", Icons.Outlined.RotateRight),
    )
    StudioTool.STICKERS -> listOf(
        SubToolSpec("stk_emoji", "Emoji", Icons.Outlined.EmojiEmotions),
        SubToolSpec("stk_gif", "GIFs", Icons.Outlined.GifBox),
        SubToolSpec("stk_import", "Import", Icons.Outlined.Image, isActionOnly = true),
        SubToolSpec("stk_size", "Size", Icons.Outlined.FormatSize),
        SubToolSpec("stk_opacity", "Opacity", Icons.Outlined.Opacity),
        SubToolSpec("stk_rotate", "Rotate", Icons.Outlined.RotateRight),
    )
    StudioTool.SPECTRUM -> listOf(
        SubToolSpec("spc_engine", "Engine", Icons.Outlined.GraphicEq),
        SubToolSpec("spc_palette", "Palette", Icons.Outlined.Palette),
        SubToolSpec("spc_bars", "Bars", Icons.Outlined.Equalizer),
        SubToolSpec("spc_scale", "Scale", Icons.Outlined.ZoomIn),
        SubToolSpec("spc_glow", "Glow", Icons.Outlined.WbSunny),
        SubToolSpec("spc_band", "Band", Icons.Outlined.Tune),
        SubToolSpec("spc_blend", "Blend", Icons.Outlined.Layers),
        SubToolSpec("spc_react", "React", Icons.Rounded.SettingsInputComponent),
        SubToolSpec("spc_opacity", "Opacity", Icons.Outlined.Opacity),
    )
    StudioTool.FX -> listOf(
        SubToolSpec("fx_particles", "Particles", Icons.Rounded.AutoAwesome),
        SubToolSpec("fx_lut", "LUT", Icons.Outlined.MovieFilter),
        SubToolSpec("fx_grade", "Grade", Icons.Outlined.ColorLens),
        SubToolSpec("fx_bloom", "Bloom", Icons.Outlined.WbSunny),
        SubToolSpec("fx_shake", "Shake", Icons.Rounded.Vibration),
        SubToolSpec("fx_zoom", "Zoom", Icons.Outlined.ZoomIn),
        SubToolSpec("fx_grain", "Grain", Icons.Outlined.Grain),
        SubToolSpec("fx_vignette", "Vignette", Icons.Outlined.Vignette),
        SubToolSpec("fx_vhs", "VHS", Icons.Outlined.Waves),
    )
    StudioTool.LYRICS -> listOf(
        SubToolSpec("lyr_tapsync", "Tap-Sync", Icons.Outlined.TouchApp, isActionOnly = true),
        SubToolSpec("lyr_lines", "Lines", Icons.Outlined.Subtitles),
        SubToolSpec("lyr_style", "Style", Icons.Outlined.Style),
        SubToolSpec("lyr_size", "Size", Icons.Outlined.FormatSize),
        SubToolSpec("lyr_color", "Color", Icons.Outlined.FormatColorText),
    )
    StudioTool.WIDGETS -> listOf(
        SubToolSpec("wgt_track", "Track", Icons.Outlined.TextFields),
        SubToolSpec("wgt_deck", "Deck", Icons.Outlined.Album),
        SubToolSpec("wgt_progress", "Progress", Icons.Outlined.LinearScale),
        SubToolSpec("wgt_timer", "Timer", Icons.Outlined.Timer),
        SubToolSpec("wgt_save", "Save Tpl", Icons.Rounded.Add, isActionOnly = true),
    )
    StudioTool.AUDIO -> listOf(
        SubToolSpec("aud_import", "Import", Icons.Outlined.Image, isActionOnly = true),
        SubToolSpec("aud_speed", "Speed", Icons.Outlined.Speed),
        SubToolSpec("aud_fades", "Fades", Icons.Outlined.Waves),
        SubToolSpec("aud_eq", "10-EQ", Icons.Outlined.Equalizer),
        SubToolSpec("aud_ambient", "Ambient", Icons.Outlined.Grain),
        SubToolSpec("aud_dsp", "DSP", Icons.Outlined.Tune),
    )
    StudioTool.LAYERS -> listOf(
        SubToolSpec("lay_stack", "Stack", Icons.Outlined.Layers),
    )
}

/**
 * Hypic-inspired dual-tier mobile bottom chrome (used ONLY when maxWidth < 600.dp).
 * Tier 1 (top, collapsible): Flat edge-to-edge minimal hairline slider or focused sub-tool tray.
 * Tier 2 (middle): Horizontally scrollable sub-tool icons with crisp 1-line labels.
 * Tier 3 (bottom): Horizontally scrollable primary category text tabs with active cyan underline.
 */
@Composable
fun HypicBottomBar(
    project: SonoraProject,
    activeCategory: StudioTool,
    onSelectCategory: (StudioTool) -> Unit,
    activeLayerIndex: Int,
    onSelectLayerIndex: (Int) -> Unit,
    selectedTextId: String?,
    onSelectTextId: (String?) -> Unit,
    selectedStickerId: String?,
    onSelectStickerId: (String?) -> Unit,
    gifState: GifSearchState,
    gifCaching: Boolean,
    positionMs: Long,
    isPlaying: Boolean,
    hapticsEnabled: Boolean,
    dspBypass: Boolean,
    isDspActive: Boolean,
    whisperModelInfo: WhisperModelInfo?,
    isGeneratingLyrics: Boolean = false,
    onUpdateProject: (SonoraProject) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onPickCoverPhoto: () -> Unit,
    onAddText: () -> Unit,
    onUpdateText: (TextOverlayItem) -> Unit,
    onDeleteText: (String) -> Unit,
    onAddEmoji: (String) -> Unit,
    onLoadTrendingGifs: () -> Unit,
    onSearchGifs: (String) -> Unit,
    onSelectGif: (GifStickerResult) -> Unit,
    onImportLocalSticker: () -> Unit,
    onUpdateSticker: (StickerOverlayItem) -> Unit,
    onDeleteSticker: (String) -> Unit,
    onOpenModulation: (ModTarget) -> Unit,
    onAutoExtractPalette: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onImportAudioFile: () -> Unit,
    onImportLrcFile: () -> Unit,
    onExportLrcFile: () -> Unit,
    onExportEnhancedLrc: () -> Unit,
    onOpenTapToSync: () -> Unit,
    onImportWhisperJson: () -> Unit,
    onSelectWhisperModel: () -> Unit,
    onAlignWordsOffline: () -> Unit,
    onAutoSyncLyrics: () -> Unit,
    onGenerateSectionLyrics: () -> Unit,
    onSpreadLyricsEvenly: () -> Unit,
    onShiftAllLyrics: (Long) -> Unit,
    onSaveTemplate: () -> Unit,
    onToggleDspBypass: () -> Unit,
    externalOpenSubToolId: String? = null,
    onExternalSubToolConsumed: () -> Unit = {},
) {
    var openSubToolId by remember { mutableStateOf<String?>(null) }

    if (externalOpenSubToolId != null) {
        openSubToolId = externalOpenSubToolId
        onExternalSubToolConsumed()
    }

    val subTools = remember(activeCategory) { subToolsFor(activeCategory) }
    val activeSubTool = subTools.find { it.id == openSubToolId }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MinimalStripBg),
    ) {
        AnimatedVisibility(
            visible = activeSubTool != null,
            enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = 460f)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 460f)) + fadeOut(),
        ) {
            activeSubTool?.let { sub ->
                HypicContextualPanel(
                    subTool = sub,
                    project = project,
                    activeLayerIndex = activeLayerIndex,
                    onSelectLayerIndex = onSelectLayerIndex,
                    selectedTextId = selectedTextId,
                    onSelectTextId = onSelectTextId,
                    selectedStickerId = selectedStickerId,
                    onSelectStickerId = onSelectStickerId,
                    gifState = gifState,
                    gifCaching = gifCaching,
                    positionMs = positionMs,
                    dspBypass = dspBypass,
                    isDspActive = isDspActive,
                    isGeneratingLyrics = isGeneratingLyrics,
                    onUpdateProject = onUpdateProject,
                    onPickBackgroundPhoto = onPickBackgroundPhoto,
                    onPickCoverPhoto = onPickCoverPhoto,
                    onAddText = onAddText,
                    onUpdateText = onUpdateText,
                    onDeleteText = onDeleteText,
                    onAddEmoji = onAddEmoji,
                    onLoadTrendingGifs = onLoadTrendingGifs,
                    onSearchGifs = onSearchGifs,
                    onSelectGif = onSelectGif,
                    onImportLocalSticker = onImportLocalSticker,
                    onUpdateSticker = onUpdateSticker,
                    onDeleteSticker = onDeleteSticker,
                    onAutoExtractPalette = onAutoExtractPalette,
                    onImportAudioFile = onImportAudioFile,
                    onImportLrcFile = onImportLrcFile,
                    onAutoSyncLyrics = onAutoSyncLyrics,
                    onGenerateSectionLyrics = onGenerateSectionLyrics,
                    onSpreadLyricsEvenly = onSpreadLyricsEvenly,
                    onToggleDspBypass = onToggleDspBypass,
                    onClose = { openSubToolId = null },
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(MinimalHairline),
        )

        // TIER 2: Horizontally Scrollable Sub-Tool Icon Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MinimalStripBg)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            subTools.forEach { sub ->
                val isOpen = openSubToolId == sub.id
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .widthIn(min = 64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            when (sub.id) {
                                "text_add" -> {
                                    onAddText()
                                    openSubToolId = "text_edit"
                                }
                                "stk_import" -> onImportLocalSticker()
                                "lyr_tapsync" -> onOpenTapToSync()
                                "wgt_save" -> onSaveTemplate()
                                "aud_import" -> onImportAudioFile()
                                else -> openSubToolId = if (isOpen) null else sub.id
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("subtool_${sub.id}"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isOpen) SonoraColors.AccentReactive.copy(alpha = 0.14f) else Color.Transparent),
                    ) {
                        Icon(
                            imageVector = sub.icon,
                            contentDescription = sub.label,
                            tint = if (isOpen) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = sub.label,
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        fontWeight = if (isOpen) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isOpen) SonoraColors.AccentReactive else SonoraColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // TIER 3: Primary Category Text Tabs + Active Underline Indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MinimalStripBg)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(top = 2.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StudioTool.entries.forEach { category ->
                val selected = category == activeCategory
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable {
                            if (category != activeCategory) {
                                onSelectCategory(category)
                                openSubToolId = null
                            } else if (openSubToolId != null) {
                                openSubToolId = null
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                        .testTag("hypic_cat_${category.name.lowercase()}"),
                ) {
                    Text(
                        text = category.label,
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) SonoraColors.AccentReactive else SonoraColors.TextPrimary.copy(alpha = 0.84f),
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (selected) SonoraColors.AccentReactive else Color.Transparent),
                    )
                }
            }
        }
    }
}

@Composable
private fun HypicContextualPanel(
    subTool: SubToolSpec,
    project: SonoraProject,
    activeLayerIndex: Int,
    onSelectLayerIndex: (Int) -> Unit,
    selectedTextId: String?,
    onSelectTextId: (String?) -> Unit,
    selectedStickerId: String?,
    onSelectStickerId: (String?) -> Unit,
    gifState: GifSearchState,
    gifCaching: Boolean,
    positionMs: Long,
    dspBypass: Boolean,
    isDspActive: Boolean,
    isGeneratingLyrics: Boolean,
    onUpdateProject: (SonoraProject) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onPickCoverPhoto: () -> Unit,
    onAddText: () -> Unit,
    onUpdateText: (TextOverlayItem) -> Unit,
    onDeleteText: (String) -> Unit,
    onAddEmoji: (String) -> Unit,
    onLoadTrendingGifs: () -> Unit,
    onSearchGifs: (String) -> Unit,
    onSelectGif: (GifStickerResult) -> Unit,
    onImportLocalSticker: () -> Unit,
    onUpdateSticker: (StickerOverlayItem) -> Unit,
    onDeleteSticker: (String) -> Unit,
    onAutoExtractPalette: (Int) -> Unit,
    onImportAudioFile: () -> Unit,
    onImportLrcFile: () -> Unit,
    onAutoSyncLyrics: () -> Unit,
    onGenerateSectionLyrics: () -> Unit,
    onSpreadLyricsEvenly: () -> Unit,
    onToggleDspBypass: () -> Unit,
    onClose: () -> Unit,
) {
    val activeLayerIdx = activeLayerIndex.coerceIn(0, (project.spectrumLayers.size - 1).coerceAtLeast(0))
    val activeLayer = project.spectrumLayers.getOrNull(activeLayerIdx)
    val activeText = project.textOverlays.find { it.id == selectedTextId } ?: project.textOverlays.firstOrNull()
    val activeSticker = project.stickers.find { it.id == selectedStickerId } ?: project.stickers.firstOrNull()

    fun updateActiveLayer(transform: (SpectrumLayer) -> SpectrumLayer) {
        if (activeLayer == null) return
        onUpdateProject(
            project.copy(
                spectrumLayers = project.spectrumLayers.mapIndexed { i, l -> if (i == activeLayerIdx) transform(l) else l },
            ),
        )
    }

    val isSingleSlider = subTool.id in setOf(
        "media_blur", "media_dim", "text_size", "text_opacity", "text_rotate",
        "spc_bars", "spc_scale", "spc_glow", "spc_react", "spc_opacity",
        "fx_bloom", "fx_shake", "fx_zoom", "fx_grain", "fx_vignette", "fx_vhs",
        "lyr_size", "aud_speed",
    )

    val isRichTray = subTool.id in setOf(
        "media_bg", "media_cover", "text_edit", "stk_emoji", "stk_gif",
        "spc_engine", "spc_palette", "fx_lut", "fx_grade", "lyr_lines",
        "wgt_track", "aud_eq", "lay_stack",
    )

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = Color(0xFF060709),
        checkedTrackColor = SonoraColors.AccentReactive,
        uncheckedThumbColor = SonoraColors.TextSecondary,
        uncheckedTrackColor = MinimalTrackInactive,
        uncheckedBorderColor = MinimalHairline,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isRichTray) Modifier.heightIn(max = 264.dp) else Modifier)
            .background(MinimalSurface),
    ) {
        // Flat hairline top divider (no rounded sheet corners)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(MinimalHairline),
        )

        if (!isSingleSlider) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = subTool.label,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = SonoraColors.TextSecondary,
                )
                IconButton(onClick = onClose, modifier = Modifier.testTag("hypic_panel_done_btn")) {
                    Icon(Icons.Rounded.Check, "Done", tint = SonoraColors.AccentReactive, modifier = Modifier.size(18.dp))
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isRichTray) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = if (isSingleSlider) 8.dp else 14.dp)
                .padding(vertical = if (isSingleSlider) 4.dp else 0.dp)
                .padding(bottom = if (isSingleSlider) 4.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (subTool.id) {
                // --- MEDIA ---
                "media_bg" -> BackgroundTimelineEditor(
                    project = project,
                    onUpdate = onUpdateProject,
                    onAddBackgroundMedia = onPickBackgroundPhoto,
                    compact = true,
                )
                "media_cover" -> CoverAlbumArtEditor(
                    project = project,
                    onUpdate = onUpdateProject,
                    onPickCoverPhoto = onPickCoverPhoto,
                )
                "media_blur" -> SingleSliderControl(
                    label = "Blur",
                    value = project.media.backgroundBlur,
                    range = 0f..1f,
                    valueLabel = "${(project.media.backgroundBlur * 100).toInt()}%",
                    onReset = { onUpdateProject(project.copy(media = project.media.copy(backgroundBlur = 0.32f))) },
                    onChange = { onUpdateProject(project.copy(media = project.media.copy(backgroundBlur = it))) },
                )
                "media_dim" -> SingleSliderControl(
                    label = "Dim",
                    value = project.media.backgroundDim,
                    range = 0f..0.85f,
                    valueLabel = "${(project.media.backgroundDim * 100).toInt()}%",
                    onReset = { onUpdateProject(project.copy(media = project.media.copy(backgroundDim = 0.38f))) },
                    onChange = { onUpdateProject(project.copy(media = project.media.copy(backgroundDim = it))) },
                )
                "media_frame" -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Show Cover Frame", fontSize = 12.sp, color = SonoraColors.TextPrimary)
                        Switch(
                            checked = project.media.showCoverFrame,
                            onCheckedChange = { onUpdateProject(project.copy(media = project.media.copy(showCoverFrame = it))) },
                            colors = switchColors,
                        )
                    }
                    SingleSliderControl(
                        label = "Radius",
                        value = project.media.coverCornerRadius,
                        range = 0f..80f,
                        valueLabel = "${project.media.coverCornerRadius.toInt()}dp",
                        onReset = { onUpdateProject(project.copy(media = project.media.copy(coverCornerRadius = 24f))) },
                        onChange = { onUpdateProject(project.copy(media = project.media.copy(coverCornerRadius = it))) },
                    )
                }
                "media_glow" -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Ambient Center Glow", fontSize = 12.sp, color = SonoraColors.TextPrimary)
                    Switch(
                        checked = project.media.ambientGlowEnabled,
                        onCheckedChange = { onUpdateProject(project.copy(media = project.media.copy(ambientGlowEnabled = it))) },
                        colors = switchColors,
                    )
                }

                // --- TEXT ---
                "text_edit" -> {
                    if (project.textOverlays.isEmpty()) {
                        Button(
                            onClick = onAddText,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SonoraColors.AccentReactive,
                                contentColor = Color(0xFF060709),
                            ),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add First Text", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        TextOverlayChipsRow(project.textOverlays, activeText?.id, onSelectTextId, onDeleteText)
                        if (activeText != null) TextContentEditor(activeText, onUpdateText)
                    }
                }
                "text_font" -> if (activeText != null) TextFontPicker(activeText, onUpdateText) else NeedTextHint(onAddText)
                "text_color" -> if (activeText != null) TextColorPicker(activeText, onUpdateText) else NeedTextHint(onAddText)
                "text_style" -> if (activeText != null) TextStyleToggles(activeText, onUpdateText) else NeedTextHint(onAddText)
                "text_size" -> if (activeText != null) SingleSliderControl(
                    label = "Size",
                    value = activeText.fontSizeSp,
                    range = 12f..64f,
                    valueLabel = "${activeText.fontSizeSp.toInt()}sp",
                    onReset = { onUpdateText(activeText.copy(fontSizeSp = 26f)) },
                    onChange = { onUpdateText(activeText.copy(fontSizeSp = it)) },
                ) else NeedTextHint(onAddText)
                "text_opacity" -> if (activeText != null) SingleSliderControl(
                    label = "Opacity",
                    value = activeText.opacity,
                    range = 0.1f..1f,
                    valueLabel = "${(activeText.opacity * 100).toInt()}%",
                    onReset = { onUpdateText(activeText.copy(opacity = 1f)) },
                    onChange = { onUpdateText(activeText.copy(opacity = it)) },
                ) else NeedTextHint(onAddText)
                "text_rotate" -> if (activeText != null) SingleSliderControl(
                    label = "Rotate",
                    value = activeText.rotationDeg,
                    range = -180f..180f,
                    valueLabel = "${activeText.rotationDeg.toInt()}°",
                    onReset = { onUpdateText(activeText.copy(rotationDeg = 0f)) },
                    onChange = { onUpdateText(activeText.copy(rotationDeg = it)) },
                ) else NeedTextHint(onAddText)

                // --- STICKERS ---
                "stk_emoji" -> StickerEmojiPicker(onPickEmoji = onAddEmoji)
                "stk_gif" -> StickerGiphyPicker(
                    state = gifState,
                    isCaching = gifCaching,
                    onLoadTrending = onLoadTrendingGifs,
                    onSearch = onSearchGifs,
                    onSelectGif = onSelectGif,
                    onImportLocal = onImportLocalSticker,
                )
                "stk_size" -> if (activeSticker != null) {
                    StickerActiveList(project.stickers, activeSticker.id, onSelectStickerId, onDeleteSticker)
                    SingleSliderControl(
                        label = "Size",
                        value = activeSticker.scale,
                        range = 0.35f..2.6f,
                        valueLabel = "%.2fx".format(activeSticker.scale),
                        onReset = { onUpdateSticker(activeSticker.copy(scale = 1f)) },
                        onChange = { onUpdateSticker(activeSticker.copy(scale = it)) },
                    )
                } else NeedStickerHint()
                "stk_opacity" -> if (activeSticker != null) {
                    StickerActiveList(project.stickers, activeSticker.id, onSelectStickerId, onDeleteSticker)
                    SingleSliderControl(
                        label = "Opacity",
                        value = activeSticker.opacity,
                        range = 0.1f..1f,
                        valueLabel = "${(activeSticker.opacity * 100).toInt()}%",
                        onReset = { onUpdateSticker(activeSticker.copy(opacity = 1f)) },
                        onChange = { onUpdateSticker(activeSticker.copy(opacity = it)) },
                    )
                } else NeedStickerHint()
                "stk_rotate" -> if (activeSticker != null) {
                    StickerActiveList(project.stickers, activeSticker.id, onSelectStickerId, onDeleteSticker)
                    SingleSliderControl(
                        label = "Rotate",
                        value = activeSticker.rotationDeg,
                        range = -180f..180f,
                        valueLabel = "${activeSticker.rotationDeg.toInt()}°",
                        onReset = { onUpdateSticker(activeSticker.copy(rotationDeg = 0f)) },
                        onChange = { onUpdateSticker(activeSticker.copy(rotationDeg = it)) },
                    )
                } else NeedStickerHint()

                // --- SPECTRUM ---
                "spc_engine" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SpectrumType.entries) { type ->
                        SelectablePill(
                            label = type.label,
                            selected = activeLayer?.type == type,
                            accent = SonoraColors.AccentReactive,
                            onClick = { updateActiveLayer { it.copy(type = type) } },
                        )
                    }
                }
                "spc_palette" -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(GradientPalettes.presets) { (name, pair) ->
                            SelectablePill(
                                label = name,
                                selected = activeLayer?.startColorHex == pair.first && activeLayer.endColorHex == pair.second,
                                accent = SonoraColors.AccentReactive,
                                onClick = { updateActiveLayer { it.copy(startColorHex = pair.first, endColorHex = pair.second) } },
                            )
                        }
                    }
                    OutlinedButton(onClick = { onAutoExtractPalette(activeLayerIdx) }, shape = RoundedCornerShape(8.dp)) {
                        Text("Auto-Extract from Cover Art", fontSize = 11.sp, color = SonoraColors.AccentReactive)
                    }
                }
                "spc_bars" -> activeLayer?.let { l ->
                    SingleSliderControl(
                        label = "Bars",
                        value = l.barCount.toFloat(),
                        range = 16f..128f,
                        valueLabel = "${l.barCount}",
                        onReset = { updateActiveLayer { it.copy(barCount = 56) } },
                        onChange = { v -> updateActiveLayer { it.copy(barCount = v.toInt()) } },
                    )
                }
                "spc_scale" -> activeLayer?.let { l ->
                    SingleSliderControl(
                        label = "Scale",
                        value = l.scale,
                        range = 0.4f..1.8f,
                        valueLabel = "%.2fx".format(l.scale),
                        onReset = { updateActiveLayer { it.copy(scale = 1.0f) } },
                        onChange = { v -> updateActiveLayer { it.copy(scale = v) } },
                    )
                }
                "spc_glow" -> activeLayer?.let { l ->
                    SingleSliderControl(
                        label = "Glow",
                        value = l.glowIntensity,
                        range = 0f..1f,
                        valueLabel = "${(l.glowIntensity * 100).toInt()}%",
                        onReset = { updateActiveLayer { it.copy(glowIntensity = 0.65f) } },
                        onChange = { v -> updateActiveLayer { it.copy(glowIntensity = v) } },
                    )
                }
                "spc_band" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FrequencyBand.entries) { band ->
                        SelectablePill(
                            label = "${band.label} (${band.hzRange})",
                            selected = activeLayer?.reactiveBand == band,
                            accent = SonoraColors.AccentReactive,
                            onClick = { updateActiveLayer { it.copy(reactiveBand = band) } },
                        )
                    }
                }
                "spc_blend" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LayerBlendMode.entries) { mode ->
                        SelectablePill(
                            label = mode.label,
                            selected = activeLayer?.blendMode == mode,
                            accent = SonoraColors.AccentReactive,
                            onClick = { updateActiveLayer { it.copy(blendMode = mode) } },
                        )
                    }
                }
                "spc_react" -> activeLayer?.let { l ->
                    SingleSliderControl(
                        label = "React",
                        value = l.reactivity,
                        range = 0.1f..1.5f,
                        valueLabel = "${(l.reactivity * 100).toInt()}%",
                        onReset = { updateActiveLayer { it.copy(reactivity = 0.85f) } },
                        onChange = { v -> updateActiveLayer { it.copy(reactivity = v) } },
                    )
                }
                "spc_opacity" -> activeLayer?.let { l ->
                    SingleSliderControl(
                        label = "Opacity",
                        value = l.opacity,
                        range = 0.1f..1f,
                        valueLabel = "${(l.opacity * 100).toInt()}%",
                        onReset = { updateActiveLayer { it.copy(opacity = 0.95f) } },
                        onChange = { v -> updateActiveLayer { it.copy(opacity = v) } },
                    )
                }

                // --- FX ---
                "fx_particles" -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ParticleType.entries) { pt ->
                            SelectablePill(
                                label = pt.label,
                                selected = project.fx.particleType == pt,
                                accent = SonoraColors.AccentReactive,
                                onClick = { onUpdateProject(project.copy(fx = project.fx.copy(particleType = pt))) },
                            )
                        }
                    }
                    if (project.fx.particleType != ParticleType.NONE) {
                        SingleSliderControl(
                            label = "Density",
                            value = project.fx.particleDensity,
                            range = 0f..1f,
                            valueLabel = "${(project.fx.particleDensity * 100).toInt()}%",
                            onReset = { onUpdateProject(project.copy(fx = project.fx.copy(particleDensity = 0.55f))) },
                            onChange = { onUpdateProject(project.copy(fx = project.fx.copy(particleDensity = it))) },
                        )
                    }
                }
                "fx_lut" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LutPreset.entries) { lut ->
                        SelectablePill(
                            label = lut.label,
                            selected = project.fx.lutPreset == lut,
                            accent = SonoraColors.AccentReactive,
                            onClick = { onUpdateProject(project.copy(fx = project.fx.copy(lutPreset = lut))) },
                        )
                    }
                }
                "fx_grade" -> {
                    SingleSliderControl(
                        label = "Exposure",
                        value = project.fx.exposure,
                        range = -1f..1f,
                        valueLabel = "%+.2f".format(project.fx.exposure),
                        onReset = { onUpdateProject(project.copy(fx = project.fx.copy(exposure = 0f))) },
                        onChange = { onUpdateProject(project.copy(fx = project.fx.copy(exposure = it))) },
                    )
                    SingleSliderControl(
                        label = "Contrast",
                        value = project.fx.contrast,
                        range = 0.5f..1.8f,
                        valueLabel = "%.2f".format(project.fx.contrast),
                        onReset = { onUpdateProject(project.copy(fx = project.fx.copy(contrast = 1f))) },
                        onChange = { onUpdateProject(project.copy(fx = project.fx.copy(contrast = it))) },
                    )
                    SingleSliderControl(
                        label = "Saturation",
                        value = project.fx.saturation,
                        range = 0f..2f,
                        valueLabel = "%.2f".format(project.fx.saturation),
                        onReset = { onUpdateProject(project.copy(fx = project.fx.copy(saturation = 1f))) },
                        onChange = { onUpdateProject(project.copy(fx = project.fx.copy(saturation = it))) },
                    )
                    SingleSliderControl(
                        label = "Temp",
                        value = project.fx.temperature,
                        range = -1f..1f,
                        valueLabel = "%+.2f".format(project.fx.temperature),
                        onReset = { onUpdateProject(project.copy(fx = project.fx.copy(temperature = 0f))) },
                        onChange = { onUpdateProject(project.copy(fx = project.fx.copy(temperature = it))) },
                    )
                }
                "fx_bloom" -> SingleSliderControl(
                    label = "Bloom",
                    value = project.fx.bloom,
                    range = 0f..1f,
                    valueLabel = "${(project.fx.bloom * 100).toInt()}%",
                    onReset = { onUpdateProject(project.copy(fx = project.fx.copy(bloom = 0.55f))) },
                    onChange = { onUpdateProject(project.copy(fx = project.fx.copy(bloom = it))) },
                )
                "fx_shake" -> SingleSliderControl(
                    label = "Shake",
                    value = project.fx.cameraShake,
                    range = 0f..1f,
                    valueLabel = "${(project.fx.cameraShake * 100).toInt()}%",
                    onReset = { onUpdateProject(project.copy(fx = project.fx.copy(cameraShake = 0.18f))) },
                    onChange = { onUpdateProject(project.copy(fx = project.fx.copy(cameraShake = it))) },
                )
                "fx_zoom" -> SingleSliderControl(
                    label = "Zoom",
                    value = project.fx.beatZoom,
                    range = 0f..1f,
                    valueLabel = "${(project.fx.beatZoom * 100).toInt()}%",
                    onReset = { onUpdateProject(project.copy(fx = project.fx.copy(beatZoom = 0.25f))) },
                    onChange = { onUpdateProject(project.copy(fx = project.fx.copy(beatZoom = it))) },
                )
                "fx_grain" -> SingleSliderControl(
                    label = "Grain",
                    value = project.fx.filmGrain,
                    range = 0f..1f,
                    valueLabel = "${(project.fx.filmGrain * 100).toInt()}%",
                    onReset = { onUpdateProject(project.copy(fx = project.fx.copy(filmGrain = 0.16f))) },
                    onChange = { onUpdateProject(project.copy(fx = project.fx.copy(filmGrain = it))) },
                )
                "fx_vignette" -> SingleSliderControl(
                    label = "Vignette",
                    value = project.fx.vignette,
                    range = 0f..1f,
                    valueLabel = "${(project.fx.vignette * 100).toInt()}%",
                    onReset = { onUpdateProject(project.copy(fx = project.fx.copy(vignette = 0.42f))) },
                    onChange = { onUpdateProject(project.copy(fx = project.fx.copy(vignette = it))) },
                )
                "fx_vhs" -> SingleSliderControl(
                    label = "VHS",
                    value = project.fx.vhsScanlines,
                    range = 0f..1f,
                    valueLabel = "${(project.fx.vhsScanlines * 100).toInt()}%",
                    onReset = { onUpdateProject(project.copy(fx = project.fx.copy(vhsScanlines = 0f))) },
                    onChange = { onUpdateProject(project.copy(fx = project.fx.copy(vhsScanlines = it))) },
                )

                // --- LYRICS (streamlined: no duplicate Style/Font/Size/Color buttons) ---
                "lyr_style" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LyricAnimationStyle.entries) { style ->
                        SelectablePill(
                            label = style.label,
                            selected = project.lyrics.animation == style,
                            accent = SonoraColors.AccentReactive,
                            onClick = { onUpdateProject(project.copy(lyrics = project.lyrics.copy(animation = style))) },
                        )
                    }
                }
                "lyr_size" -> SingleSliderControl(
                    label = "Size",
                    value = project.lyrics.fontSizeSp,
                    range = 14f..42f,
                    valueLabel = "${project.lyrics.fontSizeSp.toInt()}sp",
                    onReset = { onUpdateProject(project.copy(lyrics = project.lyrics.copy(fontSizeSp = 22f))) },
                    onChange = { onUpdateProject(project.copy(lyrics = project.lyrics.copy(fontSizeSp = it))) },
                )
                "lyr_color" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SelectablePill(
                        label = "Pill BG",
                        selected = project.lyrics.showPillBackground,
                        accent = SonoraColors.AccentReactive,
                        onClick = { onUpdateProject(project.copy(lyrics = project.lyrics.copy(showPillBackground = !project.lyrics.showPillBackground))) },
                    )
                    SelectablePill(
                        label = "Shadow",
                        selected = project.lyrics.dropShadow,
                        accent = SonoraColors.AccentReactive,
                        onClick = { onUpdateProject(project.copy(lyrics = project.lyrics.copy(dropShadow = !project.lyrics.dropShadow))) },
                    )
                    SelectablePill(
                        label = "Word Karaoke",
                        selected = project.lyrics.wordLevelKaraoke,
                        accent = SonoraColors.AccentReactive,
                        onClick = { onUpdateProject(project.copy(lyrics = project.lyrics.copy(wordLevelKaraoke = !project.lyrics.wordLevelKaraoke))) },
                    )
                }
                "lyr_lines" -> MinimalLyricsLinesPanel(
                    project = project,
                    positionMs = positionMs,
                    isGeneratingLyrics = isGeneratingLyrics,
                    onUpdateProject = onUpdateProject,
                    onImportLrcFile = onImportLrcFile,
                    onAutoSyncLyrics = onAutoSyncLyrics,
                    onGenerateSectionLyrics = onGenerateSectionLyrics,
                    onSpreadLyricsEvenly = onSpreadLyricsEvenly,
                )

                // --- WIDGETS ---
                "wgt_track" -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Show Track Info Card", fontSize = 12.sp, color = SonoraColors.TextPrimary)
                    Switch(
                        checked = project.widgets.showTrackCard,
                        onCheckedChange = { onUpdateProject(project.copy(widgets = project.widgets.copy(showTrackCard = it))) },
                        colors = switchColors,
                    )
                }
                "wgt_deck" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TurntableStyle.entries) { style ->
                        SelectablePill(
                            label = style.label,
                            selected = project.widgets.turntableStyle == style,
                            accent = SonoraColors.AccentReactive,
                            onClick = { onUpdateProject(project.copy(widgets = project.widgets.copy(turntableStyle = style))) },
                        )
                    }
                }
                "wgt_progress" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ProgressBarStyle.entries) { style ->
                        SelectablePill(
                            label = style.label,
                            selected = project.widgets.progressBarStyle == style,
                            accent = SonoraColors.AccentReactive,
                            onClick = { onUpdateProject(project.copy(widgets = project.widgets.copy(progressBarStyle = style))) },
                        )
                    }
                }
                "wgt_timer" -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SelectablePill(
                        label = "Show Timer",
                        selected = project.widgets.showTimer,
                        accent = SonoraColors.AccentReactive,
                        onClick = { onUpdateProject(project.copy(widgets = project.widgets.copy(showTimer = !project.widgets.showTimer))) },
                    )
                    SelectablePill(
                        label = "Remaining",
                        selected = project.widgets.showRemainingTime,
                        accent = SonoraColors.AccentReactive,
                        onClick = { onUpdateProject(project.copy(widgets = project.widgets.copy(showRemainingTime = !project.widgets.showRemainingTime))) },
                    )
                    SelectablePill(
                        label = "Watermark",
                        selected = project.widgets.showWatermark,
                        accent = SonoraColors.AccentReactive,
                        onClick = { onUpdateProject(project.copy(widgets = project.widgets.copy(showWatermark = !project.widgets.showWatermark))) },
                    )
                }

                // --- AUDIO ---
                "aud_speed" -> SingleSliderControl(
                    label = "Speed",
                    value = project.audio.speed,
                    range = 0.5f..2.0f,
                    valueLabel = "%.2fx".format(project.audio.speed),
                    onReset = { onUpdateProject(project.copy(audio = project.audio.copy(speed = 1f))) },
                    onChange = { onUpdateProject(project.copy(audio = project.audio.copy(speed = it))) },
                )
                "aud_fades" -> {
                    SingleSliderControl(
                        label = "Fade In",
                        value = project.audio.fadeInMs.toFloat(),
                        range = 0f..8000f,
                        valueLabel = "%.1fs".format(project.audio.fadeInMs / 1000f),
                        onReset = { onUpdateProject(project.copy(audio = project.audio.copy(fadeInMs = 1500L))) },
                        onChange = { onUpdateProject(project.copy(audio = project.audio.copy(fadeInMs = it.toLong()))) },
                    )
                    SingleSliderControl(
                        label = "Fade Out",
                        value = project.audio.fadeOutMs.toFloat(),
                        range = 0f..8000f,
                        valueLabel = "%.1fs".format(project.audio.fadeOutMs / 1000f),
                        onReset = { onUpdateProject(project.copy(audio = project.audio.copy(fadeOutMs = 2500L))) },
                        onChange = { onUpdateProject(project.copy(audio = project.audio.copy(fadeOutMs = it.toLong()))) },
                    )
                }
                "aud_eq" -> AudioToolSheet(
                    project = project,
                    dspBypass = dspBypass,
                    isDspActive = isDspActive,
                    onToggleDspBypass = onToggleDspBypass,
                    onImportAudioFile = onImportAudioFile,
                    onUpdate = onUpdateProject,
                )
                "aud_ambient" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(NoiseType.entries) { nt ->
                        SelectablePill(
                            label = nt.label,
                            selected = project.audio.ambientNoise == nt,
                            accent = SonoraColors.AccentReactive,
                            onClick = { onUpdateProject(project.copy(audio = project.audio.copy(ambientNoise = nt))) },
                        )
                    }
                }
                "aud_dsp" -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (dspBypass) "DSP Bypassed" else "Live DSP Active",
                        fontSize = 12.sp,
                        color = if (dspBypass) SonoraColors.TextSecondary else SonoraColors.AccentReactive,
                    )
                    Switch(
                        checked = !dspBypass,
                        onCheckedChange = { onToggleDspBypass() },
                        colors = switchColors,
                    )
                }

                // --- LAYERS ---
                "lay_stack" -> LayersToolSheet(
                    project = project,
                    activeLayerIndex = activeLayerIndex,
                    onSelectLayerIndex = onSelectLayerIndex,
                    onUpdate = onUpdateProject,
                )
            }
        }
    }
}

/**
 * Focused, clutter-free mobile Lyrics Lines panel.
 * Only shows actions for creating/editing/importing/timing lyric lines — no repeated Style/Font/Size/Color buttons.
 */
@Composable
private fun MinimalLyricsLinesPanel(
    project: SonoraProject,
    positionMs: Long,
    isGeneratingLyrics: Boolean,
    onUpdateProject: (SonoraProject) -> Unit,
    onImportLrcFile: () -> Unit,
    onAutoSyncLyrics: () -> Unit,
    onGenerateSectionLyrics: () -> Unit,
    onSpreadLyricsEvenly: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                SelectablePill(
                    label = "+ Line",
                    selected = false,
                    accent = SonoraColors.AccentReactive,
                    testTag = "hypic_lyrics_add_line",
                    onClick = {
                        val next = LyricLine(timestampMs = positionMs, text = "")
                        onUpdateProject(
                            project.copy(
                                lyrics = project.lyrics.copy(
                                    lines = (project.lyrics.lines + next).sortedBy { it.timestampMs },
                                    enabled = true,
                                ),
                            ),
                        )
                    },
                )
            }
            item {
                SelectablePill(
                    label = if (isGeneratingLyrics) "Transcribing..." else "Auto Lyrics",
                    selected = isGeneratingLyrics,
                    accent = SonoraColors.AccentReactive,
                    testTag = "hypic_lyrics_auto_btn",
                    onClick = { if (!isGeneratingLyrics) onGenerateSectionLyrics() },
                )
            }
            item {
                SelectablePill(
                    label = "Sync",
                    selected = false,
                    accent = SonoraColors.AccentReactive,
                    testTag = "hypic_lyrics_sync_btn",
                    onClick = onAutoSyncLyrics,
                )
            }
            item {
                SelectablePill(
                    label = "Import",
                    selected = false,
                    accent = SonoraColors.AccentReactive,
                    testTag = "hypic_lyrics_import_btn",
                    onClick = onImportLrcFile,
                )
            }
            item {
                SelectablePill(
                    label = "Spread",
                    selected = false,
                    accent = SonoraColors.AccentReactive,
                    testTag = "hypic_lyrics_spread_btn",
                    onClick = onSpreadLyricsEvenly,
                )
            }
        }

        if (project.lyrics.lines.isEmpty()) {
            Text(
                text = "No lyric lines yet. Tap Auto Lyrics, Import, or + Line.",
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = SonoraColors.TextMuted,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        } else {
            project.lyrics.lines.forEach { line ->
                key(line.id) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(MinimalTrackInactive)
                                .clickable {
                                    val updated = project.lyrics.lines.map {
                                        if (it.id == line.id) it.copy(timestampMs = positionMs) else it
                                    }.sortedBy { it.timestampMs }
                                    onUpdateProject(project.copy(lyrics = project.lyrics.copy(lines = updated)))
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = formatTimecode(line.timestampMs),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = SonoraColors.AccentReactive,
                            )
                        }
                        OutlinedTextField(
                            value = line.text,
                            onValueChange = { nextText ->
                                val updated = project.lyrics.lines.map {
                                    if (it.id == line.id) it.copy(text = nextText) else it
                                }
                                onUpdateProject(project.copy(lyrics = project.lyrics.copy(lines = updated)))
                            },
                            singleLine = true,
                            placeholder = { Text("Lyric line...", fontSize = 12.sp, color = SonoraColors.TextMuted) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SonoraColors.AccentReactive,
                                unfocusedBorderColor = MinimalHairline,
                                focusedTextColor = SonoraColors.TextPrimary,
                                unfocusedTextColor = SonoraColors.TextPrimary,
                                cursorColor = SonoraColors.AccentReactive,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                val remaining = project.lyrics.lines.filterNot { it.id == line.id }
                                onUpdateProject(project.copy(lyrics = project.lyrics.copy(lines = remaining)))
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete lyric line",
                                tint = SonoraColors.TextMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Ultra-minimal single-row hairline slider matching the dark obsidian + cyan mobile bar.
 */
@Composable
private fun SingleSliderControl(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onReset: () -> Unit,
    onChange: (Float) -> Unit,
) {
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-4f)
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val latestOnChange by rememberUpdatedState(onChange)
    val latestRange by rememberUpdatedState(range)
    var isDragging by remember { mutableStateOf(false) }

    fun emitAtX(xPx: Float) {
        val nextFrac = (xPx / trackWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val r = latestRange
        latestOnChange(r.start + nextFrac * (r.endInclusive - r.start))
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(end = 6.dp),
    ) {
        IconButton(onClick = onReset) {
            Icon(
                imageVector = Icons.Rounded.RestartAlt,
                contentDescription = "Reset $label",
                tint = SonoraColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = SonoraColors.TextSecondary,
            maxLines = 1,
            modifier = Modifier.width(56.dp),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat() }
                .pointerInput(Unit) {
                    detectTapGestures { offset -> emitAtX(offset.x) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            emitAtX(offset.x)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            emitAtX(change.position.x)
                        },
                    )
                },
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp),
            ) {
                val pad = 7.dp.toPx()
                val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
                val cy = size.height / 2f
                val startX = pad
                val endX = size.width - pad
                val thumbX = startX + usableW * fraction

                drawLine(
                    color = MinimalTrackInactive,
                    start = Offset(startX, cy),
                    end = Offset(endX, cy),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = SonoraColors.AccentReactive,
                    start = Offset(startX, cy),
                    end = Offset(thumbX, cy),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                if (isDragging) {
                    drawCircle(
                        color = SonoraColors.AccentReactive.copy(alpha = 0.24f),
                        radius = 10.dp.toPx(),
                        center = Offset(thumbX, cy),
                    )
                }
                drawCircle(
                    color = Color.White,
                    radius = if (isDragging) 6.dp.toPx() else 5.dp.toPx(),
                    center = Offset(thumbX, cy),
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = valueLabel,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = if (isDragging) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
    }
}

@Composable
private fun NeedTextHint(onAddText: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("Add a text overlay first to style it.", fontSize = 12.sp, color = SonoraColors.TextSecondary)
        Button(
            onClick = onAddText,
            colors = ButtonDefaults.buttonColors(
                containerColor = SonoraColors.AccentReactive,
                contentColor = Color(0xFF060709),
            ),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text("+ Add", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun NeedStickerHint() {
    Text(
        text = "Pick an emoji, GIF, or local image first to adjust it.",
        fontSize = 12.sp,
        color = SonoraColors.TextSecondary,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}
