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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Save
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.AssetMapper
import com.example.model.BundledAsset
import com.example.model.FrequencyBand
import com.example.model.GradientPalettes
import com.example.model.LayerBlendMode
import com.example.model.LutPreset
import com.example.model.ModTarget
import com.example.model.ParticleType
import com.example.model.ProgressBarStyle
import com.example.model.SonoraProject
import com.example.model.SpectrumLayer
import com.example.model.SpectrumType
import com.example.model.TurntableStyle
import com.example.ui.components.PrecisionSlider
import com.example.ui.components.SectionHeader
import com.example.ui.components.SelectablePill
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors

@Composable
fun MediaToolSheet(
    project: SonoraProject,
    onUpdate: (SonoraProject) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onPickCoverPhoto: () -> Unit,
) {
    val isInspection = LocalInspectionMode.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onPickBackgroundPhoto,
                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.BgElevatedHigh),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.PhotoLibrary, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import BG", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onPickCoverPhoto,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text("Import Cover", fontSize = 12.sp, color = SonoraColors.TextPrimary)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (project.media.backgroundHidden) "Background (Hidden)" else "Show Background",
                fontSize = 13.sp,
                color = if (project.media.backgroundHidden) SonoraColors.StatusWarning else SonoraColors.TextPrimary,
            )
            Switch(
                checked = !project.media.backgroundHidden,
                onCheckedChange = { visible ->
                    onUpdate(project.copy(media = project.media.copy(backgroundHidden = !visible)))
                },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentPrimary),
            )
        }

        SectionHeader(title = "Offline Library")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(BundledAsset.entries) { asset ->
                val selected = !project.media.backgroundHidden &&
                    project.media.customBackgroundUri == null &&
                    project.media.backgroundAssetId == asset.id
                val res = AssetMapper.drawableResFor(asset.id)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(86.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SonoraColors.BgSurface)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) SonoraColors.AccentPrimary else SonoraColors.BorderHairline,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable {
                            onUpdate(
                                project.copy(
                                    media = project.media.copy(
                                        backgroundAssetId = asset.id,
                                        customBackgroundUri = null,
                                        backgroundHidden = false,
                                    ),
                                ),
                            )
                        }
                        .padding(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(SonoraColors.BgCanvas),
                    ) {
                        if (res != 0) {
                            val previewPainter = if (isInspection) painterResource(res) else null
                            AsyncImage(
                                model = res,
                                contentDescription = asset.label,
                                placeholder = previewPainter,
                                error = previewPainter,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = asset.label,
                        fontSize = 10.sp,
                        color = if (selected) SonoraColors.TextPrimary else SonoraColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        PrecisionSlider(
            label = "Background Blur",
            value = project.media.backgroundBlur,
            defaultValue = 0.28f,
            range = 0f..1f,
            onValueChange = { onUpdate(project.copy(media = project.media.copy(backgroundBlur = it))) },
        )
        PrecisionSlider(
            label = "Background Dim",
            value = project.media.backgroundDim,
            defaultValue = 0.36f,
            range = 0f..0.85f,
            onValueChange = { onUpdate(project.copy(media = project.media.copy(backgroundDim = it))) },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Show Album Frame", fontSize = 13.sp, color = SonoraColors.TextPrimary)
            Switch(
                checked = project.media.showCoverFrame,
                onCheckedChange = { onUpdate(project.copy(media = project.media.copy(showCoverFrame = it))) },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentPrimary),
            )
        }
        if (project.media.showCoverFrame) {
            PrecisionSlider(
                label = "Cover Scale",
                value = project.media.coverScale,
                defaultValue = 1.0f,
                range = 0.5f..1.8f,
                unit = "×",
                onValueChange = { onUpdate(project.copy(media = project.media.copy(coverScale = it))) },
            )
            PrecisionSlider(
                label = "Corner Radius",
                value = project.media.coverCornerRadius,
                defaultValue = 24f,
                range = 0f..80f,
                unit = "dp",
                decimals = 0,
                onValueChange = { onUpdate(project.copy(media = project.media.copy(coverCornerRadius = it))) },
            )
            PrecisionSlider(
                label = "Cover Opacity",
                value = project.media.coverOpacity,
                defaultValue = 1f,
                range = 0.2f..1f,
                onValueChange = { onUpdate(project.copy(media = project.media.copy(coverOpacity = it))) },
            )
            if (project.media.coverOffsetX != 0f || project.media.coverOffsetY != 0f) {
                OutlinedButton(
                    onClick = { onUpdate(project.copy(media = project.media.copy(coverOffsetX = 0f, coverOffsetY = 0f))) },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Reset Cover Position", fontSize = 11.sp, color = SonoraColors.TextPrimary)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Ambient Color Glow", fontSize = 13.sp, color = SonoraColors.TextPrimary)
                Text("Soft radial glow matching active spectrum palette", fontSize = 10.sp, color = SonoraColors.TextMuted)
            }
            Switch(
                checked = project.media.ambientGlowEnabled,
                onCheckedChange = { onUpdate(project.copy(media = project.media.copy(ambientGlowEnabled = it))) },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentReactive),
            )
        }
    }
}

