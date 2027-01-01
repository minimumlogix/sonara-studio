package com.example.ui.sheets

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AssetMapper
import com.example.model.AspectRatioPreset
import com.example.model.TemplatePreset
import com.example.ui.components.SelectablePill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors
import com.example.ui.theme.SpaceGroteskFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateGallerySheet(
    templates: List<TemplatePreset>,
    onApplyTemplate: (TemplatePreset) -> Unit,
    onExportTemplate: (TemplatePreset) -> Unit,
    onDeleteTemplate: (TemplatePreset) -> Unit,
    onImportBundle: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var category by remember { mutableStateOf("All") }
    val categories = listOf("All", "16:9", "9:16", "1:1", "Custom")

    val filtered = remember(templates, category) {
        when (category) {
            "16:9" -> templates.filter { it.aspectRatio == AspectRatioPreset.RATIO_16_9 }
            "9:16" -> templates.filter { it.aspectRatio == AspectRatioPreset.RATIO_9_16 }
            "1:1" -> templates.filter { it.aspectRatio == AspectRatioPreset.RATIO_1_1 }
            "Custom" -> templates.filter { it.id.startsWith("custom-") || !it.id.startsWith("tpl-") }
            else -> templates
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SonoraColors.BgElevated,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Template Gallery",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = SonoraColors.TextPrimary,
                    )
                    Text(
                        text = "${filtered.size} offline presets · .sntpl / .sonora",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = SonoraColors.TextMuted,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = onImportBundle,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("gallery_import_bundle_btn"),
                    ) {
                        Icon(Icons.Rounded.FileUpload, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import", fontSize = 11.sp, color = SonoraColors.TextPrimary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close gallery", tint = SonoraColors.TextMuted)
                    }
                }
            }

            // Category Pills
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    SelectablePill(
                        label = cat,
                        selected = category == cat,
                        accent = if (cat == "Custom") SonoraColors.AccentReactive else SonoraColors.AccentPrimary,
                        onClick = { category = cat },
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SonoraColors.BgSurface)
                        .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("No templates in $category", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = SonoraColors.TextPrimary)
                        Text("Save any project as a preset or import a .sntpl bundle", fontSize = 11.sp, color = SonoraColors.TextMuted)
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(filtered, key = { it.id }) { tpl ->
                        val isCustom = !tpl.id.startsWith("tpl-")
                        val previewRes = AssetMapper.drawableResFor(tpl.previewAssetId)
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(SonoraColors.BgSurface)
                                .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp))
                                .clickable { onApplyTemplate(tpl) },
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 10f)
                                    .background(SonoraColors.BgCanvas),
                            ) {
                                if (previewRes != 0) {
                                    Image(
                                        painter = painterResource(previewRes),
                                        contentDescription = tpl.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0D0E12)))),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xBB0D0E12))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = tpl.aspectRatio.label,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        color = SonoraColors.AccentReactive,
                                    )
                                }
                                if (isCustom) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(SonoraColors.AccentPrimary.copy(alpha = 0.85f))
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                    ) {
                                        Text("CUSTOM", fontFamily = JetBrainsMonoFontFamily, fontSize = 8.sp, color = Color.White)
                                    }
                                }
                            }
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = tpl.name,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = SonoraColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = tpl.subtitle,
                                    fontSize = 10.sp,
                                    color = SonoraColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Button(
                                        onClick = { onApplyTemplate(tpl) },
                                        colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimary),
                                        shape = RoundedCornerShape(6.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    ) {
                                        Text("Use", fontSize = 10.sp)
                                    }
                                    Row {
                                        IconButton(onClick = { onExportTemplate(tpl) }) {
                                            Icon(Icons.Rounded.FileDownload, "Export template", tint = SonoraColors.TextSecondary, modifier = Modifier.size(16.dp))
                                        }
                                        if (isCustom) {
                                            IconButton(onClick = { onDeleteTemplate(tpl) }) {
                                                Icon(Icons.Rounded.DeleteOutline, "Delete template", tint = SonoraColors.StatusError, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
