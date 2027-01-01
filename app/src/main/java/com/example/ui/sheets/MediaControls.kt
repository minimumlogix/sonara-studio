package com.example.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Loop
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.AssetMapper
import com.example.model.BackgroundClip
import com.example.model.BackgroundMediaKind
import com.example.model.BackgroundTimelineEvaluator
import com.example.model.BackgroundTransition
import com.example.model.BundledAsset
import com.example.model.SonoraProject
import com.example.model.formatTimecode
import com.example.ui.components.SelectablePill
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors

private val ControlHairline = Color(0xFF1F2229)
private val ControlSurface = Color(0xFF111318)

/**
 * CapCut-style Background Layer editor supporting images, GIFs, muted-by-default videos,
 * multi-clip slideshows with per-clip duration, reorder, loop, and loop/clip transitions.
 */
@Composable
fun BackgroundTimelineEditor(
    project: SonoraProject,
    onUpdate: (SonoraProject) -> Unit,
    onAddBackgroundMedia: () -> Unit,
    compact: Boolean = false,
) {
    val media = project.media
    val clips = remember(media) { BackgroundTimelineEvaluator.effectiveClips(media, project.audio.durationMs) }
    val isCustomList = media.backgroundClips.isNotEmpty()
    var selectedClipId by remember(clips) { mutableStateOf(clips.firstOrNull()?.id) }
    val selectedClip = media.backgroundClips.find { it.id == selectedClipId } ?: media.backgroundClips.firstOrNull()
    val totalBgMs = remember(clips) { BackgroundTimelineEvaluator.totalDurationMs(clips) }
    val trackMs = project.audio.durationMs.coerceAtLeast(1_000L)
    val musicIsLonger = trackMs > totalBgMs && isCustomList

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = Color(0xFF060709),
        checkedTrackColor = SonoraColors.AccentReactive,
        uncheckedThumbColor = SonoraColors.TextSecondary,
        uncheckedTrackColor = Color(0xFF282C34),
        uncheckedBorderColor = ControlHairline,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Primary action row: Add Image/GIF/Video + Visible toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onAddBackgroundMedia,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SonoraColors.AccentReactive,
                    contentColor = Color(0xFF060709),
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("add_background_media_btn"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Add Background", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = if (media.backgroundHidden) "Hidden" else "Visible",
                fontSize = 11.sp,
                color = if (media.backgroundHidden) SonoraColors.StatusWarning else SonoraColors.TextSecondary,
            )
            Switch(
                checked = !media.backgroundHidden,
                onCheckedChange = { vis ->
                    onUpdate(project.copy(media = media.copy(backgroundHidden = !vis)))
                },
                colors = switchColors,
            )
        }

        // Duration readout vs music length
        if (isCustomList) {
            val statusSuffix = when {
                musicIsLonger && media.backgroundLoopEnabled -> " • Loops"
                musicIsLonger -> " • Holds last"
                else -> " • Matches track"
            }
            Text(
                text = "Background ${formatTimecode(totalBgMs)} / Track ${formatTimecode(trackMs)}$statusSuffix",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = if (musicIsLonger && media.backgroundLoopEnabled) SonoraColors.AccentReactive else SonoraColors.TextSecondary,
            )
        } else {
            Text(
                text = "Pick images, GIFs, or videos to build a timed background or slideshow.",
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = SonoraColors.TextMuted,
            )
        }

        // Active Slideshow / Video Clip Strip
        if (isCustomList) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(media.backgroundClips, key = { _, c -> c.id }) { idx, clip ->
                    val isSelected = selectedClip?.id == clip.id
                    BackgroundClipChip(
                        clip = clip,
                        index = idx,
                        total = media.backgroundClips.size,
                        selected = isSelected,
                        onSelect = { selectedClipId = clip.id },
                        onToggleMute = {
                            val updated = media.backgroundClips.map {
                                if (it.id == clip.id) it.copy(muted = !it.muted, volume = if (it.muted) 0.7f else 0f) else it
                            }
                            onUpdate(project.copy(media = media.copy(backgroundClips = updated)))
                        },
                        onRemove = {
                            val remaining = media.backgroundClips.filterNot { it.id == clip.id }
                            onUpdate(project.copy(media = media.copy(backgroundClips = remaining)))
                            if (selectedClipId == clip.id) selectedClipId = remaining.firstOrNull()?.id
                        },
                    )
                }
            }

            // Selected Clip Duration & Reorder Controls
            selectedClip?.let { clip ->
                val clipIdx = media.backgroundClips.indexOfFirst { it.id == clip.id }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ControlSurface)
                        .border(0.5.dp, ControlHairline, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = clip.kind.label.uppercase(),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = SonoraColors.AccentReactive,
                    )
                    Text(
                        text = "%.1fs".format(clip.durationMs / 1000f),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = SonoraColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    // Quick duration steppers (48dp touch targets!)
                    SelectablePill(
                        label = "-1s",
                        selected = false,
                        accent = SonoraColors.AccentReactive,
                        onClick = {
                            val nextDur = (clip.durationMs - 1_000L).coerceAtLeast(1_000L)
                            val updated = media.backgroundClips.map { if (it.id == clip.id) it.copy(durationMs = nextDur) else it }
                            onUpdate(project.copy(media = media.copy(backgroundClips = updated)))
                        },
                    )
                    SelectablePill(
                        label = "+1s",
                        selected = false,
                        accent = SonoraColors.AccentReactive,
                        onClick = {
                            val nextDur = (clip.durationMs + 1_000L).coerceAtMost(60_000L)
                            val updated = media.backgroundClips.map { if (it.id == clip.id) it.copy(durationMs = nextDur) else it }
                            onUpdate(project.copy(media = media.copy(backgroundClips = updated)))
                        },
                    )
                    if (clipIdx > 0) {
                        IconButton(
                            onClick = {
                                val list = media.backgroundClips.toMutableList()
                                val item = list.removeAt(clipIdx)
                                list.add(clipIdx - 1, item)
                                onUpdate(project.copy(media = media.copy(backgroundClips = list)))
                            },
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, "Move clip left", tint = SonoraColors.TextPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (clipIdx in 0 until media.backgroundClips.lastIndex) {
                        IconButton(
                            onClick = {
                                val list = media.backgroundClips.toMutableList()
                                val item = list.removeAt(clipIdx)
                                list.add(clipIdx + 1, item)
                                onUpdate(project.copy(media = media.copy(backgroundClips = list)))
                            },
                        ) {
                            Icon(Icons.Rounded.ChevronRight, "Move clip right", tint = SonoraColors.TextPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Loop & Transition Options (shown when looping or slideshow has 2+ clips)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Loop, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(16.dp))
                    Text("Loop to match track", fontSize = 11.sp, color = SonoraColors.TextPrimary)
                }
                Switch(
                    checked = media.backgroundLoopEnabled,
                    onCheckedChange = { onUpdate(project.copy(media = media.copy(backgroundLoopEnabled = it))) },
                    colors = switchColors,
                )
            }

            if (media.backgroundLoopEnabled || media.backgroundClips.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(BackgroundTransition.entries) { tr ->
                        SelectablePill(
                            label = tr.label,
                            selected = media.backgroundLoopTransition == tr,
                            accent = SonoraColors.AccentReactive,
                            onClick = { onUpdate(project.copy(media = media.copy(backgroundLoopTransition = tr))) },
                        )
                    }
                }
            }
        }

        // Bundled Wallpapers Strip (tap to set as background OR append to slideshow!)
        if (!compact) {
            Text(
                text = "BACKGROUND PRESETS",
                fontFamily = InterFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.6.sp,
                color = SonoraColors.TextMuted,
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(BundledAsset.entries.filter { it != BundledAsset.LOFI_VINYL }) { asset ->
                val selected = !media.backgroundHidden &&
                    media.backgroundClips.isEmpty() &&
                    media.customBackgroundUri == null &&
                    media.backgroundAssetId == asset.id
                SelectablePill(
                    label = asset.label,
                    selected = selected,
                    accent = SonoraColors.AccentReactive,
                    onClick = {
                        if (media.backgroundClips.isNotEmpty()) {
                            val newClip = BackgroundClip(
                                uri = BackgroundTimelineEvaluator.assetUri(asset.id),
                                kind = BackgroundMediaKind.IMAGE,
                                durationMs = 5_000L,
                                muted = true,
                                label = asset.label,
                            )
                            onUpdate(project.copy(media = media.copy(backgroundClips = media.backgroundClips + newClip, backgroundHidden = false)))
                        } else {
                            onUpdate(
                                project.copy(
                                    media = media.copy(
                                        backgroundAssetId = asset.id,
                                        customBackgroundUri = null,
                                        backgroundHidden = false,
                                    ),
                                ),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun BackgroundClipChip(
    clip: BackgroundClip,
    index: Int,
    total: Int,
    selected: Boolean,
    onSelect: () -> Unit,
    onToggleMute: () -> Unit,
    onRemove: () -> Unit,
) {
    val isInspection = LocalInspectionMode.current
    val assetId = BackgroundTimelineEvaluator.assetIdFromUri(clip.uri)
    val res = assetId?.let { AssetMapper.drawableResFor(it) } ?: 0
    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ControlSurface)
            .border(
                width = if (selected) 1.5.dp else 0.7.dp,
                color = if (selected) SonoraColors.AccentReactive else ControlHairline,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onSelect)
            .padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF060709)),
        ) {
            if (assetId != null && res != 0) {
                val preview = if (isInspection) painterResource(res) else null
                AsyncImage(
                    model = res,
                    contentDescription = clip.label,
                    placeholder = preview,
                    error = preview,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                )
            } else if (assetId == null) {
                AsyncImage(
                    model = clip.uri,
                    contentDescription = clip.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                )
            }
            // Media kind pill badge (IMG / GIF / VID)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = when (clip.kind) {
                        BackgroundMediaKind.VIDEO -> "VID"
                        BackgroundMediaKind.GIF -> "GIF"
                        BackgroundMediaKind.IMAGE -> "IMG"
                    },
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = SonoraColors.AccentReactive,
                )
            }
            // Duration badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "%.1fs".format(clip.durationMs / 1000f),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 8.sp,
                    color = Color.White,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (clip.kind == BackgroundMediaKind.VIDEO) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onToggleMute),
                ) {
                    Icon(
                        imageVector = if (clip.muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                        contentDescription = if (clip.muted) "Unmute video" else "Mute video",
                        tint = if (clip.muted) SonoraColors.TextMuted else SonoraColors.AccentReactive,
                        modifier = Modifier.size(15.dp),
                    )
                }
            } else {
                Text(
                    text = "${index + 1}/$total",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    color = SonoraColors.TextMuted,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onRemove),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Remove background clip",
                    tint = SonoraColors.TextMuted,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

/**
 * Dedicated Album Art (Cover) editor — clearly separate from Background.
 * Controls the album artwork displayed inside Vinyl Disc, Cassette, and standalone Album Frame widgets.
 */
@Composable
fun CoverAlbumArtEditor(
    project: SonoraProject,
    onUpdate: (SonoraProject) -> Unit,
    onPickCoverPhoto: () -> Unit,
) {
    val isInspection = LocalInspectionMode.current
    val media = project.media
    val coverRes = AssetMapper.drawableResFor(media.coverAssetId)
    val coverModel: Any? = media.customCoverUri ?: coverRes.takeIf { it != 0 }

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = Color(0xFF060709),
        checkedTrackColor = SonoraColors.AccentReactive,
        uncheckedThumbColor = SonoraColors.TextSecondary,
        uncheckedTrackColor = Color(0xFF282C34),
        uncheckedBorderColor = ControlHairline,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ControlSurface)
                    .border(1.dp, ControlHairline, RoundedCornerShape(10.dp)),
            ) {
                if (coverModel != null) {
                    val preview = if (isInspection && coverRes != 0) painterResource(coverRes) else null
                    AsyncImage(
                        model = coverModel,
                        contentDescription = "Current album art",
                        placeholder = preview,
                        error = preview,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp),
                    )
                } else {
                    Icon(Icons.Outlined.Album, null, tint = SonoraColors.TextMuted, modifier = Modifier.size(24.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Album Art (Cover)",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = SonoraColors.TextPrimary,
                )
                Text(
                    text = "Displayed inside Vinyl Disc, Cassette, and Album Frame.",
                    fontFamily = InterFontFamily,
                    fontSize = 10.sp,
                    color = SonoraColors.TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = onPickCoverPhoto,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("import_cover_art_btn"),
            ) {
                Icon(Icons.Outlined.PhotoLibrary, null, modifier = Modifier.size(14.dp), tint = SonoraColors.AccentReactive)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Pick Art", fontSize = 11.sp, color = SonoraColors.TextPrimary)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Show Album Frame (when deck hidden)", fontSize = 11.sp, color = SonoraColors.TextSecondary)
            Switch(
                checked = media.showCoverFrame,
                onCheckedChange = { onUpdate(project.copy(media = media.copy(showCoverFrame = it))) },
                colors = switchColors,
            )
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(BundledAsset.entries.filter { it != BundledAsset.DARK_GRADIENT }) { asset ->
                val selected = media.customCoverUri == null && media.coverAssetId == asset.id
                SelectablePill(
                    label = asset.label,
                    selected = selected,
                    accent = SonoraColors.AccentReactive,
                    onClick = {
                        onUpdate(
                            project.copy(
                                media = media.copy(
                                    coverAssetId = asset.id,
                                    customCoverUri = null,
                                ),
                            ),
                        )
                    },
                )
            }
        }
    }
}