@Composable
fun SpectrumToolSheet(
    project: SonoraProject,
    activeLayerIndex: Int,
    onSelectLayerIndex: (Int) -> Unit,
    onUpdate: (SonoraProject) -> Unit,
    onOpenModulation: (ModTarget) -> Unit,
    onAutoExtractPalette: (Int) -> Unit = {},
) {
    val layers = project.spectrumLayers
    if (layers.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SonoraColors.BgSurface)
                .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("No spectrum layers active", fontSize = 13.sp, color = SonoraColors.TextSecondary)
            Button(
                onClick = {
                    val created = SpectrumLayer(name = "Spectrum 1", type = SpectrumType.CIRCULAR_RING)
                    onUpdate(project.copy(spectrumLayers = listOf(created)))
                    onSelectLayerIndex(0)
                },
                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimary),
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Spectrum Layer")
            }
        }
        return
    }

    val safeIdx = activeLayerIndex.coerceIn(0, layers.lastIndex)
    val layer = layers[safeIdx]
    val boundTargets = project.modulations.map { it.target }.toSet()

    fun updateLayer(transform: (SpectrumLayer) -> SpectrumLayer) {
        val next = project.spectrumLayers.toMutableList()
        if (safeIdx in next.indices) {
            next[safeIdx] = transform(next[safeIdx])
            onUpdate(project.copy(spectrumLayers = next))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Dynamically keyed Spectrum Layer Selector Strip + Inline Delete + Quick Add
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(layers, key = { it.id }) { item ->
                    val idx = layers.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                    val selected = idx == safeIdx
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) SonoraColors.AccentReactiveSoft else SonoraColors.BgSurface)
                            .border(
                                1.dp,
                                if (selected) SonoraColors.AccentReactive else SonoraColors.BorderHairline,
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { onSelectLayerIndex(idx) }
                            .padding(start = 10.dp, end = if (selected) 4.dp else 10.dp, top = 6.dp, bottom = 6.dp),
                    ) {
                        Text(
                            text = "${item.type.shortTag} ${idx + 1}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) SonoraColors.AccentReactive else SonoraColors.TextSecondary,
                        )
                        if (selected) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Remove ${item.name}",
                                tint = SonoraColors.StatusError,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        val remaining = layers.filterNot { it.id == item.id }
                                        onUpdate(project.copy(spectrumLayers = remaining))
                                        onSelectLayerIndex((idx - 1).coerceAtLeast(0))
                                    },
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = {
                    val newLayer = SpectrumLayer(
                        name = "Spectrum ${layers.size + 1}",
                        type = SpectrumType.LINEAR_BARS,
                        offsetY = 0.22f,
                        opacity = 0.85f,
                    )
                    onUpdate(project.copy(spectrumLayers = layers + newLayer))
                    onSelectLayerIndex(layers.size)
                },
            ) {
                Icon(Icons.Rounded.Add, "Add visualizer layer", tint = SonoraColors.AccentReactive)
            }
        }

        SectionHeader(title = "Visualizer Engine (12)")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SpectrumType.entries) { type ->
                SelectablePill(
                    label = type.label,
                    selected = layer.type == type,
                    onClick = { updateLayer { it.copy(type = type) } },
                )
            }
        }

        var showCustomPaletteDialog by remember { mutableStateOf(false) }

        SectionHeader(title = "Gradient Palette")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "palette_auto") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SonoraColors.AccentReactiveSoft)
                        .border(1.dp, SonoraColors.AccentReactive.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .clickable { onAutoExtractPalette(safeIdx) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = "Auto-extract gradient from image",
                        tint = SonoraColors.AccentReactive,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Auto", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SonoraColors.AccentReactive)
                }
            }
            item(key = "palette_custom") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SonoraColors.AccentPrimarySoft)
                        .border(1.dp, SonoraColors.AccentPrimary.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                        .clickable { showCustomPaletteDialog = true }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Palette,
                        contentDescription = "Custom gradient colors",
                        tint = SonoraColors.TextPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Custom", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SonoraColors.TextPrimary)
                }
            }
            items(GradientPalettes.presets) { (name, pair) ->
                val selected = layer.startColorHex == pair.first && layer.endColorHex == pair.second
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SonoraColors.BgSurface)
                        .border(
                            1.dp,
                            if (selected) SonoraColors.AccentPrimary else SonoraColors.BorderHairline,
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { updateLayer { it.copy(startColorHex = pair.first, endColorHex = pair.second) } }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(pair.first), Color(pair.second)))),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(name, fontSize = 11.sp, color = SonoraColors.TextPrimary)
                }
            }
        }

        if (showCustomPaletteDialog) {
            CustomGradientDialog(
                initialStartHex = layer.startColorHex,
                initialEndHex = layer.endColorHex,
                onApply = { startHex, endHex ->
                    updateLayer { it.copy(startColorHex = startHex, endColorHex = endHex) }
                    showCustomPaletteDialog = false
                },
                onDismiss = { showCustomPaletteDialog = false },
            )
        }

        SectionHeader(title = "Reactive Frequency Band")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(FrequencyBand.entries) { band ->
                SelectablePill(
                    label = "${band.label} (${band.hzRange.substringBefore(" ")})",
                    selected = layer.reactiveBand == band,
                    accent = SonoraColors.AccentReactive,
                    onClick = { updateLayer { it.copy(reactiveBand = band) } },
                )
            }
        }

        SectionHeader(title = "Blend Mode")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(LayerBlendMode.entries) { mode ->
                SelectablePill(
                    label = mode.label,
                    selected = layer.blendMode == mode,
                    accent = SonoraColors.AccentPrimary,
                    onClick = { updateLayer { it.copy(blendMode = mode) } },
                )
            }
        }

        PrecisionSlider(
            label = "Reactivity",
            value = layer.reactivity,
            defaultValue = 0.85f,
            range = 0.1f..1.8f,
            isAudioBound = ModTarget.SPECTRUM_SCALE in boundTargets,
            onModulateClick = { onOpenModulation(ModTarget.SPECTRUM_SCALE) },
            onValueChange = { v -> updateLayer { it.copy(reactivity = v) } },
        )
        PrecisionSlider(
            label = "Bar Count",
            value = layer.barCount.toFloat(),
            defaultValue = 56f,
            range = 16f..96f,
            decimals = 0,
            onValueChange = { v -> updateLayer { it.copy(barCount = v.toInt()) } },
        )
        PrecisionSlider(
            label = "Bar Spacing",
            value = layer.barSpacing,
            defaultValue = 0.35f,
            range = 0.05f..0.8f,
            onValueChange = { v -> updateLayer { it.copy(barSpacing = v) } },
        )
        PrecisionSlider(
            label = "Thickness",
            value = layer.thickness,
            defaultValue = 0.55f,
            range = 0.1f..1f,
            onValueChange = { v -> updateLayer { it.copy(thickness = v) } },
        )
        PrecisionSlider(
            label = "Corner Radius",
            value = layer.cornerRadius,
            defaultValue = 0.8f,
            range = 0f..1f,
            onValueChange = { v -> updateLayer { it.copy(cornerRadius = v) } },
        )
        PrecisionSlider(
            label = "Glow Intensity",
            value = layer.glowIntensity,
            defaultValue = 0.65f,
            range = 0f..1.5f,
            isAudioBound = ModTarget.BLOOM in boundTargets,
            onModulateClick = { onOpenModulation(ModTarget.BLOOM) },
            onValueChange = { v -> updateLayer { it.copy(glowIntensity = v) } },
        )
        PrecisionSlider(
            label = "Opacity",
            value = layer.opacity,
            defaultValue = 0.95f,
            range = 0.15f..1f,
            onValueChange = { v -> updateLayer { it.copy(opacity = v) } },
        )
        PrecisionSlider(
            label = "Scale",
            value = layer.scale,
            defaultValue = 1.0f,
            range = 0.4f..1.8f,
            unit = "×",
            onValueChange = { v -> updateLayer { it.copy(scale = v) } },
        )
        PrecisionSlider(
            label = "Rotation",
            value = layer.rotationDeg,
            defaultValue = 0f,
            range = -180f..180f,
            unit = "°",
            decimals = 0,
            onValueChange = { v -> updateLayer { it.copy(rotationDeg = v) } },
        )
        PrecisionSlider(
            label = "Horizontal Position",
            value = layer.offsetX,
            defaultValue = 0f,
            range = -0.4f..0.4f,
            onValueChange = { v -> updateLayer { it.copy(offsetX = v) } },
        )
        PrecisionSlider(
            label = "Vertical Position",
            value = layer.offsetY,
            defaultValue = 0f,
            range = -0.4f..0.4f,
            onValueChange = { v -> updateLayer { it.copy(offsetY = v) } },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Mirror Symmetry", fontSize = 13.sp, color = SonoraColors.TextPrimary)
            Switch(
                checked = layer.mirror,
                onCheckedChange = { m -> updateLayer { it.copy(mirror = m) } },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentReactive),
            )
        }
        if (layer.offsetX != 0f || layer.offsetY != 0f || layer.rotationDeg != 0f) {
            OutlinedButton(
                onClick = { updateLayer { it.copy(offsetX = 0f, offsetY = 0f, rotationDeg = 0f) } },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Reset Position & Rotation", fontSize = 11.sp, color = SonoraColors.TextPrimary)
            }
        }
    }
}

