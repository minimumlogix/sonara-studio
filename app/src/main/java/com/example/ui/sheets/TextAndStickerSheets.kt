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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.GifSearchState
import com.example.data.GifStickerResult
import com.example.model.LyricFontChoice
import com.example.model.SonoraProject
import com.example.model.StickerKind
import com.example.model.StickerOverlayItem
import com.example.model.TextOverlayItem
import com.example.ui.components.PrecisionSlider
import com.example.ui.components.SectionHeader
import com.example.ui.components.SelectablePill
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.SonoraColors
import com.example.ui.theme.SpaceGroteskFontFamily

private val OverlayColorSwatches = listOf(
    0xFFF4F6FAL, 0xFF00E5C3L, 0xFF7C5CFFL, 0xFFFF4D6AL,
    0xFFF5A623L, 0xFF38BDF8L, 0xFFA3E635L, 0xFFEC4899L, 0xFF111319L,
)

object EmojiCatalog {
    val categories: List<Pair<String, List<String>>> = listOf(
        "Music" to listOf("🎧", "🎵", "🎶", "🔥", "⚡", "💿", "📀", "🎹", "🎸", "🎤", "🥁", "📻", "🔊", "🎙️", "🎼", "🪩"),
        "Vibes" to listOf("✨", "🌙", "🌌", "🌃", "🌈", "💫", "🌟", "⭐", "☄️", "🌊", "🌸", "🍃", "☁️", "🌧️", "❄️", "🦋"),
        "Moods" to listOf("😎", "😍", "🥳", "🥹", "😭", "🤯", "🤩", "😴", "🤍", "💜", "🩵", "❤️‍🔥", "🖤", "💯", "👑", "💎"),
        "Signs" to listOf("▶️", "⏸️", "🔁", "NEW", "LIVE", "HOT", "VIP", "TOP", "↗️", "💥", "💢", "💭", "🎯", "🚀", "⏳", "📍"),
    )
}

@Composable
fun TextOverlayToolSheet(
    project: SonoraProject,
    selectedTextId: String?,
    onSelectText: (String?) -> Unit,
    onAddText: () -> Unit,
    onUpdateText: (TextOverlayItem) -> Unit,
    onDeleteText: (String) -> Unit,
) {
    val active = project.textOverlays.find { it.id == selectedTextId } ?: project.textOverlays.firstOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionHeader(title = "Text Overlays (${project.textOverlays.size})")
            Button(
                onClick = onAddText,
                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimary),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("add_text_overlay_btn"),
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Text", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (project.textOverlays.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SonoraColors.BgSurface)
                    .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp))
                    .padding(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Tap Add Text to place titles, handles, or watermarks anywhere on the canvas.",
                    fontSize = 12.sp,
                    color = SonoraColors.TextSecondary,
                )
            }
            return
        }

        TextOverlayChipsRow(
            overlays = project.textOverlays,
            selectedId = active?.id,
            onSelect = { onSelectText(it) },
            onDelete = onDeleteText,
        )

        if (active != null) {
            TextContentEditor(item = active, onUpdate = onUpdateText)
            TextFontPicker(item = active, onUpdate = onUpdateText)
            TextColorPicker(item = active, onUpdate = onUpdateText)
            TextStyleToggles(item = active, onUpdate = onUpdateText)
            PrecisionSlider(
                label = "Font Size",
                value = active.fontSizeSp,
                defaultValue = 26f,
                range = 12f..64f,
                unit = "sp",
                decimals = 0,
                onValueChange = { onUpdateText(active.copy(fontSizeSp = it)) },
            )
            PrecisionSlider(
                label = "Letter Spacing",
                value = active.letterSpacing,
                defaultValue = 0.02f,
                range = -0.05f..0.4f,
                decimals = 2,
                onValueChange = { onUpdateText(active.copy(letterSpacing = it)) },
            )
            PrecisionSlider(
                label = "Opacity",
                value = active.opacity,
                defaultValue = 1f,
                range = 0.1f..1f,
                decimals = 2,
                onValueChange = { onUpdateText(active.copy(opacity = it)) },
            )
            PrecisionSlider(
                label = "Rotation",
                value = active.rotationDeg,
                defaultValue = 0f,
                range = -180f..180f,
                unit = "°",
                decimals = 0,
                onValueChange = { onUpdateText(active.copy(rotationDeg = it)) },
            )
        }
    }
}

