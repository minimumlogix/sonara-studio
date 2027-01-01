package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.audio.FftSnapshot
import com.example.model.FrequencyBand
import com.example.model.ModTarget
import com.example.model.ModulationBinding
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors

/**
 * Tactile Precision Slider following the Sonora Studio spec:
 * - Tabular monospace right-aligned numeric pill (tap to type exact value)
 * - Double-tap label to reset to default
 * - Optional tiny Wave Icon beside animatable parameters to open Modulation Binding popover
 * - Pulsing cyan dot indicator when audio-bound
 */
@Composable
fun PrecisionSlider(
    label: String,
    value: Float,
    defaultValue: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    unit: String = "",
    decimals: Int = 2,
    isAudioBound: Boolean = false,
    onModulateClick: (() -> Unit)? = null,
    testTag: String? = null,
    modifier: Modifier = Modifier,
) {
    var showEditDialog by remember { mutableStateOf(false) }
    val activeColor = if (isAudioBound) SonoraColors.AccentReactive else SonoraColors.AccentPrimary
    val formatted = if (decimals == 0) "${value.toInt()}$unit" else "%.${decimals}f$unit".format(value)

    val pulseAlpha by if (isAudioBound) {
        rememberInfiniteTransition(label = "mod_pulse").animateFloat(
            initialValue = 0.4f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "mod_alpha",
        )
    } else remember { mutableStateOf(1f) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .pointerInput(defaultValue) {
                        detectTapGestures(onDoubleTap = { onValueChange(defaultValue) })
                    },
            ) {
                if (isAudioBound) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(SonoraColors.AccentReactive.copy(alpha = pulseAlpha)),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = label.uppercase(),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.5.sp,
                    color = SonoraColors.TextSecondary,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onModulateClick != null) {
                    IconButton(onClick = onModulateClick) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Bind $label to audio frequency",
                            tint = if (isAudioBound) SonoraColors.AccentReactive else SonoraColors.TextMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SonoraColors.BgElevated)
                        .border(1.dp, SonoraColors.BorderHairline, RoundedCornerShape(6.dp))
                        .clickable { showEditDialog = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = formatted,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = if (isAudioBound) SonoraColors.AccentReactive else SonoraColors.TextPrimary,
                    )
                }
            }
        }

        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
            colors = SliderDefaults.colors(
                thumbColor = activeColor,
                activeTrackColor = activeColor,
                inactiveTrackColor = SonoraColors.BgElevatedHigh,
            ),
        )
    }

    if (showEditDialog) {
        var input by remember { mutableStateOf(if (decimals == 0) value.toInt().toString() else "%.${decimals}f".format(value)) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = SonoraColors.BgElevated,
            title = { Text("Set $label", color = SonoraColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    suffix = if (unit.isNotEmpty()) {
                        { Text(unit, color = SonoraColors.TextSecondary) }
                    } else null,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        input.toFloatOrNull()?.let {
                            onValueChange(it.coerceIn(range.start, range.endInclusive))
                        }
                        showEditDialog = false
                    },
                ) { Text("Apply", color = SonoraColors.AccentPrimary) }
            },
            dismissButton = {
                TextButton(onClick = {
                    onValueChange(defaultValue)
                    showEditDialog = false
                }) { Text("Reset", color = SonoraColors.TextSecondary) }
            },
        )
    }
}

@Composable
fun ModulationBindingDialog(
    target: ModTarget,
    existing: ModulationBinding?,
    fft: FftSnapshot,
    onSave: (ModulationBinding) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var band by remember { mutableStateOf(existing?.band ?: FrequencyBand.BASS) }
    var amount by remember { mutableStateOf(existing?.amount ?: 0.55f) }
    var attack by remember { mutableStateOf(existing?.attack ?: 0.45f) }
    var release by remember { mutableStateOf(existing?.release ?: 0.25f) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SonoraColors.BgElevated,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SonoraColors.BorderSubtle, RoundedCornerShape(20.dp)),
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Audio Modulation",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = SonoraColors.TextPrimary,
                        )
                        Text(
                            text = target.label,
                            fontSize = 12.sp,
                            color = SonoraColors.AccentReactive,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(SonoraColors.AccentReactive),
                    )
                }

                // Live Frequency Band Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FrequencyBand.entries.forEach { b ->
                        val selected = b == band
                        val level = fft.energyFor(b).coerceIn(0.08f, 1f)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) SonoraColors.AccentReactiveSoft else SonoraColors.BgSurface)
                                .border(
                                    1.dp,
                                    if (selected) SonoraColors.AccentReactive else SonoraColors.BorderHairline,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable { band = b }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(24.dp)
                                    .width(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(SonoraColors.BgElevatedHigh),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height((24f * level).dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (selected) SonoraColors.AccentReactive else SonoraColors.TextMuted),
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = b.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (selected) SonoraColors.AccentReactive else SonoraColors.TextSecondary,
                            )
                            Text(
                                text = b.hzRange.substringBefore(" "),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                color = SonoraColors.TextMuted,
                            )
                        }
                    }
                }

                PrecisionSlider(
                    label = "Amount",
                    value = amount * 100f,
                    defaultValue = 55f,
                    range = -100f..100f,
                    onValueChange = { amount = it / 100f },
                    unit = "%",
                    decimals = 0,
                    isAudioBound = true,
                )
                PrecisionSlider(
                    label = "Attack",
                    value = attack,
                    defaultValue = 0.45f,
                    range = 0.05f..0.95f,
                    onValueChange = { attack = it },
                )
                PrecisionSlider(
                    label = "Release",
                    value = release,
                    defaultValue = 0.25f,
                    range = 0.05f..0.85f,
                    onValueChange = { release = it },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (existing != null) {
                        TextButton(onClick = {
                            onRemove()
                            onDismiss()
                        }) { Text("Unbind", color = SonoraColors.StatusError) }
                    } else Spacer(modifier = Modifier.width(8.dp))

                    Row {
                        TextButton(onClick = onDismiss) {
                            Text("Cancel", color = SonoraColors.TextSecondary)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        TextButton(onClick = {
                            onSave(
                                ModulationBinding(
                                    id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                                    target = target,
                                    band = band,
                                    amount = amount,
                                    attack = attack,
                                    release = release,
                                ),
                            )
                            onDismiss()
                        }) { Text("Bind", color = SonoraColors.AccentReactive, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.8.sp,
            color = SonoraColors.TextMuted,
        )
        trailing?.invoke()
    }
}

@Composable
fun SelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accent: Color = SonoraColors.AccentPrimary,
    testTag: String? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.18f) else SonoraColors.BgSurface)
            .border(1.dp, if (selected) accent else SonoraColors.BorderHairline, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = if (selected) SonoraColors.TextPrimary else SonoraColors.TextSecondary,
            maxLines = 1,
        )
    }
}
