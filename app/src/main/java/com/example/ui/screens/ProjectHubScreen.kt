package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.model.AspectRatioPreset
import com.example.model.BundledAsset
import com.example.model.ExportJob
import com.example.model.SonoraProject
import com.example.model.TemplatePreset
import com.example.model.formatTimecode
import com.example.ui.components.SectionHeader
import com.example.ui.components.SelectablePill
import com.example.ui.sheets.ExportQueueBanner
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors
import com.example.ui.theme.SpaceGroteskFontFamily

enum class QuickStartKind { BLANK, YOUTUBE_16_9, REELS_9_16, LOFI_VINYL }

@Composable
fun ProjectHubScreen(
    projects: List<SonoraProject>,
    templates: List<TemplatePreset>,
    exportJobs: List<ExportJob> = emptyList(),
    onOpenProject: (SonoraProject) -> Unit,
    onQuickStart: (QuickStartKind) -> Unit,
    onApplyTemplate: (TemplatePreset) -> Unit,
    onDeleteTemplate: (TemplatePreset) -> Unit = {},
    onDuplicateProject: (SonoraProject) -> Unit,
    onRenameProject: (SonoraProject, String) -> Unit,
    onExportBundle: (SonoraProject) -> Unit,
    onDeleteProject: (SonoraProject) -> Unit,
    onImportBundle: () -> Unit = {},
    onOpenTemplateGallery: () -> Unit = {},
    onOpenExportQueue: () -> Unit = {},
    onOpenSettings: () -> Unit,
) {
    var renameTarget by remember { mutableStateOf<SonoraProject?>(null) }
    var deleteTemplateTarget by remember { mutableStateOf<TemplatePreset?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedRatio by remember { mutableStateOf<AspectRatioPreset?>(null) }

    val activeExportCount = remember(exportJobs) { exportJobs.count { it.isActive } }
    val filteredProjects = remember(projects, searchQuery, selectedRatio) {
        val q = searchQuery.trim().lowercase()
        projects.filter { project ->
            val matchesRatio = selectedRatio == null || project.aspectRatio == selectedRatio
            val matchesQuery = q.isEmpty() ||
                project.name.lowercase().contains(q) ||
                project.widgets.trackTitle.lowercase().contains(q) ||
                project.widgets.artistName.lowercase().contains(q)
            matchesRatio && matchesQuery
        }
    }

    Scaffold(
        containerColor = SonoraColors.BgCanvas,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onQuickStart(QuickStartKind.BLANK) },
                containerColor = SonoraColors.AccentPrimary,
                contentColor = SonoraColors.TextPrimary,
                shape = CircleShape,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("fab_new_project"),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = {
                    Text(
                        text = "New Project",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                },
            )
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 172.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 96.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(SonoraColors.AccentPrimary, SonoraColors.AccentReactive),
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = SonoraColors.BgCanvas,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "SONORA",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                letterSpacing = 2.sp,
                                color = SonoraColors.TextPrimary,
                            )
                            Text(
                                text = "STUDIO",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                letterSpacing = 2.5.sp,
                                color = SonoraColors.TextMuted,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Offline Mode Privacy Shield Badge
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SonoraColors.BgElevated)
                                .border(1.dp, SonoraColors.BorderHairline, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(SonoraColors.StatusOffline),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = "Offline mode active",
                                tint = SonoraColors.StatusOffline,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Offline",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = SonoraColors.TextSecondary,
                            )
                        }
                        IconButton(
                            onClick = onImportBundle,
                            modifier = Modifier.testTag("hub_import_bundle_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileUpload,
                                contentDescription = "Import project or template bundle",
                                tint = SonoraColors.AccentReactive,
                            )
                        }
                        Box(contentAlignment = Alignment.Center) {
                            IconButton(
                                onClick = onOpenExportQueue,
                                modifier = Modifier.testTag("hub_export_queue_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = "Export queue",
                                    tint = if (activeExportCount > 0) SonoraColors.AccentReactive else SonoraColors.TextSecondary,
                                )
                            }
                            if (activeExportCount > 0) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 6.dp, end = 6.dp)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(SonoraColors.AccentPrimary),
                                ) {
                                    Text(
                                        text = if (activeExportCount > 9) "9+" else activeExportCount.toString(),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        color = SonoraColors.TextPrimary,
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("hub_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Studio settings",
                                tint = SonoraColors.TextSecondary,
                            )
                        }
                    }
                }
            }

            // Live Background Export Banner
            if (activeExportCount > 0) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ExportQueueBanner(
                        jobs = exportJobs,
                        onClick = onOpenExportQueue,
                    )
                }
            }

            // Quick Start Carousel
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Quick Start")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            QuickStartCard(
                                title = "New Blank",
                                subtitle = "Custom canvas",
                                icon = Icons.Rounded.AutoAwesome,
                                accent = SonoraColors.AccentPrimary,
                                assetId = BundledAsset.DARK_GRADIENT.id,
                                testTag = "quick_start_blank",
                                onClick = { onQuickStart(QuickStartKind.BLANK) },
                            )
                        }
                        item {
                            QuickStartCard(
                                title = "16:9 YouTube",
                                subtitle = "Radial visualizer",
                                icon = Icons.Rounded.Movie,
                                accent = SonoraColors.AccentReactive,
                                assetId = BundledAsset.OBSIDIAN_AURORA.id,
                                testTag = "quick_start_youtube",
                                onClick = { onQuickStart(QuickStartKind.YOUTUBE_16_9) },
                            )
                        }
                        item {
                            QuickStartCard(
                                title = "9:16 Reels",
                                subtitle = "Lyric cut + rain",
                                icon = Icons.Rounded.Smartphone,
                                accent = Color(0xFF38BDF8),
                                assetId = BundledAsset.MIDNIGHT_RAIN.id,
                                testTag = "quick_start_reels",
                                onClick = { onQuickStart(QuickStartKind.REELS_9_16) },
                            )
                        }
                        item {
                            QuickStartCard(
                                title = "Lo-Fi Vinyl",
                                subtitle = "Turntable loop",
                                icon = Icons.Outlined.Album,
                                accent = SonoraColors.StatusWarning,
                                assetId = BundledAsset.LOFI_VINYL.id,
                                testTag = "quick_start_vinyl",
                                onClick = { onQuickStart(QuickStartKind.LOFI_VINYL) },
                            )
                        }
                    }
                }
            }

            // Saved Templates Strip
            if (templates.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SectionHeader(
                            title = "Saved Templates (.sntpl)",
                            trailing = {
                                TextButton(
                                    onClick = onOpenTemplateGallery,
                                    modifier = Modifier.testTag("hub_open_gallery_button"),
                                ) {
                                    Text(
                                        text = "Browse All",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = SonoraColors.AccentReactive,
                                    )
                                }
                            },
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(templates, key = { it.id }) { template ->
                                TemplateChipCard(
                                    template = template,
                                    canDelete = !template.id.startsWith("tpl-"),
                                    onClick = { onApplyTemplate(template) },
                                    onDelete = { deleteTemplateTarget = template },
                                )
                            }
                        }
                    }
                }
            }

            // Recent Projects Section Header + Search & Aspect Ratio Filters
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SectionHeader(
                        title = "Recent Projects",
                        trailing = {
                            Text(
                                text = if (filteredProjects.size == projects.size) {
                                    "${projects.size} LOCAL"
                                } else {
                                    "${filteredProjects.size}/${projects.size} SHOWN"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = SonoraColors.TextMuted,
                            )
                        },
                    )
                    if (projects.isNotEmpty()) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    "Search sessions, tracks, or artists…",
                                    fontSize = 12.sp,
                                    color = SonoraColors.TextMuted,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Search,
                                    contentDescription = "Search projects",
                                    tint = SonoraColors.TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Clear search",
                                            tint = SonoraColors.TextSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            } else null,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SonoraColors.AccentPrimary,
                                unfocusedBorderColor = SonoraColors.BorderHairline,
                                focusedContainerColor = SonoraColors.BgSurface,
                                unfocusedContainerColor = SonoraColors.BgSurface,
                                focusedTextColor = SonoraColors.TextPrimary,
                                unfocusedTextColor = SonoraColors.TextPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hub_search_input"),
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                SelectablePill(
                                    label = "All",
                                    selected = selectedRatio == null,
                                    onClick = { selectedRatio = null },
                                )
                            }
                            items(AspectRatioPreset.entries) { ratio ->
                                SelectablePill(
                                    label = ratio.label,
                                    selected = selectedRatio == ratio,
                                    accent = SonoraColors.AccentReactive,
                                    onClick = { selectedRatio = if (selectedRatio == ratio) null else ratio },
                                )
                            }
                        }
                    }
                }
            }

            if (projects.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SonoraColors.BgSurface)
                            .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(16.dp))
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = null,
                            tint = SonoraColors.AccentPrimary,
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No projects yet",
                            fontWeight = FontWeight.SemiBold,
                            color = SonoraColors.TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Choose a Quick Start preset above to launch your first offline spectrum video.",
                            fontSize = 12.sp,
                            color = SonoraColors.TextSecondary,
                        )
                    }
                }
            } else if (filteredProjects.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SonoraColors.BgSurface)
                            .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(16.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "No matching projects",
                            fontWeight = FontWeight.SemiBold,
                            color = SonoraColors.TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Try a different search term or aspect ratio filter.",
                            fontSize = 12.sp,
                            color = SonoraColors.TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                searchQuery = ""
                                selectedRatio = null
                            },
                        ) {
                            Text("Clear Filters", color = SonoraColors.AccentReactive)
                        }
                    }
                }
            } else {
                items(filteredProjects, key = { it.id }) { project ->
                    ProjectGridCard(
                        project = project,
                        onOpen = { onOpenProject(project) },
                        onDuplicate = { onDuplicateProject(project) },
                        onRename = { renameTarget = project },
                        onExportBundle = { onExportBundle(project) },
                        onDelete = { onDeleteProject(project) },
                    )
                }
            }
        }
    }

    renameTarget?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = SonoraColors.BgElevated,
            title = { Text("Rename Project", color = SonoraColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("Project name") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newName.isNotBlank()) onRenameProject(target, newName.trim())
                        renameTarget = null
                    },
                ) { Text("Save", color = SonoraColors.AccentPrimary) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel", color = SonoraColors.TextSecondary)
                }
            },
        )
    }

    deleteTemplateTarget?.let { tpl ->
        AlertDialog(
            onDismissRequest = { deleteTemplateTarget = null },
            containerColor = SonoraColors.BgElevated,
            title = { Text("Delete Template?", color = SonoraColors.TextPrimary) },
            text = {
                Text(
                    "Remove \"${tpl.name}\" from your saved local templates?",
                    fontSize = 13.sp,
                    color = SonoraColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTemplate(tpl)
                        deleteTemplateTarget = null
                    },
                ) { Text("Delete", color = SonoraColors.StatusError) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTemplateTarget = null }) {
                    Text("Cancel", color = SonoraColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun QuickStartCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    assetId: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val res = AssetMapper.drawableResFor(assetId)
    val isInspection = LocalInspectionMode.current
    Box(
        modifier = Modifier
            .width(148.dp)
            .height(98.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SonoraColors.BgElevated)
            .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        if (res != 0) {
            val previewPainter = if (isInspection) painterResource(res) else null
            AsyncImage(
                model = res,
                contentDescription = title,
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.85f)),
                        ),
                    ),
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(size.width * 0.8f, size.height * 0.2f),
                        radius = size.width * 0.7f,
                    ),
                    radius = size.width * 0.7f,
                    center = Offset(size.width * 0.8f, size.height * 0.2f),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Column {
                Text(
                    text = title,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = SonoraColors.TextPrimary,
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = SonoraColors.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TemplateChipCard(
    template: TemplatePreset,
    canDelete: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val res = AssetMapper.drawableResFor(template.previewAssetId)
    val isInspection = LocalInspectionMode.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(if (canDelete) 224.dp else 196.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SonoraColors.BgSurface)
            .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = if (canDelete) 0.dp else 8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SonoraColors.BgElevated),
        ) {
            if (res != 0) {
                val previewPainter = if (isInspection) painterResource(res) else null
                AsyncImage(
                    model = res,
                    contentDescription = template.name,
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = template.name,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = SonoraColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = template.subtitle,
                fontSize = 10.sp,
                color = SonoraColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (canDelete) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_template_${template.id}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete template",
                    tint = SonoraColors.TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ProjectGridCard(
    project: SonoraProject,
    onOpen: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onExportBundle: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val bgRes = AssetMapper.drawableResFor(project.media.backgroundAssetId)
    val isInspection = LocalInspectionMode.current
    val firstLayer = project.spectrumLayers.firstOrNull()
    val startCol = firstLayer?.let { Color(it.startColorHex) } ?: SonoraColors.AccentPrimary
    val endCol = firstLayer?.let { Color(it.endColorHex) } ?: SonoraColors.AccentReactive

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SonoraColors.BgSurface)
            .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
            .testTag("project_card_${project.id}"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .background(SonoraColors.BgCanvas),
        ) {
            val bgModel: Any? = if (!project.media.backgroundHidden) {
                project.media.customBackgroundUri ?: bgRes.takeIf { it != 0 }
            } else null
            if (bgModel != null) {
                val previewPainter = if (isInspection && bgRes != 0) painterResource(bgRes) else null
                AsyncImage(
                    model = bgModel,
                    contentDescription = project.name,
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f)),
            )
            // Mini spectrum preview bars
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
            ) {
                val count = 14
                val step = size.width / count
                for (i in 0 until count) {
                    val h = size.height * (0.28f + 0.65f * kotlin.math.abs(kotlin.math.sin(i * 0.7f + 0.5f)))
                    val col = if (i % 2 == 0) startCol else endCol
                    drawLine(
                        color = col.copy(alpha = 0.9f),
                        start = Offset(i * step + step * 0.5f, size.height),
                        end = Offset(i * step + step * 0.5f, size.height - h),
                        strokeWidth = (step * 0.48f).coerceAtLeast(3f),
                    )
                }
            }
            // Ratio chip
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = project.aspectRatio.label,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    color = SonoraColors.TextPrimary,
                )
            }
            // Duration badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = formatTimecode(project.audio.durationMs),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    color = SonoraColors.TextPrimary,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = SonoraColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${project.spectrumLayers.size} layer${if (project.spectrumLayers.size == 1) "" else "s"} • ${project.lyrics.lines.size} lines",
                    fontSize = 10.sp,
                    color = SonoraColors.TextMuted,
                    maxLines = 1,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "Project options",
                        tint = SonoraColors.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = SonoraColors.BgElevated,
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename", color = SonoraColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = SonoraColors.TextSecondary) },
                        onClick = { menuExpanded = false; onRename() },
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate", color = SonoraColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, tint = SonoraColors.TextSecondary) },
                        onClick = { menuExpanded = false; onDuplicate() },
                    )
                    DropdownMenuItem(
                        text = { Text("Export .sonora", color = SonoraColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.FolderZip, null, tint = SonoraColors.TextSecondary) },
                        onClick = { menuExpanded = false; onExportBundle() },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = SonoraColors.StatusError) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = SonoraColors.StatusError) },
                        onClick = { menuExpanded = false; onDelete() },
                    )
                }
            }
        }
    }
}