@Composable
fun TextOverlayChipsRow(
    overlays: List<TextOverlayItem>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(overlays, key = { it.id }) { item ->
            val selected = item.id == selectedId
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) SonoraColors.AccentPrimary.copy(alpha = 0.18f) else SonoraColors.BgSurface)
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) SonoraColors.AccentPrimary else SonoraColors.BorderHairline,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable { onSelect(item.id) }
                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Text(
                    text = item.text.ifBlank { "Empty" },
                    fontSize = 11.sp,
                    color = if (selected) SonoraColors.TextPrimary else SonoraColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(84.dp),
                )
                IconButton(onClick = { onDelete(item.id) }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete text overlay",
                        tint = SonoraColors.TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun TextContentEditor(
    item: TextOverlayItem,
    onUpdate: (TextOverlayItem) -> Unit,
) {
    OutlinedTextField(
        value = item.text,
        onValueChange = { onUpdate(item.copy(text = it)) },
        label = { Text("Text", fontSize = 11.sp) },
        singleLine = false,
        maxLines = 3,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = SonoraColors.AccentPrimary,
            unfocusedBorderColor = SonoraColors.BorderHairline,
            focusedTextColor = SonoraColors.TextPrimary,
            unfocusedTextColor = SonoraColors.TextPrimary,
            cursorColor = SonoraColors.AccentReactive,
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("text_overlay_input"),
    )
}

@Composable
fun TextFontPicker(
    item: TextOverlayItem,
    onUpdate: (TextOverlayItem) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(LyricFontChoice.entries) { font ->
            val family = when (font) {
                LyricFontChoice.INTER -> InterFontFamily
                LyricFontChoice.SPACE_GROTESK -> SpaceGroteskFontFamily
                LyricFontChoice.PLAYFAIR -> PlayfairDisplayFontFamily
                LyricFontChoice.JETBRAINS_MONO -> JetBrainsMonoFontFamily
            }
            val selected = item.font == font
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) SonoraColors.AccentPrimary.copy(alpha = 0.2f) else SonoraColors.BgSurface)
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) SonoraColors.AccentPrimary else SonoraColors.BorderHairline,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable { onUpdate(item.copy(font = font)) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = font.label,
                    fontFamily = family,
                    fontSize = 12.sp,
                    color = if (selected) SonoraColors.TextPrimary else SonoraColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
fun TextColorPicker(
    item: TextOverlayItem,
    onUpdate: (TextOverlayItem) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(OverlayColorSwatches) { hex ->
            val selected = item.colorHex == hex
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(hex))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) SonoraColors.TextPrimary else SonoraColors.BorderHairline,
                        shape = CircleShape,
                    )
                    .clickable { onUpdate(item.copy(colorHex = hex)) },
            )
        }
    }
}

@Composable
fun TextStyleToggles(
    item: TextOverlayItem,
    onUpdate: (TextOverlayItem) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectablePill(
            label = "Bold",
            selected = item.bold,
            onClick = { onUpdate(item.copy(bold = !item.bold)) },
        )
        SelectablePill(
            label = "Pill BG",
            selected = item.bgPill,
            onClick = { onUpdate(item.copy(bgPill = !item.bgPill)) },
        )
        SelectablePill(
            label = "Shadow",
            selected = item.shadow,
            onClick = { onUpdate(item.copy(shadow = !item.shadow)) },
        )
    }
}

