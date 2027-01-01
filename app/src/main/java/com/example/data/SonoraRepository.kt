package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AspectRatioPreset
import com.example.model.BundledAsset
import com.example.model.ExportCodec
import com.example.model.ExportFormat
import com.example.model.ExportJob
import com.example.model.ExportJobStatus
import com.example.model.ExportResolution
import com.example.model.FxSettings
import com.example.model.LayerBlendMode
import com.example.model.LutPreset
import com.example.model.LyricAnimationStyle
import com.example.model.LyricFontChoice
import com.example.model.LyricSettings
import com.example.model.MediaSettings
import com.example.model.ParticleType
import com.example.model.ProgressBarStyle
import com.example.model.SonoraProject
import com.example.model.SpectrumLayer
import com.example.model.SpectrumType
import com.example.model.TemplatePreset
import com.example.model.TurntableStyle
import com.example.model.WidgetSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.sonoraDataStore by preferencesDataStore(name = "sonora_prefs")

data class StudioPreferences(
    val hapticsEnabled: Boolean = true,
    val autoSaveEnabled: Boolean = true,
    val defaultBitrateMbps: Int = 16,
    val defaultFps: Int = 30,
    val defaultResolution: ExportResolution = ExportResolution.RES_1080P,
    val defaultRunInBackground: Boolean = true,
    val autoQueueBatchRatios: Boolean = true,
)