@Composable
fun FxToolSheet(
    project: SonoraProject,
    onUpdate: (SonoraProject) -> Unit,
    onOpenModulation: (ModTarget) -> Unit,
) {
    val boundTargets = project.modulations.map { it.target }.toSet()
    val fx = project.fx

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(title = "Atmosphere Particles")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ParticleType.entries) { p ->
                SelectablePill(
                    label = p.label,
                    selected = fx.particleType == p,
                    accent = SonoraColors.AccentReactive,
                    onClick = { onUpdate(project.copy(fx = fx.copy(particleType = p))) },
                )
            }
        }
        if (fx.particleType != ParticleType.NONE) {
            PrecisionSlider(
                label = "Particle Density",
                value = fx.particleDensity,
                defaultValue = 0.55f,
                range = 0.05f..1f,
                onValueChange = { onUpdate(project.copy(fx = fx.copy(particleDensity = it))) },
            )
            PrecisionSlider(
                label = "Particle Speed",
                value = fx.particleSpeed,
                defaultValue = 0.45f,
                range = 0.1f..1.5f,
                isAudioBound = ModTarget.PARTICLE_SPEED in boundTargets,
                onModulateClick = { onOpenModulation(ModTarget.PARTICLE_SPEED) },
                onValueChange = { onUpdate(project.copy(fx = fx.copy(particleSpeed = it))) },
            )
            PrecisionSlider(
                label = "Wind Drift",
                value = fx.particleWind,
                defaultValue = 0.1f,
                range = -1f..1f,
                onValueChange = { onUpdate(project.copy(fx = fx.copy(particleWind = it))) },
            )
        }

        SectionHeader(title = "Optics & Motion FX")
        PrecisionSlider(
            label = "Bloom Glow",
            value = fx.bloom,
            defaultValue = 0.55f,
            range = 0f..1.5f,
            isAudioBound = ModTarget.BLOOM in boundTargets,
            onModulateClick = { onOpenModulation(ModTarget.BLOOM) },
            onValueChange = { onUpdate(project.copy(fx = fx.copy(bloom = it))) },
        )
        PrecisionSlider(
            label = "Camera Shake",
            value = fx.cameraShake,
            defaultValue = 0.18f,
            range = 0f..1f,
            isAudioBound = ModTarget.SHAKE in boundTargets,
            onModulateClick = { onOpenModulation(ModTarget.SHAKE) },
            onValueChange = { onUpdate(project.copy(fx = fx.copy(cameraShake = it))) },
        )
        PrecisionSlider(
            label = "Beat Zoom",
            value = fx.beatZoom,
            defaultValue = 0.25f,
            range = 0f..1f,
            isAudioBound = ModTarget.BG_SCALE in boundTargets,
            onModulateClick = { onOpenModulation(ModTarget.BG_SCALE) },
            onValueChange = { onUpdate(project.copy(fx = fx.copy(beatZoom = it))) },
        )
        PrecisionSlider(
            label = "Film Grain",
            value = fx.filmGrain,
            defaultValue = 0.16f,
            range = 0f..1f,
            onValueChange = { onUpdate(project.copy(fx = fx.copy(filmGrain = it))) },
        )
        PrecisionSlider(
            label = "Vignette",
            value = fx.vignette,
            defaultValue = 0.42f,
            range = 0f..1f,
            onValueChange = { onUpdate(project.copy(fx = fx.copy(vignette = it))) },
        )
        PrecisionSlider(
            label = "Chromatic Aberration",
            value = fx.chromaticAberration,
            defaultValue = 0.12f,
            range = 0f..1f,
            isAudioBound = ModTarget.CHROMATIC in boundTargets,
            onModulateClick = { onOpenModulation(ModTarget.CHROMATIC) },
            onValueChange = { onUpdate(project.copy(fx = fx.copy(chromaticAberration = it))) },
        )
        PrecisionSlider(
            label = "VHS Scanlines",
            value = fx.vhsScanlines,
            defaultValue = 0f,
            range = 0f..1f,
            onValueChange = { onUpdate(project.copy(fx = fx.copy(vhsScanlines = it))) },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Ken Burns Slow Drift", fontSize = 13.sp, color = SonoraColors.TextPrimary)
                Text("Subtle breathing camera motion on background", fontSize = 10.sp, color = SonoraColors.TextMuted)
            }
            Switch(
                checked = fx.kenBurnsEnabled,
                onCheckedChange = { onUpdate(project.copy(fx = fx.copy(kenBurnsEnabled = it))) },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentReactive),
            )
        }

        SectionHeader(title = "Color Grading LUTs")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LutPreset.entries) { lut ->
                SelectablePill(
                    label = lut.label,
                    selected = fx.lutPreset == lut,
                    onClick = { onUpdate(project.copy(fx = fx.copy(lutPreset = lut))) },
                )
            }
        }
        PrecisionSlider(
            label = "Exposure",
            value = fx.exposure,
            defaultValue = 0f,
            range = -1f..1f,
            onValueChange = { onUpdate(project.copy(fx = fx.copy(exposure = it))) },
        )
        PrecisionSlider(
            label = "Contrast",
            value = fx.contrast,
            defaultValue = 1.0f,
            range = 0.5f..1.8f,
            onValueChange = { onUpdate(project.copy(fx = fx.copy(contrast = it))) },
        )
        PrecisionSlider(
            label = "Saturation",
            value = fx.saturation,
            defaultValue = 1.0f,
            range = 0f..2f,
            onValueChange = { onUpdate(project.copy(fx = fx.copy(saturation = it))) },
        )
        PrecisionSlider(
            label = "Temperature",
            value = fx.temperature,
            defaultValue = 0f,
            range = -1f..1f,
            onValueChange = { onUpdate(project.copy(fx = fx.copy(temperature = it))) },
        )
        if (fx.exposure != 0f || fx.contrast != 1f || fx.saturation != 1f || fx.temperature != 0f || fx.lutPreset != LutPreset.NONE) {
            OutlinedButton(
                onClick = {
                    onUpdate(
                        project.copy(
                            fx = fx.copy(
                                lutPreset = LutPreset.NONE,
                                exposure = 0f,
                                contrast = 1f,
                                saturation = 1f,
                                temperature = 0f,
                            ),
                        ),
                    )
                },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Reset Color Grade", fontSize = 11.sp, color = SonoraColors.TextPrimary)
            }
        }
    }
}