@Composable
fun StickerToolSheet(
    project: SonoraProject,
    selectedStickerId: String?,
    gifState: GifSearchState,
    gifCaching: Boolean,
    onSelectSticker: (String?) -> Unit,
    onAddEmoji: (String) -> Unit,
    onLoadTrendingGifs: () -> Unit,
    onSearchGifs: (String) -> Unit,
    onSelectGif: (GifStickerResult) -> Unit,
    onImportLocalSticker: () -> Unit,
    onUpdateSticker: (StickerOverlayItem) -> Unit,
    onDeleteSticker: (String) -> Unit,
) {
    var mode by remember { mutableStateOf(0) } // 0=Emoji, 1=GIFs, 2=Active
    val active = project.stickers.find { it.id == selectedStickerId } ?: project.stickers.firstOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectablePill(label = "Emoji", selected = mode == 0, onClick = { mode = 0 })
            SelectablePill(label = "GIFs", selected = mode == 1, onClick = { mode = 1 })
            SelectablePill(
                label = "Added (${project.stickers.size})",
                selected = mode == 2,
                onClick = { mode = 2 },
            )
            Spacer(modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = onImportLocalSticker,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("import_local_sticker_btn"),
            ) {
                Icon(Icons.Rounded.Image, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Import", fontSize = 11.sp, color = SonoraColors.TextPrimary)
            }
        }

        when (mode) {
            0 -> StickerEmojiPicker(onPickEmoji = onAddEmoji)
            1 -> StickerGiphyPicker(
                state = gifState,
                isCaching = gifCaching,
                onLoadTrending = onLoadTrendingGifs,
                onSearch = onSearchGifs,
                onSelectGif = onSelectGif,
                onImportLocal = onImportLocalSticker,
            )
            2 -> {
                if (project.stickers.isEmpty()) {
                    Text(
                        text = "No stickers on canvas yet. Pick an emoji, GIF, or local image.",
                        fontSize = 12.sp,
                        color = SonoraColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    StickerActiveList(
                        stickers = project.stickers,
                        selectedId = active?.id,
                        onSelect = onSelectSticker,
                        onDelete = onDeleteSticker,
                    )
                    if (active != null) {
                        PrecisionSlider(
                            label = "Size",
                            value = active.scale,
                            defaultValue = 1f,
                            range = 0.35f..2.6f,
                            unit = "x",
                            decimals = 2,
                            onValueChange = { onUpdateSticker(active.copy(scale = it)) },
                        )
                        PrecisionSlider(
                            label = "Opacity",
                            value = active.opacity,
                            defaultValue = 1f,
                            range = 0.1f..1f,
                            decimals = 2,
                            onValueChange = { onUpdateSticker(active.copy(opacity = it)) },
                        )
                        PrecisionSlider(
                            label = "Rotation",
                            value = active.rotationDeg,
                            defaultValue = 0f,
                            range = -180f..180f,
                            unit = "°",
                            decimals = 0,
                            onValueChange = { onUpdateSticker(active.copy(rotationDeg = it)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StickerEmojiPicker(
    onPickEmoji: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var catIndex by remember { mutableStateOf(0) }
    val current = EmojiCatalog.categories[catIndex]

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(EmojiCatalog.categories.indices.toList()) { idx ->
                SelectablePill(
                    label = EmojiCatalog.categories[idx].first,
                    selected = idx == catIndex,
                    onClick = { catIndex = idx },
                )
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 48.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp, max = 168.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(current.second) { item ->
                val isWordBadge = item.length > 2 && item.all { it.isLetter() }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SonoraColors.BgSurface)
                        .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(10.dp))
                        .clickable { onPickEmoji(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item,
                        fontSize = if (isWordBadge) 10.sp else 21.sp,
                        fontWeight = if (isWordBadge) FontWeight.Bold else FontWeight.Normal,
                        color = if (isWordBadge) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
                        fontFamily = if (isWordBadge) JetBrainsMonoFontFamily else InterFontFamily,
                    )
                }
            }
        }
    }
}

@Composable
fun StickerGiphyPicker(
    state: GifSearchState,
    isCaching: Boolean,
    onLoadTrending: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectGif: (GifStickerResult) -> Unit,
    onImportLocal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (state is GifSearchState.Idle) {
            onLoadTrending()
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search GIPHY stickers...", fontSize = 11.sp, color = SonoraColors.TextMuted) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = SonoraColors.TextMuted, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = {
                            query = ""
                            onLoadTrending()
                        }) {
                            Icon(Icons.Rounded.Close, "Clear search", tint = SonoraColors.TextMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SonoraColors.AccentPrimary,
                    unfocusedBorderColor = SonoraColors.BorderHairline,
                    focusedTextColor = SonoraColors.TextPrimary,
                    unfocusedTextColor = SonoraColors.TextPrimary,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("giphy_search_input"),
            )
            Button(
                onClick = { onSearch(query) },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentPrimary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                modifier = Modifier.testTag("giphy_search_btn"),
            ) {
                Text("Go", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (isCaching) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = SonoraColors.AccentReactive)
                Text("Saving GIF for smooth preview & export...", fontSize = 11.sp, color = SonoraColors.AccentReactive)
            }
        }

        when (state) {
            is GifSearchState.Idle,
            is GifSearchState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = SonoraColors.AccentPrimary)
                }
            }
            is GifSearchState.MissingApiKey -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SonoraColors.BgSurface)
                        .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Key, null, tint = SonoraColors.AccentReactive, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Add GIPHY_API_KEY in AI Studio Secrets",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SonoraColors.TextPrimary,
                        )
                    }
                    Text(
                        text = "Configure your free GIPHY API key to browse live trending GIFs, or import a GIF/PNG directly from your device.",
                        fontSize = 11.sp,
                        color = SonoraColors.TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onImportLocal, shape = RoundedCornerShape(8.dp)) {
                            Icon(Icons.Rounded.Image, null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import Local GIF", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = onLoadTrending, shape = RoundedCornerShape(8.dp)) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", fontSize = 11.sp)
                        }
                    }
                }
            }
            is GifSearchState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SonoraColors.BgSurface)
                        .border(1.dp, SonoraColors.StatusError.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(state.message, fontSize = 11.sp, color = SonoraColors.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onSearch(query) }, shape = RoundedCornerShape(8.dp)) {
                            Text("Retry", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = onImportLocal, shape = RoundedCornerShape(8.dp)) {
                            Text("Import Local", fontSize = 11.sp)
                        }
                    }
                }
            }
            is GifSearchState.Success -> {
                if (state.items.isEmpty()) {
                    Text(
                        text = "No GIFs found for \"${state.query}\". Try another keyword.",
                        fontSize = 11.sp,
                        color = SonoraColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 80.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 186.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(state.items, key = { it.id }) { gif ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SonoraColors.BgSurface)
                                    .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(10.dp))
                                    .clickable(enabled = !isCaching) { onSelectGif(gif) },
                            ) {
                                AsyncImage(
                                    model = gif.previewUrl,
                                    contentDescription = gif.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                    Text(
                        text = "Powered by GIPHY",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        color = SonoraColors.TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
fun StickerActiveList(
    stickers: List<StickerOverlayItem>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(stickers, key = { it.id }) { sticker ->
            val selected = sticker.id == selectedId
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) SonoraColors.AccentPrimary.copy(alpha = 0.18f) else SonoraColors.BgSurface)
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) SonoraColors.AccentPrimary else SonoraColors.BorderHairline,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable { onSelect(sticker.id) }
                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Text(
                    text = if (sticker.kind == StickerKind.EMOJI) sticker.value else (sticker.label.ifBlank { "GIF" }),
                    fontSize = if (sticker.kind == StickerKind.EMOJI) 16.sp else 11.sp,
                    color = SonoraColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = { onDelete(sticker.id) }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove sticker",
                        tint = SonoraColors.TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
