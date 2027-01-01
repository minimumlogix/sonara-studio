package com.example.ui.sheets

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ExportFormat
import com.example.model.ExportJob
import com.example.model.ExportJobStatus
import com.example.model.formatTimecode
import com.example.ui.components.SelectablePill
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SonoraColors

private enum class QueueFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    DONE("Done"),
    FAILED("Issues"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportQueueSheet(
    jobs: List<ExportJob>,
    onCancelJob: (String) -> Unit,
    onRetryJob: (String) -> Unit,
    onDeleteJob: (String) -> Unit,
    onOpenOutput: (ExportJob) -> Unit,
    onShareOutput: (ExportJob) -> Unit,
    onCancelAll: () -> Unit,
    onClearFinished: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filter by remember { mutableStateOf(QueueFilter.ALL) }

    val activeCount = jobs.count { it.isActive }
    val doneCount = jobs.count { it.status == ExportJobStatus.COMPLETED }
    val issueCount = jobs.count { it.status == ExportJobStatus.FAILED || it.status == ExportJobStatus.CANCELLED }
    val finishedCount = doneCount + issueCount

    val filteredJobs = remember(jobs, filter) {
        when (filter) {
            QueueFilter.ALL -> jobs
            QueueFilter.ACTIVE -> jobs.filter { it.isActive }
            QueueFilter.DONE -> jobs.filter { it.status == ExportJobStatus.COMPLETED }
            QueueFilter.FAILED -> jobs.filter { it.status == ExportJobStatus.FAILED || it.status == ExportJobStatus.CANCELLED }
        }
    }

    val queuedPositions = remember(jobs) {
        var pos = 0
        buildMap {
            jobs.filter { it.status == ExportJobStatus.QUEUED }
                .sortedBy { it.createdAt }
                .forEach { put(it.id, ++pos) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SonoraColors.BgElevated,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Export Queue",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = SonoraColors.TextPrimary,
                        )
                        if (activeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(SonoraColors.AccentPrimary.copy(alpha = 0.2f))
                                    .border(1.dp, SonoraColors.AccentPrimary.copy(alpha = 0.5f), CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "$activeCount active",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = SonoraColors.AccentPrimary,
                                )
                            }
                        }
                    }
                    Text(
                        text = if (jobs.isEmpty()) {
                            "Background renders stay active even when you close the editor"
                        } else {
                            "$activeCount active · $doneCount saved" + if (issueCount > 0) " · $issueCount stopped" else ""
                        },
                        fontSize = 11.sp,
                        color = SonoraColors.TextMuted,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_queue_button")) {
                    Icon(Icons.Rounded.Close, "Close export queue", tint = SonoraColors.TextSecondary)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Filter Pills + Bulk Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    item {
                        SelectablePill(
                            label = "All (${jobs.size})",
                            selected = filter == QueueFilter.ALL,
                            onClick = { filter = QueueFilter.ALL },
                        )
                    }
                    item {
                        SelectablePill(
                            label = "Active ($activeCount)",
                            selected = filter == QueueFilter.ACTIVE,
                            accent = SonoraColors.AccentPrimary,
                            onClick = { filter = QueueFilter.ACTIVE },
                        )
                    }
                    item {
                        SelectablePill(
                            label = "Done ($doneCount)",
                            selected = filter == QueueFilter.DONE,
                            accent = SonoraColors.AccentReactive,
                            onClick = { filter = QueueFilter.DONE },
                        )
                    }
                    if (issueCount > 0) {
                        item {
                            SelectablePill(
                                label = "Issues ($issueCount)",
                                selected = filter == QueueFilter.FAILED,
                                accent = SonoraColors.StatusError,
                                onClick = { filter = QueueFilter.FAILED },
                            )
                        }
                    }
                }
            }

            if (activeCount > 0 || finishedCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (activeCount > 0) {
                        TextButton(
                            onClick = onCancelAll,
                            modifier = Modifier.testTag("queue_cancel_all_button"),
                        ) {
                            Text("Cancel All", fontSize = 12.sp, color = SonoraColors.StatusError)
                        }
                    }
                    if (finishedCount > 0) {
                        TextButton(
                            onClick = onClearFinished,
                            modifier = Modifier.testTag("queue_clear_done_button"),
                        ) {
                            Text("Clear Done", fontSize = 12.sp, color = SonoraColors.TextSecondary)
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (filteredJobs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 210.dp)
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(SonoraColors.BgSurface)
                            .border(1.dp, SonoraColors.BorderHairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = SonoraColors.TextMuted,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (jobs.isEmpty()) "Your export queue is empty" else "No exports in this filter",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = SonoraColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Queue MP4 videos, M4A tracks, or snapshots from the editor to render sequentially in the background.",
                        fontSize = 11.sp,
                        color = SonoraColors.TextMuted,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(filteredJobs, key = { _, j -> j.id }) { _, job ->
                        ExportQueueJobCard(
                            job = job,
                            queuePosition = queuedPositions[job.id],
                            onCancel = { onCancelJob(job.id) },
                            onRetry = { onRetryJob(job.id) },
                            onDelete = { onDeleteJob(job.id) },
                            onOpen = { onOpenOutput(job) },
                            onShare = { onShareOutput(job) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportQueueJobCard(
    job: ExportJob,
    queuePosition: Int?,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
) {
    val accentColor = when (job.status) {
        ExportJobStatus.RUNNING -> SonoraColors.AccentPrimary
        ExportJobStatus.QUEUED -> SonoraColors.StatusWarning
        ExportJobStatus.COMPLETED -> SonoraColors.AccentReactive
        ExportJobStatus.FAILED -> SonoraColors.StatusError
        ExportJobStatus.CANCELLED -> SonoraColors.TextMuted
    }
    val fmtIcon = when (job.format) {
        ExportFormat.VIDEO_MP4 -> Icons.Outlined.Movie
        ExportFormat.AUDIO_M4A -> Icons.Outlined.AudioFile
        ExportFormat.IMAGE_PNG, ExportFormat.IMAGE_JPG -> Icons.Outlined.Image
    }
    val animatedProgress by animateFloatAsState(
        targetValue = job.progress.coerceIn(0f, 1f),
        animationSpec = spring(),
        label = "jobProgress",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SonoraColors.BgSurface)
            .border(
                width = 1.dp,
                color = if (job.status == ExportJobStatus.RUNNING) {
                    SonoraColors.AccentPrimary.copy(alpha = 0.55f)
                } else {
                    SonoraColors.BorderHairline
                },
                shape = RoundedCornerShape(14.dp),
            )
            .padding(12.dp)
            .testTag("export_job_card_${job.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(fmtIcon, contentDescription = job.format.label, tint = accentColor, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.projectName,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = SonoraColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(job.format.extension.uppercase())
                            if (job.format != ExportFormat.AUDIO_M4A) {
                                append(" · ${job.ratioLabel} · ${job.resolution.label}")
                            }
                            if (job.format == ExportFormat.VIDEO_MP4) {
                                append(" · ${job.fps}fps · ${formatTimecode(job.durationSec * 1000L)}")
                            }
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = SonoraColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Status pill
            val badgeText = if (job.status == ExportJobStatus.QUEUED && queuePosition != null) {
                "#$queuePosition Queued"
            } else {
                job.status.label
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                val sIcon = when (job.status) {
                    ExportJobStatus.COMPLETED -> Icons.Outlined.CheckCircle
                    ExportJobStatus.FAILED -> Icons.Outlined.ErrorOutline
                    ExportJobStatus.QUEUED -> Icons.Outlined.Schedule
                    else -> null
                }
                if (sIcon != null) {
                    Icon(sIcon, null, tint = accentColor, modifier = Modifier.size(12.dp))
                }
                Text(
                    text = badgeText,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    color = accentColor,
                )
            }
        }

        // Progress bar for active running job
        if (job.status == ExportJobStatus.RUNNING) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = SonoraColors.AccentPrimary,
                    trackColor = SonoraColors.BgElevatedHigh,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = job.statusText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = SonoraColors.TextSecondary,
                    )
                    Text(
                        text = "${(job.progress * 100).toInt().coerceIn(0, 100)}%" +
                            if (job.speedMultiplier > 0f) " · %.1f×".format(job.speedMultiplier) else "",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        color = SonoraColors.AccentReactive,
                    )
                }
            }
        }

        // Completed output path
        if (job.status == ExportJobStatus.COMPLETED && !job.outputPath.isNullOrBlank()) {
            Text(
                text = job.outputPath,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = SonoraColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Failed reason
        if (job.status == ExportJobStatus.FAILED && !job.errorMessage.isNullOrBlank()) {
            Text(
                text = job.errorMessage,
                fontSize = 11.sp,
                color = SonoraColors.StatusError,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Card Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (job.status) {
                    ExportJobStatus.COMPLETED -> {
                        if (!job.outputUri.isNullOrBlank()) {
                            Button(
                                onClick = onOpen,
                                colors = ButtonDefaults.buttonColors(containerColor = SonoraColors.AccentReactive),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, null, tint = SonoraColors.BgCanvas, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Open", color = SonoraColors.BgCanvas, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = onShare,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Outlined.Share, null, tint = SonoraColors.TextPrimary, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share", color = SonoraColors.TextPrimary, fontSize = 12.sp)
                            }
                        }
                    }
                    ExportJobStatus.FAILED, ExportJobStatus.CANCELLED -> {
                        OutlinedButton(
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.Refresh, null, tint = SonoraColors.AccentPrimary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Retry", color = SonoraColors.AccentPrimary, fontSize = 12.sp)
                        }
                    }
                    ExportJobStatus.RUNNING, ExportJobStatus.QUEUED -> {
                        OutlinedButton(
                            onClick = onCancel,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Cancel, null, tint = SonoraColors.StatusError, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cancel", color = SonoraColors.StatusError, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (job.isFinished) {
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_job_${job.id}")) {
                    Icon(Icons.Outlined.DeleteOutline, "Remove from queue", tint = SonoraColors.TextMuted)
                }
            }
        }
    }
}

/** Compact live progress banner shown in Hub / Editor when background exports are running or queued. */
@Composable
fun ExportQueueBanner(
    jobs: List<ExportJob>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = jobs.filter { it.isActive }
    val running = active.firstOrNull { it.status == ExportJobStatus.RUNNING } ?: active.firstOrNull() ?: return
    val pct = (running.progress * 100).toInt().coerceIn(0, 100)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SonoraColors.BgElevated)
            .border(1.dp, SonoraColors.AccentPrimary.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("export_queue_live_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(SonoraColors.AccentPrimary.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(targetState = pct, label = "bannerPct") { value ->
                Text(
                    text = if (running.status == ExportJobStatus.RUNNING) "$value" else "Q",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = SonoraColors.AccentPrimary,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${running.projectName} (${running.ratioLabel})" +
                        if (active.size > 1) " · +${active.size - 1}" else "",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = SonoraColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (running.status == ExportJobStatus.RUNNING) "$pct%" else "Queued",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = SonoraColors.AccentReactive,
                )
            }
            LinearProgressIndicator(
                progress = { running.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape),
                color = SonoraColors.AccentReactive,
                trackColor = SonoraColors.BgElevatedHigh,
            )
        }
    }
}