@Composable
fun WidgetsToolSheet(
    project: SonoraProject,
    onUpdate: (SonoraProject) -> Unit,
    onSaveTemplate: () -> Unit,
) {
    val w = project.widgets
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Track Info Card", fontSize = 13.sp, color = SonoraColors.TextPrimary)
            Switch(
                checked = w.showTrackCard,
                onCheckedChange = { onUpdate(project.copy(widgets = w.copy(showTrackCard = it))) },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentPrimary),
            )
        }
        if (w.showTrackCard) {
            OutlinedTextField(
                value = w.trackTitle,
                onValueChange = { onUpdate(project.copy(widgets = w.copy(trackTitle = it))) },
                label = { Text("Track Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = w.artistName,
                onValueChange = { onUpdate(project.copy(widgets = w.copy(artistName = it))) },
                label = { Text("Artist Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        SectionHeader(title = "Turntable / Deck Rig")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TurntableStyle.entries.forEach { style ->
                SelectablePill(
                    label = style.label,
                    selected = w.turntableStyle == style,
                    onClick = { onUpdate(project.copy(widgets = w.copy(turntableStyle = style))) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        SectionHeader(title = "Progress Bar Style")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ProgressBarStyle.entries) { style ->
                SelectablePill(
                    label = style.label,
                    selected = w.progressBarStyle == style,
                    onClick = { onUpdate(project.copy(widgets = w.copy(progressBarStyle = style))) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Show Song Timer", fontSize = 13.sp, color = SonoraColors.TextPrimary)
            Switch(
                checked = w.showTimer,
                onCheckedChange = { onUpdate(project.copy(widgets = w.copy(showTimer = it))) },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentPrimary),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Remaining Countdown (-01:24)", fontSize = 13.sp, color = SonoraColors.TextPrimary)
            Switch(
                checked = w.showRemainingTime,
                onCheckedChange = { onUpdate(project.copy(widgets = w.copy(showRemainingTime = it))) },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentPrimary),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Sonora Watermark", fontSize = 13.sp, color = SonoraColors.TextPrimary)
                Text("Subtle corner badge on preview & export", fontSize = 10.sp, color = SonoraColors.TextMuted)
            }
            Switch(
                checked = w.showWatermark,
                onCheckedChange = { onUpdate(project.copy(widgets = w.copy(showWatermark = it))) },
                colors = SwitchDefaults.colors(checkedTrackColor = SonoraColors.AccentPrimary),
            )
        }
        if (w.trackCardOffsetX != 0f || w.trackCardOffsetY != -0.34f || w.turntableOffsetX != 0f || w.turntableOffsetY != 0f) {
            OutlinedButton(
                onClick = {
                    onUpdate(
                        project.copy(
                            widgets = w.copy(
                                trackCardOffsetX = 0f,
                                trackCardOffsetY = -0.34f,
                                turntableOffsetX = 0f,
                                turntableOffsetY = 0f,
                            ),
                        ),
                    )
                },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Reset Widget Positions", fontSize = 11.sp, color = SonoraColors.TextPrimary)
            }
        }

        OutlinedButton(
            onClick = onSaveTemplate,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Save, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Save Layout as .sntpl Template", color = SonoraColors.AccentReactive)
        }
    }
}

@Composable
fun LayersToolSheet(
    project: SonoraProject,
    activeLayerIndex: Int,
    onSelectLayerIndex: (Int) -> Unit,
    onUpdate: (SonoraProject) -> Unit,
) {
    var renamingIdx by remember { mutableStateOf<Int?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            title = "Compositor Stack (${project.spectrumLayers.size})",
            trailing = {
                Text(
                    text = "+ Add",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = SonoraColors.AccentReactive,
                    modifier = Modifier
                        .clickable {
                            val newLayer = SpectrumLayer(
                                name = "Layer ${project.spectrumLayers.size + 1}",
                                type = SpectrumType.MIRRORED_BARS,
                                opacity = 0.85f,
                            )
                            onUpdate(project.copy(spectrumLayers = project.spectrumLayers + newLayer))
                            onSelectLayerIndex(project.spectrumLayers.size)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            },
        )

        project.spectrumLayers.forEachIndexed { idx, layer ->
            val active = idx == activeLayerIndex
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) SonoraColors.AccentPrimarySoft else SonoraColors.BgSurface)
                    .border(
                        1.dp,
                        if (active) SonoraColors.AccentPrimary else SonoraColors.BorderHairline,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable { onSelectLayerIndex(idx) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(
                            Brush.linearGradient(listOf(Color(layer.startColorHex), Color(layer.endColorHex))),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = SonoraColors.BgCanvas, modifier = Modifier.size(16.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = layer.name,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = SonoraColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = layer.blendMode.badge,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            color = SonoraColors.AccentReactive,
                        )
                        Text(
                            text = layer.type.label,
                            fontSize = 10.sp,
                            color = SonoraColors.TextMuted,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val list = project.spectrumLayers.toMutableList()
                        list[idx] = layer.copy(visible = !layer.visible)
                        onUpdate(project.copy(spectrumLayers = list))
                    },
                ) {
                    Icon(
                        if (layer.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        "Toggle visibility",
                        tint = if (layer.visible) SonoraColors.TextSecondary else SonoraColors.TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = {
                        val list = project.spectrumLayers.toMutableList()
                        list[idx] = layer.copy(locked = !layer.locked)
                        onUpdate(project.copy(spectrumLayers = list))
                    },
                ) {
                    Icon(
                        if (layer.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                        "Lock layer",
                        tint = if (layer.locked) SonoraColors.StatusWarning else SonoraColors.TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (idx > 0) {
                    IconButton(
                        onClick = {
                            val list = project.spectrumLayers.toMutableList()
                            val temp = list[idx - 1]
                            list[idx - 1] = list[idx]
                            list[idx] = temp
                            onUpdate(project.copy(spectrumLayers = list))
                            onSelectLayerIndex(idx - 1)
                        },
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, "Move up", tint = SonoraColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
                if (idx < project.spectrumLayers.lastIndex) {
                    IconButton(
                        onClick = {
                            val list = project.spectrumLayers.toMutableList()
                            val temp = list[idx + 1]
                            list[idx + 1] = list[idx]
                            list[idx] = temp
                            onUpdate(project.copy(spectrumLayers = list))
                            onSelectLayerIndex(idx + 1)
                        },
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, "Move down", tint = SonoraColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
                IconButton(onClick = { renamingIdx = idx }) {
                    Icon(Icons.Rounded.Edit, "Rename layer", tint = SonoraColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = {
                        val dup = layer.copy(id = java.util.UUID.randomUUID().toString(), name = "${layer.name} Copy")
                        onUpdate(project.copy(spectrumLayers = project.spectrumLayers + dup))
                    },
                ) {
                    Icon(Icons.Rounded.ContentCopy, "Duplicate layer", tint = SonoraColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
                if (project.spectrumLayers.size > 1) {
                    IconButton(
                        onClick = {
                            val list = project.spectrumLayers.filterIndexed { i, _ -> i != idx }
                            onUpdate(project.copy(spectrumLayers = list))
                            onSelectLayerIndex(0)
                        },
                    ) {
                        Icon(Icons.Rounded.Delete, "Delete layer", tint = SonoraColors.StatusError, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    renamingIdx?.let { targetIdx ->
        val targetLayer = project.spectrumLayers.getOrNull(targetIdx)
        if (targetLayer != null) {
            var draftName by remember(targetLayer.id) { mutableStateOf(targetLayer.name) }
            AlertDialog(
                onDismissRequest = { renamingIdx = null },
                containerColor = SonoraColors.BgElevated,
                title = { Text("Rename Layer", color = SonoraColors.TextPrimary) },
                text = {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        singleLine = true,
                        label = { Text("Layer name") },
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (draftName.isNotBlank()) {
                                val next = project.spectrumLayers.toMutableList()
                                next[targetIdx] = targetLayer.copy(name = draftName.trim())
                                onUpdate(project.copy(spectrumLayers = next))
                            }
                            renamingIdx = null
                        },
                    ) { Text("Save", color = SonoraColors.AccentPrimary) }
                },
                dismissButton = {
                    TextButton(onClick = { renamingIdx = null }) {
                        Text("Cancel", color = SonoraColors.TextSecondary)
                    }
                },
            )
        }
    }
}

@Composable
private fun CustomGradientDialog(
    initialStartHex: Long,
    initialEndHex: Long,
    onApply: (Long, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var editingStart by remember { mutableStateOf(true) }
    var startHex by remember(initialStartHex) { mutableLongStateOf(initialStartHex) }
    var endHex by remember(initialEndHex) { mutableLongStateOf(initialEndHex) }

    val activeHex = if (editingStart) startHex else endHex
    val hsvInit = remember(editingStart, activeHex) {
        val out = FloatArray(3)
        android.graphics.Color.colorToHSV(activeHex.toInt(), out)
        out
    }
    var hue by remember(editingStart) { mutableFloatStateOf(hsvInit[0]) }
    var sat by remember(editingStart) { mutableFloatStateOf(hsvInit[1].coerceIn(0.05f, 1f)) }
    var bri by remember(editingStart) { mutableFloatStateOf(hsvInit[2].coerceIn(0.1f, 1f)) }

    fun pushColor(h: Float, s: Float, v: Float) {
        val argb = android.graphics.Color.HSVToColor(255, floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL
        if (editingStart) startHex = argb else endHex = argb
    }

    val quickSwatches = listOf(
        0xFF7C5CFFL, 0xFF00E5C3L, 0xFFFF4D6AL, 0xFFF5A623L, 0xFF38BDF8L, 0xFF818CF8L,
        0xFFA3E635L, 0xFFEC4899L, 0xFFF97316L, 0xFF22C55EL, 0xFFE879F9L, 0xFFF4F6FAL,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SonoraColors.BgElevated,
        title = {
            Text("Custom Gradient", color = SonoraColors.TextPrimary, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Live Gradient Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.horizontalGradient(listOf(Color(startHex), Color(endHex))))
                        .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(10.dp)),
                )

                // Start vs End toggle
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectablePill(
                        label = "Start · #%06X".format(startHex and 0xFFFFFFL),
                        selected = editingStart,
                        accent = Color(startHex),
                        onClick = { editingStart = true },
                        modifier = Modifier.weight(1f),
                    )
                    SelectablePill(
                        label = "End · #%06X".format(endHex and 0xFFFFFFL),
                        selected = !editingStart,
                        accent = Color(endHex),
                        onClick = { editingStart = false },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Quick swatches
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(quickSwatches) { sw ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(sw))
                                .border(
                                    width = if (activeHex == sw) 2.5.dp else 1.dp,
                                    color = if (activeHex == sw) Color.White else SonoraColors.BorderHairline,
                                    shape = CircleShape,
                                )
                                .clickable {
                                    val arr = FloatArray(3)
                                    android.graphics.Color.colorToHSV(sw.toInt(), arr)
                                    hue = arr[0]
                                    sat = arr[1]
                                    bri = arr[2]
                                    if (editingStart) startHex = sw else endHex = sw
                                },
                        )
                    }
                }

                PrecisionSlider(
                    label = "Hue",
                    value = hue,
                    defaultValue = hsvInit[0],
                    range = 0f..360f,
                    unit = "°",
                    decimals = 0,
                    onValueChange = {
                        hue = it
                        pushColor(hue, sat, bri)
                    },
                )
                PrecisionSlider(
                    label = "Saturation",
                    value = sat * 100f,
                    defaultValue = hsvInit[1] * 100f,
                    range = 0f..100f,
                    unit = "%",
                    decimals = 0,
                    onValueChange = {
                        sat = it / 100f
                        pushColor(hue, sat, bri)
                    },
                )
                PrecisionSlider(
                    label = "Brightness",
                    value = bri * 100f,
                    defaultValue = hsvInit[2] * 100f,
                    range = 10f..100f,
                    unit = "%",
                    decimals = 0,
                    onValueChange = {
                        bri = it / 100f
                        pushColor(hue, sat, bri)
                    },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(startHex, endHex) },
                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimary),
                shape = RoundedCornerShape(10.dp),
            ) { Text("Apply", color = SonoraColors.TextPrimary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SonoraColors.TextSecondary)
            }
        },
    )
}

