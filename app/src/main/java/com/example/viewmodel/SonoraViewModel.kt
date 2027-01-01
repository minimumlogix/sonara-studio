package com.example.viewmodel

import android.app.Application
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AiLyricsTranscriber
import com.example.audio.AudioEngine
import com.example.audio.ColorExtractor
import com.example.audio.FftSnapshot
import com.example.audio.LyricsTranscriptionResult
import com.example.audio.WhisperModelInfo
import com.example.audio.WordSyncAligner
import com.example.data.GifLibraryClient
import com.example.data.GifSearchState
import com.example.data.GifStickerResult
import com.example.data.ImportedBundleResult
import com.example.data.ProjectCodec
import com.example.data.SonoraDatabase
import com.example.data.SonoraRepository
import com.example.data.StudioPreferences
import com.example.export.ExportForegroundService
import com.example.model.AspectRatioPreset
import com.example.model.BackgroundClip
import com.example.model.BackgroundMediaKind
import com.example.model.BundledAsset
import com.example.model.ExportConfig
import com.example.model.ExportFormat
import com.example.model.ExportJob
import com.example.model.ExportJobStatus
import com.example.model.ExportProgressState
import com.example.model.ExportResolution
import com.example.model.FxSettings
import com.example.model.Keyframe
import com.example.model.KeyframeEasing
import com.example.model.KeyframeEvaluator
import com.example.model.LrcSrtParser
import com.example.model.LutPreset
import com.example.model.LyricAnimationStyle
import com.example.model.LyricFontChoice
import com.example.model.LyricLine
import com.example.model.LyricSettings
import com.example.model.MediaSettings
import com.example.model.ModTarget
import com.example.model.ModulationBinding
import com.example.model.ParticleType
import com.example.model.PreviewQuality
import com.example.model.ProgressBarStyle
import com.example.model.SonoraProject
import com.example.model.SpectrumLayer
import com.example.model.SpectrumType
import com.example.model.StickerKind
import com.example.model.StickerOverlayItem
import com.example.model.TemplatePreset
import com.example.model.TextOverlayItem
import com.example.model.TurntableStyle
import com.example.model.WidgetSettings
import com.example.ui.screens.QuickStartKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class SonoraViewModel(application: Application) : AndroidViewModel(application) {
    private val db = SonoraDatabase.getInstance(application)
    private val repository = SonoraRepository(application, db.sonoraDao())
    private val audioEngine = AudioEngine(application)

    val projects: StateFlow<List<SonoraProject>> = repository.projects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val templates: StateFlow<List<TemplatePreset>> = repository.templates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<StudioPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioPreferences())

    val exportJobs: StateFlow<List<ExportJob>> = repository.exportJobs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeProject = MutableStateFlow<SonoraProject?>(null)
    val activeProject: StateFlow<SonoraProject?> = _activeProject.asStateFlow()

    val isPlaying: StateFlow<Boolean> = audioEngine.isPlaying
    val positionMs: StateFlow<Long> = audioEngine.positionMs
    val fft: StateFlow<FftSnapshot> = audioEngine.fft
    val isDspActive: StateFlow<Boolean> = audioEngine.isDspActive

    private val _dspBypass = MutableStateFlow(false)
    val dspBypass: StateFlow<Boolean> = _dspBypass.asStateFlow()

    private val _whisperModelInfo = MutableStateFlow<WhisperModelInfo?>(null)
    val whisperModelInfo: StateFlow<WhisperModelInfo?> = _whisperModelInfo.asStateFlow()

    private val _previewQuality = MutableStateFlow(PreviewQuality.FULL)
    val previewQuality: StateFlow<PreviewQuality> = _previewQuality.asStateFlow()

    private val _gifSearchState = MutableStateFlow<GifSearchState>(GifSearchState.Idle)
    val gifSearchState: StateFlow<GifSearchState> = _gifSearchState.asStateFlow()

    private val _gifCaching = MutableStateFlow(false)
    val gifCaching: StateFlow<Boolean> = _gifCaching.asStateFlow()

    private val _isGeneratingLyrics = MutableStateFlow(false)
    val isGeneratingLyrics: StateFlow<Boolean> = _isGeneratingLyrics.asStateFlow()

    private val _timeSec = MutableStateFlow(0f)
    val timeSec: StateFlow<Float> = _timeSec.asStateFlow()

    private val undoStack = ArrayDeque<SonoraProject>()
    private val redoStack = ArrayDeque<SonoraProject>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _exportConfig = MutableStateFlow(ExportConfig())
    val exportConfig: StateFlow<ExportConfig> = _exportConfig.asStateFlow()

    private val _exportProgress = MutableStateFlow(ExportProgressState())
    val exportProgress: StateFlow<ExportProgressState> = _exportProgress.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var saveJob: Job? = null
    private var clockJob: Job? = null
    private var lastUndoPushMs = 0L

    private val _loopEnabled = MutableStateFlow(true)
    val loopEnabled: StateFlow<Boolean> = _loopEnabled.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            repository.recoverInterruptedRunningJobs()
            if (repository.countActiveOrQueuedExports() > 0) {
                ExportForegroundService.enqueueAndStart(getApplication())
            }
        }
        viewModelScope.launch {
            audioEngine.spectrumTimeline.collect { timeline ->
                val cur = _activeProject.value
                if (timeline != null && cur != null && timeline.waveformPeaks.isNotEmpty()) {
                    _activeProject.value = cur.copy(
                        audio = cur.audio.copy(
                            waveformPeaks = timeline.waveformPeaks,
                            beatMarkersMs = timeline.beatMarkersMs.take(160),
                        ),
                    )
                }
            }
        }
        startStudioClock()
    }

    private fun startStudioClock() {
        clockJob?.cancel()
        clockJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            while (isActive) {
                val t = (System.currentTimeMillis() - start) / 1000f
                _timeSec.value = t
                if (!isPlaying.value) {
                    audioEngine.tickIdle(t.toDouble())
                }
                delay(32L)
            }
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun openProject(project: SonoraProject) {
        undoStack.clear()
        redoStack.clear()
        updateUndoRedoFlags()
        _activeProject.value = project
        val fullSec = (project.audio.durationMs / 1000L).toInt().coerceAtLeast(5)
        val prefs = preferences.value
        _exportConfig.value = _exportConfig.value.copy(
            ratios = setOf(project.aspectRatio),
            resolution = prefs.defaultResolution,
            fps = prefs.defaultFps,
            bitrateMbps = prefs.defaultBitrateMbps,
            runInBackground = prefs.defaultRunInBackground,
            previewDurationSec = fullSec,
        )
        audioEngine.loadAudioUri(project.audio.audioUri, project.audio.durationMs)
        audioEngine.updateAudioDsp(project.audio, _dspBypass.value)
    }

    fun toggleDspBypass() {
        val next = !_dspBypass.value
        _dspBypass.value = next
        _activeProject.value?.let { audioEngine.updateAudioDsp(it.audio, next) }
        showToast(if (next) "DSP bypassed (dry preview)" else "DSP live processing active")
    }

    fun cyclePreviewQuality() {
        val values = PreviewQuality.entries
        val next = values[(values.indexOf(_previewQuality.value) + 1) % values.size]
        _previewQuality.value = next
        showToast("Preview quality: ${next.label}")
    }

    suspend fun createQuickStart(kind: QuickStartKind): SonoraProject {
        val now = System.currentTimeMillis()
        val project = when (kind) {
            QuickStartKind.BLANK -> SonoraProject(
                id = UUID.randomUUID().toString(),
                name = "New Session",
                createdAt = now,
                updatedAt = now,
                aspectRatio = AspectRatioPreset.RATIO_16_9,
                media = MediaSettings(
                    backgroundAssetId = BundledAsset.DARK_GRADIENT.id,
                    showCoverFrame = false,
                ),
                spectrumLayers = listOf(SpectrumLayer(type = SpectrumType.LINEAR_BARS, name = "Linear Spectrum")),
            )
            QuickStartKind.YOUTUBE_16_9 -> SonoraProject(
                id = UUID.randomUUID().toString(),
                name = "YouTube Visualizer",
                createdAt = now,
                updatedAt = now,
                aspectRatio = AspectRatioPreset.RATIO_16_9,
                media = MediaSettings(
                    backgroundAssetId = BundledAsset.OBSIDIAN_AURORA.id,
                    coverAssetId = BundledAsset.LOFI_VINYL.id,
                    showCoverFrame = true,
                ),
                spectrumLayers = listOf(
                    SpectrumLayer(name = "Radial Halo", type = SpectrumType.RADIAL_HALO, opacity = 0.5f, scale = 1.2f),
                    SpectrumLayer(name = "Circular Ring", type = SpectrumType.CIRCULAR_RING, opacity = 0.95f),
                ),
                fx = FxSettings(particleType = ParticleType.DUST, lutPreset = LutPreset.OBSIDIAN),
            )
            QuickStartKind.REELS_9_16 -> SonoraProject(
                id = UUID.randomUUID().toString(),
                name = "Reels Lyric Cut",
                createdAt = now,
                updatedAt = now,
                aspectRatio = AspectRatioPreset.RATIO_9_16,
                media = MediaSettings(
                    backgroundAssetId = BundledAsset.MIDNIGHT_RAIN.id,
                    showCoverFrame = false,
                    backgroundBlur = 0.16f,
                ),
                spectrumLayers = listOf(
                    SpectrumLayer(name = "Rain Bars", type = SpectrumType.MIRRORED_BARS, offsetY = 0.2f),
                ),
                fx = FxSettings(particleType = ParticleType.RAIN, particleDensity = 0.72f, lutPreset = LutPreset.MIDNIGHT),
                lyrics = LyricSettings(
                    enabled = true,
                    animation = LyricAnimationStyle.KARAOKE,
                    font = LyricFontChoice.PLAYFAIR,
                    showPillBackground = true,
                ),
            )
            QuickStartKind.LOFI_VINYL -> SonoraProject(
                id = UUID.randomUUID().toString(),
                name = "Lo-Fi Vinyl Loop",
                createdAt = now,
                updatedAt = now,
                aspectRatio = AspectRatioPreset.RATIO_1_1,
                media = MediaSettings(
                    backgroundAssetId = BundledAsset.SYNTH_HORIZON.id,
                    coverAssetId = BundledAsset.LOFI_VINYL.id,
                    showCoverFrame = false,
                ),
                spectrumLayers = listOf(
                    SpectrumLayer(name = "Bezier Wave", type = SpectrumType.BEZIER_WAVE, offsetY = 0.28f),
                ),
                fx = FxSettings(particleType = ParticleType.BOKEH, filmGrain = 0.25f, lutPreset = LutPreset.LOFI_WARM),
                widgets = WidgetSettings(
                    showTrackCard = true,
                    trackTitle = "Night Radio",
                    artistName = "Sonora Studio",
                    turntableStyle = TurntableStyle.VINYL,
                    progressBarStyle = ProgressBarStyle.CIRCULAR_ARC,
                ),
            )
        }
        repository.saveProject(project)
        openProject(project)
        return project
    }

    fun applyTemplate(template: TemplatePreset, onReady: (SonoraProject) -> Unit) {
        val decoded = ProjectCodec.decode(template.projectJson) ?: return
        val instance = decoded.copy(
            id = UUID.randomUUID().toString(),
            name = template.name,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        viewModelScope.launch {
            repository.saveProject(instance)
            openProject(instance)
            onReady(instance)
        }
    }

    fun duplicateProject(project: SonoraProject) {
        viewModelScope.launch {
            repository.duplicateProject(project)
            showToast("Duplicated \"${project.name}\"")
        }
    }

    fun renameProject(project: SonoraProject, newName: String) {
        viewModelScope.launch {
            val updated = project.copy(name = newName, updatedAt = System.currentTimeMillis())
            repository.saveProject(updated)
            if (_activeProject.value?.id == project.id) _activeProject.value = updated
        }
    }

    fun deleteProject(project: SonoraProject) {
        viewModelScope.launch {
            repository.deleteProject(project.id)
            showToast("Deleted \"${project.name}\"")
        }
    }

    fun exportProjectManifestJson(project: SonoraProject): String = ProjectCodec.encodeProjectBundle(project)

    fun exportProjectBundleJson(project: SonoraProject): String = ProjectCodec.encodeProjectBundle(project)

    fun exportTemplateBundleJson(template: TemplatePreset): String {
        val category = if (template.id.startsWith("custom-")) "Custom" else template.aspectRatio.label
        return ProjectCodec.encodeTemplateBundle(template, category = category)
    }

    fun importBundleJson(rawJson: String, openImmediately: Boolean = true, onOpenProject: ((SonoraProject) -> Unit)? = null) {
        viewModelScope.launch {
            when (val res = ProjectCodec.decodeImportBundle(rawJson)) {
                is ImportedBundleResult.ProjectImported -> {
                    repository.saveProject(res.project)
                    val notice = if (res.hadExternalUriNotice) " (external media reset to bundled)" else ""
                    showToast("Imported \"${res.project.name}\"$notice")
                    if (openImmediately) {
                        openProject(res.project)
                        onOpenProject?.invoke(res.project)
                    }
                }
                is ImportedBundleResult.TemplateImported -> {
                    repository.saveTemplatePreset(res.template)
                    val notice = if (res.hadExternalUriNotice) " (external media reset to bundled)" else ""
                    showToast("Imported template \"${res.template.name}\"$notice")
                }
                is ImportedBundleResult.Invalid -> {
                    showToast("Import failed: ${res.reason}")
                }
            }
        }
    }

    fun addKeyframe(
        property: String = KeyframeEvaluator.PROP_SCALE,
        timeMs: Long = positionMs.value,
        value: Float? = null,
        easing: KeyframeEasing = KeyframeEasing.EASE_IN_OUT,
    ): Keyframe? {
        val proj = _activeProject.value ?: return null
        val dur = proj.audio.durationMs.coerceAtLeast(1000L)
        val clampedMs = timeMs.coerceIn(0L, dur)
        val spec = KeyframeEvaluator.specFor(property)
        val defaultVal = value ?: KeyframeEvaluator.evaluateProperty(proj.keyframes, property, clampedMs, spec.defaultValue)
        val kf = Keyframe(
            id = UUID.randomUUID().toString(),
            timeMs = clampedMs,
            property = spec.name,
            value = defaultVal.coerceIn(spec.minValue, spec.maxValue),
            easing = easing,
        )
        val updated = (proj.keyframes + kf).sortedBy { it.timeMs }
        updateActiveProject(proj.copy(keyframes = updated))
        return kf
    }

    fun updateKeyframe(updated: Keyframe) {
        val proj = _activeProject.value ?: return
        val dur = proj.audio.durationMs.coerceAtLeast(1000L)
        val spec = KeyframeEvaluator.specFor(updated.property)
        val clean = updated.copy(
            timeMs = updated.timeMs.coerceIn(0L, dur),
            value = updated.value.coerceIn(spec.minValue, spec.maxValue),
        )
        val nextList = proj.keyframes.map { if (it.id == clean.id) clean else it }.sortedBy { it.timeMs }
        updateActiveProject(proj.copy(keyframes = nextList))
    }

    fun deleteKeyframe(id: String) {
        val proj = _activeProject.value ?: return
        updateActiveProject(proj.copy(keyframes = proj.keyframes.filterNot { it.id == id }))
    }

    fun updateLyricLine(id: String, text: String, timestampMs: Long) {
        val proj = _activeProject.value ?: return
        val dur = proj.audio.durationMs.coerceAtLeast(1000L)
        val nextLines = proj.lyrics.lines.map { line ->
            if (line.id == id) line.copy(text = text, timestampMs = timestampMs.coerceIn(0L, dur)) else line
        }.sortedBy { it.timestampMs }
        updateActiveProject(proj.copy(lyrics = proj.lyrics.copy(lines = nextLines)))
    }

    fun deleteLyricLine(id: String) {
        val proj = _activeProject.value ?: return
        updateActiveProject(proj.copy(lyrics = proj.lyrics.copy(lines = proj.lyrics.lines.filterNot { it.id == id })))
    }

    fun updateLyricsLines(lines: List<LyricLine>) {
        val proj = _activeProject.value ?: return
        updateActiveProject(proj.copy(lyrics = proj.lyrics.copy(lines = lines, enabled = lines.isNotEmpty() || proj.lyrics.enabled)))
    }

    fun updatePlaybackSpeed(speed: Float) {
        val proj = _activeProject.value ?: return
        val clamped = speed.coerceIn(0.25f, 2.5f)
        updateActiveProject(proj.copy(audio = proj.audio.copy(speed = clamped)))
    }

    fun exportLyricsAsLrc(project: SonoraProject, enhancedWords: Boolean = false): String =
        LrcSrtParser.toLrc(project.lyrics.lines, enhancedWords = enhancedWords)

    fun deleteTemplate(template: TemplatePreset) {
        viewModelScope.launch {
            repository.deleteTemplate(template.id)
            showToast("Deleted template \"${template.name}\"")
        }
    }

    fun saveCurrentAsTemplate() {
        val proj = _activeProject.value ?: return
        viewModelScope.launch {
            repository.saveAsTemplate(
                project = proj,
                name = "${proj.name} Preset",
                subtitle = "${proj.aspectRatio.label} • ${proj.spectrumLayers.firstOrNull()?.type?.label ?: "Spectrum"}",
            )
            showToast("Saved template .sntpl locally")
        }
    }

    fun updateActiveProject(next: SonoraProject) {
        val current = _activeProject.value
        val now = System.currentTimeMillis()
        if (current != null && current != next) {
            if (now - lastUndoPushMs > 450L) {
                undoStack.addLast(current)
                if (undoStack.size > 40) undoStack.removeFirst()
                redoStack.clear()
                updateUndoRedoFlags()
                lastUndoPushMs = now
            }
        }
        _activeProject.value = next

        if (current?.audio != next.audio) {
            audioEngine.updateAudioDsp(next.audio, _dspBypass.value)
        }

        // Debounced auto-save to local Room DB
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(500L)
            repository.saveProject(next)
        }
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        _activeProject.value?.let { redoStack.addLast(it) }
        _activeProject.value = prev
        updateUndoRedoFlags()
        viewModelScope.launch { repository.saveProject(prev) }
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        _activeProject.value?.let { undoStack.addLast(it) }
        _activeProject.value = next
        updateUndoRedoFlags()
        viewModelScope.launch { repository.saveProject(next) }
    }

    private fun updateUndoRedoFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    fun saveModulation(binding: ModulationBinding) {
        val proj = _activeProject.value ?: return
        val filtered = proj.modulations.filterNot { it.target == binding.target }
        updateActiveProject(proj.copy(modulations = filtered + binding))
    }

    fun removeModulation(target: ModTarget) {
        val proj = _activeProject.value ?: return
        updateActiveProject(proj.copy(modulations = proj.modulations.filterNot { it.target == target }))
    }

    fun toggleLoop() {
        val next = !_loopEnabled.value
        _loopEnabled.value = next
        audioEngine.setLooping(next)
    }

    fun togglePlay() {
        if (audioEngine.isPlaying.value) {
            audioEngine.pause()
        } else {
            val mix = _activeProject.value?.audio?.ambientNoiseMix ?: 0.14f
            audioEngine.play(loop = _loopEnabled.value, ambientNoiseMix = mix)
        }
    }

    fun pauseAudio() = audioEngine.pause()

    fun seekTo(ms: Long) = audioEngine.seekTo(ms)

    fun setScrubbing(scrubbing: Boolean) = audioEngine.setScrubbing(scrubbing)

    fun previewScrubFft(ms: Long) = audioEngine.previewScrubFft(ms)

    fun importBackgroundUri(uri: Uri) {
        addBackgroundMediaUris(listOf(uri))
    }

    fun addBackgroundMediaUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val proj = _activeProject.value ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val newClips = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val mime = ctx.contentResolver.getType(uri).orEmpty().lowercase()
                        val displayName = resolveDisplayName(uri) ?: "Clip"
                        val lowerName = displayName.lowercase()
                        val kind = when {
                            mime.startsWith("video/") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mov") || lowerName.endsWith(".webm") -> BackgroundMediaKind.VIDEO
                            mime == "image/gif" || lowerName.endsWith(".gif") -> BackgroundMediaKind.GIF
                            else -> BackgroundMediaKind.IMAGE
                        }
                        // Copy picked media into app cache/files so background URIs stay readable across restarts & exports
                        val ext = when (kind) {
                            BackgroundMediaKind.VIDEO -> lowerName.substringAfterLast('.', "mp4").take(4)
                            BackgroundMediaKind.GIF -> "gif"
                            BackgroundMediaKind.IMAGE -> lowerName.substringAfterLast('.', "jpg").take(4)
                        }
                        val destDir = java.io.File(ctx.filesDir, "backgrounds").apply { mkdirs() }
                        val destFile = java.io.File(destDir, "bg_${UUID.randomUUID()}.$ext")
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            destFile.outputStream().use { out -> input.copyTo(out) }
                        } ?: return@runCatching null
                        val localUri = Uri.fromFile(destFile).toString()

                        val durationMs = if (kind == BackgroundMediaKind.VIDEO) {
                            val retriever = MediaMetadataRetriever()
                            try {
                                retriever.setDataSource(destFile.absolutePath)
                                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                    ?.toLongOrNull()
                                    ?.coerceIn(1_000L, 600_000L) ?: 8_000L
                            } catch (_: Exception) {
                                8_000L
                            } finally {
                                runCatching { retriever.release() }
                            }
                        } else {
                            5_000L
                        }

                        BackgroundClip(
                            uri = localUri,
                            kind = kind,
                            durationMs = durationMs,
                            muted = true, // Video audio muted by default
                            volume = 0f,
                            label = displayName.substringBeforeLast('.').take(18),
                        )
                    }.getOrNull()
                }
            }
            if (newClips.isEmpty()) {
                showToast("Could not import selected background media")
                return@launch
            }
            val latest = _activeProject.value ?: proj
            updateActiveProject(
                latest.copy(
                    media = latest.media.copy(
                        backgroundClips = latest.media.backgroundClips + newClips,
                        backgroundHidden = false,
                    ),
                ),
            )
            val label = when {
                newClips.size == 1 && newClips.first().kind == BackgroundMediaKind.VIDEO -> "Added muted video background"
                newClips.size == 1 && newClips.first().kind == BackgroundMediaKind.GIF -> "Added animated GIF background"
                newClips.size == 1 -> "Added background image"
                else -> "Added ${newClips.size} clips to background slideshow"
            }
            showToast(label)
        }
    }

    fun importCoverUri(uri: Uri) {
        val proj = _activeProject.value ?: return
        updateActiveProject(
            proj.copy(
                media = proj.media.copy(customCoverUri = uri.toString(), showCoverFrame = true),
            ),
        )
        showToast("Imported cover artwork")
    }

    fun importAudioUri(uri: Uri) {
        val proj = _activeProject.value ?: return
        viewModelScope.launch {
            val meta = audioEngine.extractMetadata(uri.toString())
            val displayName = resolveDisplayName(uri) ?: "Imported Audio"
            val updated = proj.copy(
                audio = proj.audio.copy(
                    audioUri = uri.toString(),
                    audioFileName = displayName,
                    durationMs = meta.durationMs,
                    trimEndMs = meta.durationMs,
                ),
                widgets = proj.widgets.copy(
                    trackTitle = meta.title?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.'),
                    artistName = meta.artist?.takeIf { it.isNotBlank() } ?: proj.widgets.artistName,
                ),
                media = if (meta.coverFilePath != null) {
                    proj.media.copy(customCoverUri = "file://${meta.coverFilePath}", showCoverFrame = true)
                } else proj.media,
            )
            updateActiveProject(updated)
            _exportConfig.value = _exportConfig.value.copy(
                previewDurationSec = (meta.durationMs / 1000L).toInt().coerceAtLeast(5),
            )
            audioEngine.loadAudioUri(uri.toString(), meta.durationMs)
            showToast("Loaded audio & ID3 metadata offline")
        }
    }

    fun autoExtractPaletteForLayer(layerIndex: Int) {
        val proj = _activeProject.value ?: return
        val safeIdx = layerIndex.coerceIn(0, (proj.spectrumLayers.size - 1).coerceAtLeast(0))
        if (proj.spectrumLayers.isEmpty()) return
        viewModelScope.launch {
            val (c1, c2) = ColorExtractor.extractGradientColors(
                context = getApplication(),
                customBgUri = proj.media.customBackgroundUri,
                bgAssetId = proj.media.backgroundAssetId,
                customCoverUri = proj.media.customCoverUri,
                coverAssetId = proj.media.coverAssetId,
                preferCover = proj.media.backgroundHidden,
            )
            val latest = _activeProject.value ?: return@launch
            val updatedLayers = latest.spectrumLayers.mapIndexed { i, layer ->
                if (i == safeIdx) layer.copy(startColorHex = c1, endColorHex = c2) else layer
            }
            updateActiveProject(latest.copy(spectrumLayers = updatedLayers))
            showToast("Matched gradient to artwork")
        }
    }

    fun autoSyncLyrics() {
        alignLyricsWithWordSync(retimeLines = true)
    }

    fun alignLyricsWithWordSync(retimeLines: Boolean = false) {
        val proj = _activeProject.value ?: return
        val lines = proj.lyrics.lines
        if (lines.isEmpty()) {
            generateSectionLyrics()
            return
        }
        viewModelScope.launch {
            val timeline = audioEngine.spectrumTimeline.value
            val dur = proj.audio.durationMs.coerceAtLeast(6_000L)
            val aligned = withContext(Dispatchers.Default) {
                WordSyncAligner.alignAllLines(lines, dur, timeline, retimeLines = retimeLines)
            }
            val latest = _activeProject.value ?: return@launch
            updateActiveProject(
                latest.copy(
                    lyrics = latest.lyrics.copy(
                        lines = aligned,
                        enabled = true,
                        wordLevelKaraoke = true,
                    ),
                ),
            )
            val wordCount = aligned.sumOf { it.words.size }
            val action = if (retimeLines) "Auto-synced" else "Word-aligned"
            showToast("$action ${aligned.size} lines ($wordCount word timings)")
        }
    }

    fun inspectWhisperModelUri(uri: Uri) {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                val name = resolveDisplayName(uri) ?: "whisper-model.bin"
                var sizeBytes = 0L
                runCatching {
                    resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst() && !c.isNull(0)) sizeBytes = c.getLong(0)
                    }
                }
                val head = ByteArray(4)
                runCatching {
                    resolver.openInputStream(uri)?.use { stream ->
                        var readTotal = 0
                        while (readTotal < 4) {
                            val n = stream.read(head, readTotal, 4 - readTotal)
                            if (n <= 0) break
                            readTotal += n
                        }
                    }
                }
                WordSyncAligner.inspectWhisperModelHeader(name, sizeBytes, head)
            }
            _whisperModelInfo.value = info
            showToast(
                if (info.isValidGgmlHeader) "Verified Whisper ${info.modelTier} .bin header"
                else "Selected file isn't a GGML/GGUF Whisper model",
            )
        }
    }

    fun generateSectionLyrics() {
        val proj = _activeProject.value ?: return
        if (_isGeneratingLyrics.value) return
        val audioUri = proj.audio.audioUri
        val dur = proj.audio.durationMs.coerceAtLeast(1_000L)
        val timeline = audioEngine.spectrumTimeline.value
        _isGeneratingLyrics.value = true
        showToast("Transcribing lyrics from audio...")
        viewModelScope.launch {
            try {
                when (
                    val res = AiLyricsTranscriber.transcribeAudio(
                        context = getApplication(),
                        audioUri = audioUri,
                        durationMs = dur,
                        timeline = timeline,
                    )
                ) {
                    is LyricsTranscriptionResult.Success -> {
                        val latest = _activeProject.value ?: return@launch
                        updateActiveProject(
                            latest.copy(
                                lyrics = latest.lyrics.copy(
                                    lines = res.lines,
                                    enabled = true,
                                    wordLevelKaraoke = res.wordCount > 0 || latest.lyrics.wordLevelKaraoke,
                                ),
                            ),
                        )
                        showToast("Transcribed ${res.lines.size} lines (${res.wordCount} synced words)")
                    }
                    is LyricsTranscriptionResult.Error -> {
                        showToast(res.message)
                    }
                }
            } finally {
                _isGeneratingLyrics.value = false
            }
        }
    }

    fun spreadLyricsEvenly() {
        val proj = _activeProject.value ?: return
        val lines = proj.lyrics.lines
        if (lines.isEmpty()) return
        val dur = proj.audio.durationMs.coerceAtLeast(4_000L)
        val startMs = minOf(4_000L, (dur * 0.05f).toLong())
        val endMs = (dur - minOf(6_000L, (dur * 0.08f).toLong())).coerceAtLeast(startMs + 1000L)
        val step = if (lines.size > 1) (endMs - startMs) / (lines.size - 1) else 0L
        val spread = lines.mapIndexed { i, line ->
            line.copy(timestampMs = (startMs + i * step).coerceIn(0L, dur))
        }
        updateActiveProject(proj.copy(lyrics = proj.lyrics.copy(lines = spread, enabled = true)))
        showToast("Spread ${spread.size} lines evenly across track")
    }

    fun shiftAllLyrics(deltaMs: Long) {
        val proj = _activeProject.value ?: return
        if (proj.lyrics.lines.isEmpty()) return
        val dur = proj.audio.durationMs.coerceAtLeast(1_000L)
        val shifted = proj.lyrics.lines.map { line ->
            val nextTs = (line.timestampMs + deltaMs).coerceIn(0L, dur)
            val nextWords = line.words.map { w ->
                w.copy(
                    startMs = (w.startMs + deltaMs).coerceIn(0L, dur),
                    endMs = (w.endMs + deltaMs).coerceIn(0L, dur),
                )
            }
            line.copy(timestampMs = nextTs, words = nextWords)
        }
        updateActiveProject(proj.copy(lyrics = proj.lyrics.copy(lines = shifted)))
        val sign = if (deltaMs >= 0) "+" else ""
        showToast("Shifted all lyrics by $sign${deltaMs}ms")
    }

    fun importLyricsUri(uri: Uri) = importWhisperOrLyricsUri(uri)

    fun importWhisperOrLyricsUri(uri: Uri) {
        val proj = _activeProject.value ?: return
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (!raw.isNullOrBlank()) {
                val parsed = LrcSrtParser.parse(raw)
                val wordCount = parsed.sumOf { it.words.size }
                if (parsed.isNotEmpty()) {
                    updateActiveProject(
                        proj.copy(
                            lyrics = proj.lyrics.copy(
                                lines = parsed,
                                enabled = true,
                                wordLevelKaraoke = if (wordCount > 0) true else proj.lyrics.wordLevelKaraoke,
                            ),
                        ),
                    )
                    if (wordCount > 0) {
                        showToast("Imported ${parsed.size} lines with $wordCount word timestamps")
                    } else {
                        showToast("Imported ${parsed.size} synced lyric lines")
                    }
                } else {
                    showToast("No lyric cues found in selected file")
                }
            } else {
                showToast("Could not read lyric/Whisper file")
            }
        }
    }

    fun updateExportConfig(config: ExportConfig) {
        _exportConfig.value = config
    }

    fun startExport() {
        enqueueExport()
    }

    fun enqueueExport() {
        val proj = _activeProject.value ?: return
        val cfg = _exportConfig.value
        val ctx = getApplication<Application>()

        val fullTrackSec = (proj.audio.durationMs / 1000L).toInt().coerceAtLeast(5)
        val trimStart = proj.audio.trimStartMs.coerceIn(0L, (proj.audio.durationMs - 1000L).coerceAtLeast(0L))
        val trimEnd = proj.audio.trimEndMs.coerceIn(trimStart + 1000L, proj.audio.durationMs.coerceAtLeast(1000L))
        val effectiveDurationSec = when (cfg.format) {
            ExportFormat.IMAGE_PNG, ExportFormat.IMAGE_JPG -> 1
            else -> if (cfg.useTrimRange) {
                ((trimEnd - trimStart) / 1000L).toInt().coerceIn(5, fullTrackSec)
            } else {
                cfg.previewDurationSec.coerceIn(5, fullTrackSec)
            }
        }
        val ratios = if (cfg.format == ExportFormat.AUDIO_M4A) {
            listOf(proj.aspectRatio)
        } else {
            cfg.ratios.ifEmpty { setOf(proj.aspectRatio) }.toList()
        }
        val projectJson = ProjectCodec.encode(proj)
        val snapMs = positionMs.value
        val baseTime = System.currentTimeMillis()

        viewModelScope.launch {
            ratios.forEachIndexed { idx, ratio ->
                val perJobCfg = cfg.copy(ratios = setOf(ratio))
                val job = ExportJob(
                    projectId = proj.id,
                    projectName = proj.name,
                    format = cfg.format,
                    ratioLabel = if (cfg.format == ExportFormat.AUDIO_M4A) "AUDIO" else ratio.label,
                    resolution = cfg.resolution,
                    fps = cfg.fps,
                    codec = cfg.codec,
                    bitrateMbps = cfg.bitrateMbps,
                    durationSec = effectiveDurationSec,
                    snapshotTimeMs = snapMs,
                    status = ExportJobStatus.QUEUED,
                    progress = 0f,
                    statusText = "Waiting in queue",
                    createdAt = baseTime + idx,
                    updatedAt = baseTime + idx,
                    projectSnapshotJson = projectJson,
                    configJson = ProjectCodec.encodeExportConfig(perJobCfg),
                )
                repository.enqueueExportJob(job)
            }
            ExportForegroundService.enqueueAndStart(ctx)
            val label = if (ratios.size == 1) "Queued 1 export in background" else "Queued ${ratios.size} exports in background"
            showToast(label)
        }
    }

    fun cancelExportJob(jobId: String) {
        ExportForegroundService.cancelJob(getApplication(), jobId)
    }

    fun retryExportJob(jobId: String) {
        ExportForegroundService.retryJob(getApplication(), jobId)
    }

    fun deleteExportJob(jobId: String) {
        viewModelScope.launch { repository.deleteExportJob(jobId) }
    }

    fun cancelAllExports() {
        ExportForegroundService.cancelAll(getApplication())
    }

    fun clearFinishedExports() {
        viewModelScope.launch { repository.clearFinishedExportJobs() }
    }

    fun cancelExport() {
        cancelAllExports()
        _exportProgress.value = ExportProgressState()
    }

    fun dismissExportProgress() {
        if (!_exportProgress.value.isActive) {
            _exportProgress.value = ExportProgressState()
        }
    }

    fun updateHaptics(enabled: Boolean) {
        viewModelScope.launch { repository.updateHaptics(enabled) }
    }

    fun updateAutoSave(enabled: Boolean) {
        viewModelScope.launch { repository.updateAutoSave(enabled) }
    }

    fun updateDefaultFps(fps: Int) {
        viewModelScope.launch { repository.updateDefaultFps(fps) }
    }

    fun updateDefaultResolution(resolution: ExportResolution) {
        viewModelScope.launch { repository.updateDefaultResolution(resolution) }
    }

    fun updateDefaultBitrate(mbps: Int) {
        viewModelScope.launch { repository.updateDefaultBitrate(mbps) }
    }

    fun updateDefaultBackgroundExport(enabled: Boolean) {
        viewModelScope.launch { repository.updateDefaultRunInBackground(enabled) }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    // --- Text Overlays & Stickers ---
    fun addTextOverlay(): TextOverlayItem? {
        val current = _activeProject.value ?: return null
        val newItem = TextOverlayItem(
            text = "New Text",
            offsetY = (-0.14f + (current.textOverlays.size % 3) * 0.08f).coerceIn(-0.4f, 0.4f),
        )
        updateActiveProject(current.copy(textOverlays = current.textOverlays + newItem))
        return newItem
    }

    fun updateTextOverlay(item: TextOverlayItem) {
        val current = _activeProject.value ?: return
        updateActiveProject(
            current.copy(textOverlays = current.textOverlays.map { if (it.id == item.id) item else it }),
        )
    }

    fun deleteTextOverlay(id: String) {
        val current = _activeProject.value ?: return
        updateActiveProject(current.copy(textOverlays = current.textOverlays.filterNot { it.id == id }))
    }

    fun addEmojiSticker(emoji: String): StickerOverlayItem? {
        val current = _activeProject.value ?: return null
        val offset = (current.stickers.size % 4) * 0.05f
        val sticker = StickerOverlayItem(
            kind = StickerKind.EMOJI,
            value = emoji,
            label = emoji,
            offsetX = (0.18f - offset).coerceIn(-0.38f, 0.38f),
            offsetY = (-0.18f + offset).coerceIn(-0.38f, 0.38f),
        )
        updateActiveProject(current.copy(stickers = current.stickers + sticker))
        return sticker
    }

    fun updateSticker(item: StickerOverlayItem) {
        val current = _activeProject.value ?: return
        updateActiveProject(
            current.copy(stickers = current.stickers.map { if (it.id == item.id) item else it }),
        )
    }

    fun deleteSticker(id: String) {
        val current = _activeProject.value ?: return
        updateActiveProject(current.copy(stickers = current.stickers.filterNot { it.id == id }))
    }

    fun loadTrendingGifs() {
        viewModelScope.launch {
            _gifSearchState.value = GifSearchState.Loading
            _gifSearchState.value = GifLibraryClient.fetchTrending()
        }
    }

    fun searchGifs(query: String) {
        viewModelScope.launch {
            _gifSearchState.value = GifSearchState.Loading
            _gifSearchState.value = GifLibraryClient.search(query)
        }
    }

    fun addStickerFromGif(gif: GifStickerResult, onAdded: (String) -> Unit = {}) {
        viewModelScope.launch {
            _gifCaching.value = true
            val localUri = GifLibraryClient.cacheGifLocally(getApplication(), gif.gifUrl)
            _gifCaching.value = false
            val current = _activeProject.value ?: return@launch
            if (localUri == null) {
                showToast("Could not download GIF. Check network connection.")
                return@launch
            }
            val sticker = StickerOverlayItem(
                kind = StickerKind.GIF_URL,
                value = localUri,
                label = gif.title.take(18),
                scale = 1.15f,
                offsetX = 0f,
                offsetY = -0.10f,
            )
            updateActiveProject(current.copy(stickers = current.stickers + sticker))
            onAdded(sticker.id)
            showToast("Added GIF sticker")
        }
    }

    fun importLocalStickerUri(uri: Uri, onAdded: (String) -> Unit = {}) {
        viewModelScope.launch {
            _gifCaching.value = true
            val localUri = GifLibraryClient.copyLocalSticker(getApplication(), uri)
            _gifCaching.value = false
            val current = _activeProject.value ?: return@launch
            if (localUri == null) {
                showToast("Could not import sticker image")
                return@launch
            }
            val sticker = StickerOverlayItem(
                kind = StickerKind.LOCAL_URI,
                value = localUri,
                label = "Sticker",
                scale = 1.15f,
                offsetX = 0f,
                offsetY = -0.10f,
            )
            updateActiveProject(current.copy(stickers = current.stickers + sticker))
            onAdded(sticker.id)
            showToast("Imported local sticker")
        }
    }

    override fun onCleared() {
        super.onCleared()
        clockJob?.cancel()
        audioEngine.stop()
    }
}