class SonoraRepository(
    private val context: Context,
    private val dao: SonoraDao,
) {
    private object Keys {
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val AUTO_SAVE = booleanPreferencesKey("auto_save_enabled")
        val DEFAULT_BITRATE = intPreferencesKey("default_bitrate_mbps")
        val DEFAULT_FPS = intPreferencesKey("default_fps")
        val DEFAULT_RESOLUTION = stringPreferencesKey("default_resolution")
        val DEFAULT_BG_EXPORT = booleanPreferencesKey("default_run_in_background")
        val AUTO_QUEUE_BATCH = booleanPreferencesKey("auto_queue_batch_ratios")
    }

    val preferences: Flow<StudioPreferences> = context.sonoraDataStore.data.map { prefs ->
        val resName = prefs[Keys.DEFAULT_RESOLUTION]
        StudioPreferences(
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            autoSaveEnabled = prefs[Keys.AUTO_SAVE] ?: true,
            defaultBitrateMbps = prefs[Keys.DEFAULT_BITRATE] ?: 16,
            defaultFps = prefs[Keys.DEFAULT_FPS] ?: 30,
            defaultResolution = runCatching {
                resName?.let { ExportResolution.valueOf(it) } ?: ExportResolution.RES_1080P
            }.getOrDefault(ExportResolution.RES_1080P),
            defaultRunInBackground = prefs[Keys.DEFAULT_BG_EXPORT] ?: true,
            autoQueueBatchRatios = prefs[Keys.AUTO_QUEUE_BATCH] ?: true,
        )
    }

    val projects: Flow<List<SonoraProject>> = dao.observeProjects().map { list ->
        list.mapNotNull { entity -> ProjectCodec.decode(entity.manifestJson) }
    }

    val templates: Flow<List<TemplatePreset>> = dao.observeTemplates().map { list ->
        list.map { entity ->
            TemplatePreset(
                id = entity.id,
                name = entity.name,
                subtitle = entity.subtitle,
                aspectRatio = runCatching { AspectRatioPreset.valueOf(entity.aspectRatio) }
                    .getOrDefault(AspectRatioPreset.RATIO_16_9),
                previewAssetId = entity.previewAssetId,
                projectJson = entity.projectJson,
            )
        }
    }

    val exportJobs: Flow<List<ExportJob>> = dao.observeExportJobs().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun ensureSeeded() {
        if (dao.countProjects() == 0) {
            seedStarterProjects().forEach { saveProject(it) }
        }
        if (dao.countTemplates() == 0) {
            seedStarterTemplates().forEach { dao.upsertTemplate(it) }
        }
    }

    suspend fun getProject(id: String): SonoraProject? {
        return dao.getProjectById(id)?.let { ProjectCodec.decode(it.manifestJson) }
    }

    suspend fun saveProject(project: SonoraProject) {
        val stamped = project.copy(updatedAt = System.currentTimeMillis())
        val entity = ProjectEntity(
            id = stamped.id,
            name = stamped.name,
            aspectRatio = stamped.aspectRatio.name,
            durationMs = stamped.audio.durationMs,
            previewAssetId = stamped.media.backgroundAssetId,
            updatedAt = stamped.updatedAt,
            createdAt = stamped.createdAt,
            manifestJson = ProjectCodec.encode(stamped),
        )
        dao.upsertProject(entity)
    }

    suspend fun duplicateProject(project: SonoraProject): SonoraProject {
        val copy = project.copy(
            id = UUID.randomUUID().toString(),
            name = "${project.name} Copy",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        saveProject(copy)
        return copy
    }

    suspend fun deleteProject(id: String) {
        dao.deleteProjectById(id)
    }

    suspend fun saveAsTemplate(project: SonoraProject, name: String, subtitle: String) {
        val entity = TemplateEntity(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "${project.name} Template" },
            subtitle = subtitle.ifBlank { "${project.aspectRatio.label} • ${project.spectrumLayers.firstOrNull()?.type?.label ?: "Spectrum"}" },
            aspectRatio = project.aspectRatio.name,
            previewAssetId = project.media.backgroundAssetId,
            createdAt = System.currentTimeMillis(),
            projectJson = ProjectCodec.encode(project),
        )
        dao.upsertTemplate(entity)
    }

    suspend fun saveTemplatePreset(template: TemplatePreset) {
        val entity = TemplateEntity(
            id = template.id,
            name = template.name,
            subtitle = template.subtitle,
            aspectRatio = template.aspectRatio.name,
            previewAssetId = template.previewAssetId,
            createdAt = System.currentTimeMillis(),
            projectJson = template.projectJson,
        )
        dao.upsertTemplate(entity)
    }

    suspend fun deleteTemplate(id: String) {
        dao.deleteTemplateById(id)
    }

    suspend fun updateHaptics(enabled: Boolean) {
        context.sonoraDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun updateAutoSave(enabled: Boolean) {
        context.sonoraDataStore.edit { it[Keys.AUTO_SAVE] = enabled }
    }

    suspend fun updateDefaultBitrate(mbps: Int) {
        context.sonoraDataStore.edit { it[Keys.DEFAULT_BITRATE] = mbps.coerceIn(2, 60) }
    }

    suspend fun updateDefaultFps(fps: Int) {
        context.sonoraDataStore.edit { it[Keys.DEFAULT_FPS] = fps }
    }

    suspend fun updateDefaultResolution(resolution: ExportResolution) {
        context.sonoraDataStore.edit { it[Keys.DEFAULT_RESOLUTION] = resolution.name }
    }

    suspend fun updateDefaultRunInBackground(enabled: Boolean) {
        context.sonoraDataStore.edit { it[Keys.DEFAULT_BG_EXPORT] = enabled }
    }

    suspend fun updateAutoQueueBatchRatios(enabled: Boolean) {
        context.sonoraDataStore.edit { it[Keys.AUTO_QUEUE_BATCH] = enabled }
    }

    suspend fun enqueueExportJob(job: ExportJob) {
        dao.upsertExportJob(job.toEntity())
    }

    suspend fun updateExportJob(job: ExportJob) {
        dao.upsertExportJob(job.copy(updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun getExportJob(id: String): ExportJob? = dao.getExportJobById(id)?.toDomain()

    suspend fun getNextQueuedExportJob(): ExportJob? = dao.getNextQueuedExportJob()?.toDomain()

    suspend fun countActiveOrQueuedExports(): Int = dao.countActiveOrQueuedExports()

    suspend fun deleteExportJob(id: String) {
        dao.deleteExportJobById(id)
    }

    suspend fun clearFinishedExportJobs() {
        dao.clearFinishedExportJobs()
    }

    suspend fun cancelAllQueuedExportJobs() {
        dao.cancelAllQueuedExportJobs(System.currentTimeMillis())
    }

    suspend fun recoverInterruptedRunningJobs() {
        dao.recoverInterruptedRunningJobs(System.currentTimeMillis())
    }

    private fun ExportJobEntity.toDomain(): ExportJob = ExportJob(
        id = id,
        projectId = projectId,
        projectName = projectName,
        format = runCatching { ExportFormat.valueOf(format) }.getOrDefault(ExportFormat.VIDEO_MP4),
        ratioLabel = ratioLabel,
        resolution = runCatching { ExportResolution.valueOf(resolution) }.getOrDefault(ExportResolution.RES_1080P),
        fps = fps,
        codec = runCatching { ExportCodec.valueOf(codec) }.getOrDefault(ExportCodec.H264),
        bitrateMbps = bitrateMbps,
        durationSec = durationSec,
        snapshotTimeMs = snapshotTimeMs,
        status = runCatching { ExportJobStatus.valueOf(status) }.getOrDefault(ExportJobStatus.QUEUED),
        progress = progress,
        statusText = statusText,
        fpsMeasured = fpsMeasured,
        speedMultiplier = speedMultiplier,
        etaSeconds = etaSeconds,
        outputPath = outputPath,
        outputUri = outputUri,
        errorMessage = errorMessage,
        createdAt = createdAt,
        updatedAt = updatedAt,
        projectSnapshotJson = projectSnapshotJson,
        configJson = configJson,
    )

    private fun ExportJob.toEntity(): ExportJobEntity = ExportJobEntity(
        id = id,
        projectId = projectId,
        projectName = projectName,
        format = format.name,
        ratioLabel = ratioLabel,
        resolution = resolution.name,
        fps = fps,
        codec = codec.name,
        bitrateMbps = bitrateMbps,
        durationSec = durationSec,
        snapshotTimeMs = snapshotTimeMs,
        status = status.name,
        progress = progress,
        statusText = statusText,
        fpsMeasured = fpsMeasured,
        speedMultiplier = speedMultiplier,
        etaSeconds = etaSeconds,
        outputPath = outputPath,
        outputUri = outputUri,
        errorMessage = errorMessage,
        createdAt = createdAt,
        updatedAt = updatedAt,
        projectSnapshotJson = projectSnapshotJson,
        configJson = configJson,
    )

    private fun seedStarterProjects(): List<SonoraProject> {
        val now = System.currentTimeMillis()
        val aurora = SonoraProject(
            id = "seed-aurora-16x9",
            name = "Night Radio",
            createdAt = now - 3600_000L * 4,
            updatedAt = now - 1800_000L,
            aspectRatio = AspectRatioPreset.RATIO_16_9,
            media = MediaSettings(
                backgroundAssetId = BundledAsset.OBSIDIAN_AURORA.id,
                coverAssetId = BundledAsset.LOFI_VINYL.id,
                showCoverFrame = true,
                coverCornerRadius = 26f,
                backgroundBlur = 0.25f,
                backgroundDim = 0.34f,
            ),
            spectrumLayers = listOf(
                SpectrumLayer(
                    name = "Outer Radial Halo",
                    type = SpectrumType.RADIAL_HALO,
                    barCount = 48,
                    scale = 1.18f,
                    opacity = 0.45f,
                    glowIntensity = 0.9f,
                    startColorHex = 0xFF7C5CFF,
                    endColorHex = 0xFF00E5C3,
                    blendMode = LayerBlendMode.SCREEN,
                ),
                SpectrumLayer(
                    name = "Core Circular Ring",
                    type = SpectrumType.CIRCULAR_RING,
                    barCount = 64,
                    scale = 1.0f,
                    opacity = 0.95f,
                    glowIntensity = 0.65f,
                    startColorHex = 0xFF7C5CFF,
                    endColorHex = 0xFF00E5C3,
                    blendMode = LayerBlendMode.ADD,
                ),
            ),
            fx = FxSettings(
                bloom = 0.62f,
                filmGrain = 0.14f,
                vignette = 0.44f,
                particleType = ParticleType.DUST,
                particleDensity = 0.55f,
                lutPreset = LutPreset.OBSIDIAN,
            ),
            widgets = WidgetSettings(
                showTrackCard = true,
                trackTitle = "Night Radio",
                artistName = "Sonora Studio",
                progressBarStyle = ProgressBarStyle.PILL,
            ),
        )

        val reels = SonoraProject(
            id = "seed-rain-9x16",
            name = "Night Radio · Reels",
            createdAt = now - 3600_000L * 18,
            updatedAt = now - 3600_000L * 6,
            aspectRatio = AspectRatioPreset.RATIO_9_16,
            media = MediaSettings(
                backgroundAssetId = BundledAsset.MIDNIGHT_RAIN.id,
                coverAssetId = BundledAsset.LOFI_VINYL.id,
                showCoverFrame = false,
                backgroundBlur = 0.18f,
                backgroundDim = 0.36f,
            ),
            spectrumLayers = listOf(
                SpectrumLayer(
                    name = "Mirrored Rain Bars",
                    type = SpectrumType.MIRRORED_BARS,
                    barCount = 44,
                    offsetY = 0.22f,
                    scale = 0.92f,
                    startColorHex = 0xFF38BDF8,
                    endColorHex = 0xFF818CF8,
                    blendMode = LayerBlendMode.ADD,
                ),
            ),
            fx = FxSettings(
                bloom = 0.5f,
                filmGrain = 0.2f,
                vignette = 0.52f,
                particleType = ParticleType.RAIN,
                particleDensity = 0.72f,
                particleSpeed = 0.8f,
                lutPreset = LutPreset.MIDNIGHT,
            ),
            lyrics = LyricSettings(
                enabled = true,
                animation = LyricAnimationStyle.KARAOKE,
                font = LyricFontChoice.PLAYFAIR,
                fontSizeSp = 24f,
                offsetY = -0.05f,
                showPillBackground = true,
            ),
            widgets = WidgetSettings(
                showTrackCard = true,
                trackTitle = "Night Radio",
                artistName = "Sonora Studio",
                trackCardOffsetY = -0.34f,
                progressBarStyle = ProgressBarStyle.THIN_LINE,
            ),
        )

        val vinyl = SonoraProject(
            id = "seed-vinyl-1x1",
            name = "Night Radio · Vinyl",
            createdAt = now - 3600_000L * 36,
            updatedAt = now - 3600_000L * 14,
            aspectRatio = AspectRatioPreset.RATIO_1_1,
            media = MediaSettings(
                backgroundAssetId = BundledAsset.SYNTH_HORIZON.id,
                coverAssetId = BundledAsset.LOFI_VINYL.id,
                showCoverFrame = false,
                backgroundBlur = 0.35f,
                backgroundDim = 0.42f,
            ),
            spectrumLayers = listOf(
                SpectrumLayer(
                    name = "Smooth Bezier Wave",
                    type = SpectrumType.BEZIER_WAVE,
                    barCount = 48,
                    offsetY = 0.28f,
                    startColorHex = 0xFFF5A623,
                    endColorHex = 0xFFFF4D6A,
                    blendMode = LayerBlendMode.SCREEN,
                ),
            ),
            fx = FxSettings(
                bloom = 0.48f,
                filmGrain = 0.24f,
                vignette = 0.5f,
                particleType = ParticleType.BOKEH,
                particleDensity = 0.48f,
                lutPreset = LutPreset.LOFI_WARM,
            ),
            widgets = WidgetSettings(
                showTrackCard = true,
                trackTitle = "Night Radio",
                artistName = "Sonora Studio",
                trackCardOffsetY = -0.36f,
                turntableStyle = TurntableStyle.VINYL,
                progressBarStyle = ProgressBarStyle.CIRCULAR_ARC,
            ),
        )
        return listOf(aurora, reels, vinyl)
    }

    private fun seedStarterTemplates(): List<TemplateEntity> {
        val now = System.currentTimeMillis()
        val starters = seedStarterProjects()
        return listOf(
            TemplateEntity(
                id = "tpl-yt-halo",
                name = "Aurora Halo 16:9",
                subtitle = "YouTube • Dual Circular Spectrum",
                aspectRatio = AspectRatioPreset.RATIO_16_9.name,
                previewAssetId = BundledAsset.OBSIDIAN_AURORA.id,
                createdAt = now,
                projectJson = ProjectCodec.encode(starters[0]),
            ),
            TemplateEntity(
                id = "tpl-reels-rain",
                name = "Midnight Lyric Cut",
                subtitle = "Reels • Karaoke + Rain Streaks",
                aspectRatio = AspectRatioPreset.RATIO_9_16.name,
                previewAssetId = BundledAsset.MIDNIGHT_RAIN.id,
                createdAt = now - 1000L,
                projectJson = ProjectCodec.encode(starters[1]),
            ),
            TemplateEntity(
                id = "tpl-lofi-vinyl",
                name = "Turntable Session",
                subtitle = "Square • Spinning Vinyl Rig",
                aspectRatio = AspectRatioPreset.RATIO_1_1.name,
                previewAssetId = BundledAsset.LOFI_VINYL.id,
                createdAt = now - 2000L,
                projectJson = ProjectCodec.encode(starters[2]),
            ),
            TemplateEntity(
                id = "tpl-synth-3d",
                name = "Synth Terrain",
                subtitle = "16:9 • 3D Wireframe Horizon",
                aspectRatio = AspectRatioPreset.RATIO_16_9.name,
                previewAssetId = BundledAsset.SYNTH_HORIZON.id,
                createdAt = now - 3000L,
                projectJson = ProjectCodec.encode(
                    starters[0].copy(
                        name = "Synth Terrain",
                        media = MediaSettings(
                            backgroundAssetId = BundledAsset.SYNTH_HORIZON.id,
                            showCoverFrame = false,
                            backgroundBlur = 0.08f,
                            backgroundDim = 0.25f,
                        ),
                        spectrumLayers = listOf(
                            SpectrumLayer(
                                name = "Wireframe Terrain",
                                type = SpectrumType.WIREFRAME_TERRAIN,
                                barCount = 36,
                                startColorHex = 0xFFFF4D6A,
                                endColorHex = 0xFF00E5C3,
                                offsetY = 0.12f,
                            ),
                        ),
                        fx = FxSettings(
                            bloom = 0.72f,
                            vhsScanlines = 0.28f,
                            chromaticAberration = 0.25f,
                            particleType = ParticleType.EMBERS,
                            particleDensity = 0.45f,
                            lutPreset = LutPreset.CYBER_ROSE,
                        ),
                    ),
                ),
            ),
        )
    }
}
