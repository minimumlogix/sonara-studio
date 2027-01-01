package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.audio.configureAppCheck
import com.example.export.ExportForegroundService
import com.example.model.DEFAULT_NIGHT_RADIO_DURATION_MS
import com.example.model.ExportJob
import com.example.model.SonoraProject
import com.example.model.TemplatePreset
import com.example.ui.screens.ProjectHubScreen
import com.example.ui.screens.StudioEditorScreen
import com.example.ui.sheets.ExportModalSheet
import com.example.ui.sheets.ExportQueueSheet
import com.example.ui.sheets.SettingsDialog
import com.example.ui.sheets.TapToSyncSheet
import com.example.ui.sheets.TemplateGallerySheet
import com.example.ui.theme.SonoraColors
import com.example.ui.theme.SonoraStudioTheme
import com.example.viewmodel.SonoraViewModel
import kotlinx.coroutines.launch

const val ROUTE_HUB = "hub"
const val ROUTE_EDITOR = "editor"

class MainActivity : ComponentActivity() {
    private var openQueueTrigger by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)
        if (intent?.getBooleanExtra(ExportForegroundService.EXTRA_OPEN_QUEUE, false) == true) {
            openQueueTrigger++
            intent.removeExtra(ExportForegroundService.EXTRA_OPEN_QUEUE)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
        )
        setContent {
            SonoraStudioTheme {
                SonoraApp(openQueueTrigger = openQueueTrigger)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(ExportForegroundService.EXTRA_OPEN_QUEUE, false)) {
            openQueueTrigger++
            intent.removeExtra(ExportForegroundService.EXTRA_OPEN_QUEUE)
        }
    }
}

@Composable
fun SonoraApp(
    openQueueTrigger: Int = 0,
    vm: SonoraViewModel = viewModel(),
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val projects by vm.projects.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val preferences by vm.preferences.collectAsStateWithLifecycle()
    val activeProject by vm.activeProject.collectAsStateWithLifecycle()
    val isPlaying by vm.isPlaying.collectAsStateWithLifecycle()
    val loopEnabled by vm.loopEnabled.collectAsStateWithLifecycle()
    val positionMs by vm.positionMs.collectAsStateWithLifecycle()
    val fft by vm.fft.collectAsStateWithLifecycle()
    val timeSec by vm.timeSec.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val canRedo by vm.canRedo.collectAsStateWithLifecycle()
    val exportConfig by vm.exportConfig.collectAsStateWithLifecycle()
    val exportJobs by vm.exportJobs.collectAsStateWithLifecycle()
    val toastMessage by vm.toastMessage.collectAsStateWithLifecycle()
    val dspBypass by vm.dspBypass.collectAsStateWithLifecycle()
    val isDspActive by vm.isDspActive.collectAsStateWithLifecycle()
    val whisperModelInfo by vm.whisperModelInfo.collectAsStateWithLifecycle()
    val previewQuality by vm.previewQuality.collectAsStateWithLifecycle()
    val gifSearchState by vm.gifSearchState.collectAsStateWithLifecycle()
    val gifCaching by vm.gifCaching.collectAsStateWithLifecycle()
    val isGeneratingLyrics by vm.isGeneratingLyrics.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var showExportModal by remember { mutableStateOf(false) }
    var showExportQueue by remember { mutableStateOf(false) }
    var showTemplateGallery by remember { mutableStateOf(false) }
    var showTapToSync by remember { mutableStateOf(false) }
    var pendingEnhancedLrc by remember { mutableStateOf(false) }
    var pendingOpenQueueOnEnqueue by remember { mutableStateOf(true) }
    var pendingBundleProject by remember { mutableStateOf<SonoraProject?>(null) }
    var pendingTemplateExport by remember { mutableStateOf<TemplatePreset?>(null) }

    LaunchedEffect(openQueueTrigger) {
        if (openQueueTrigger > 0) {
            showExportQueue = true
        }
    }

    // Zero-permission Android Photo Pickers (Play Policy Compliant)
    val bgPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15),
    ) { uris -> if (uris.isNotEmpty()) vm.addBackgroundMediaUris(uris) }

    val coverPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> uri?.let { vm.importCoverUri(it) } }

    val stickerPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> uri?.let { vm.importLocalStickerUri(it) } }

    // SAF OpenDocument launchers for Audio & LRC/SRT
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            vm.importAudioUri(uri)
        }
    }

    val lyricsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { vm.importWhisperOrLyricsUri(it) } }

    val whisperJsonPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { vm.importWhisperOrLyricsUri(it) } }

    val whisperModelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { vm.inspectWhisperModelUri(it) } }

    // SAF CreateDocument for portable .sonora manifest export
    val bundleExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val target = pendingBundleProject
        if (uri != null && target != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(vm.exportProjectBundleJson(target))
                }
                vm.showToast("Exported \"${target.name}.sonora.json\"")
            }.onFailure {
                vm.showToast("Could not export project bundle")
            }
        }
        pendingBundleProject = null
    }

    // SAF CreateDocument for portable .sntpl template export
    val templateExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val target = pendingTemplateExport
        if (uri != null && target != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(vm.exportTemplateBundleJson(target))
                }
                vm.showToast("Exported template \"${target.name}.sntpl.json\"")
            }.onFailure {
                vm.showToast("Could not export template bundle")
            }
        }
        pendingTemplateExport = null
    }

    // SAF OpenDocument for importing .sonora.json / .sntpl.json bundles
    val bundleImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { raw ->
                vm.importBundleJson(
                    rawJson = raw,
                    openImmediately = true,
                    onOpenProject = {
                        showTemplateGallery = false
                        navController.navigate(ROUTE_EDITOR)
                    },
                )
            } ?: vm.showToast("Could not read selected bundle file")
        }
    }

    // SAF CreateDocument for portable .lrc / enhanced word-level .lrc lyric export
    val lrcExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val target = activeProject
        if (uri != null && target != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(vm.exportLyricsAsLrc(target, enhancedWords = pendingEnhancedLrc))
                }
                val kind = if (pendingEnhancedLrc) "enhanced word-level .lrc" else ".lrc"
                vm.showToast("Exported $kind for \"${target.name}\"")
            }.onFailure {
                vm.showToast("Could not export .lrc file")
            }
        }
        pendingEnhancedLrc = false
    }

    // Notification permission for Android 13+ background export status notification
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        showExportModal = false
        if (pendingOpenQueueOnEnqueue) showExportQueue = true
        vm.enqueueExport()
    }

    fun dispatchEnqueue(openQueueAfter: Boolean) {
        pendingOpenQueueOnEnqueue = openQueueAfter
        val needsNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (needsNotifPermission) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            showExportModal = false
            if (openQueueAfter) showExportQueue = true
            vm.enqueueExport()
        }
    }

    fun openExportOutput(job: ExportJob) {
        val uriStr = job.outputUri ?: return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(uriStr), job.format.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Open export"))
        }.onFailure {
            vm.showToast("Saved at ${job.outputPath ?: "Media gallery"}")
        }
    }

    fun shareExportOutput(job: ExportJob) {
        val uriStr = job.outputUri ?: return
        runCatching {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = job.format.mimeType
                putExtra(Intent.EXTRA_STREAM, Uri.parse(uriStr))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share export"))
        }.onFailure {
            vm.showToast("Unable to share this file")
        }
    }

    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.consumeToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SonoraColors.BgCanvas),
    ) {
        NavHost(navController = navController, startDestination = ROUTE_HUB) {
            composable(ROUTE_HUB) {
                ProjectHubScreen(
                    projects = projects,
                    templates = templates,
                    exportJobs = exportJobs,
                    onOpenProject = { proj ->
                        vm.openProject(proj)
                        navController.navigate(ROUTE_EDITOR)
                    },
                    onQuickStart = { kind ->
                        scope.launch {
                            vm.createQuickStart(kind)
                            navController.navigate(ROUTE_EDITOR)
                        }
                    },
                    onApplyTemplate = { tpl ->
                        vm.applyTemplate(tpl) {
                            navController.navigate(ROUTE_EDITOR)
                        }
                    },
                    onDeleteTemplate = vm::deleteTemplate,
                    onDuplicateProject = vm::duplicateProject,
                    onRenameProject = vm::renameProject,
                    onExportBundle = { proj ->
                        pendingBundleProject = proj
                        bundleExporter.launch("${proj.name.replace(' ', '_')}.sonora.json")
                    },
                    onDeleteProject = vm::deleteProject,
                    onImportBundle = {
                        bundleImporter.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                    },
                    onOpenTemplateGallery = { showTemplateGallery = true },
                    onOpenExportQueue = { showExportQueue = true },
                    onOpenSettings = { showSettings = true },
                )
            }

            composable(ROUTE_EDITOR) {
                val proj = activeProject
                if (proj != null) {
                    StudioEditorScreen(
                        project = proj,
                        fft = fft,
                        isPlaying = isPlaying,
                        loopEnabled = loopEnabled,
                        positionMs = positionMs,
                        timeSec = timeSec,
                        canUndo = canUndo,
                        canRedo = canRedo,
                        hapticsEnabled = preferences.hapticsEnabled,
                        exportJobs = exportJobs,
                        dspBypass = dspBypass,
                        isDspActive = isDspActive,
                        previewQuality = previewQuality,
                        whisperModelInfo = whisperModelInfo,
                        isGeneratingLyrics = isGeneratingLyrics,
                        onCyclePreviewQuality = vm::cyclePreviewQuality,
                        onToggleDspBypass = vm::toggleDspBypass,
                        onBack = {
                            vm.pauseAudio()
                            navController.popBackStack()
                        },
                        onUpdateProject = vm::updateActiveProject,
                        onUndo = vm::undo,
                        onRedo = vm::redo,
                        onTogglePlay = vm::togglePlay,
                        onToggleLoop = vm::toggleLoop,
                        onSeek = vm::seekTo,
                        onScrubStateChange = vm::setScrubbing,
                        onScrubPreview = vm::previewScrubFft,
                        onOpenExport = { showExportModal = true },
                        onOpenExportQueue = { showExportQueue = true },
                        onPickBackgroundPhoto = {
                            bgPhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                            )
                        },
                        onPickCoverPhoto = {
                            coverPhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onImportAudioFile = {
                            audioPicker.launch(arrayOf("audio/*"))
                        },
                        onImportLrcFile = {
                            lyricsPicker.launch(arrayOf("text/*", "application/json", "application/octet-stream"))
                        },
                        onExportLrcFile = {
                            if (proj.lyrics.lines.isEmpty()) {
                                vm.showToast("No lyric lines to export yet")
                            } else {
                                pendingEnhancedLrc = false
                                lrcExporter.launch("${proj.name.replace(' ', '_')}.lrc")
                            }
                        },
                        onExportEnhancedLrc = {
                            if (proj.lyrics.lines.isEmpty()) {
                                vm.showToast("No lyric lines to export yet")
                            } else {
                                pendingEnhancedLrc = true
                                lrcExporter.launch("${proj.name.replace(' ', '_')}_words.lrc")
                            }
                        },
                        onOpenTapToSync = { showTapToSync = true },
                        onImportWhisperJson = {
                            whisperJsonPicker.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                        },
                        onSelectWhisperModel = {
                            whisperModelPicker.launch(arrayOf("application/octet-stream", "*/*"))
                        },
                        onAlignWordsOffline = {
                            vm.alignLyricsWithWordSync(retimeLines = false)
                        },
                        onSaveTemplate = vm::saveCurrentAsTemplate,
                        onSaveModulation = vm::saveModulation,
                        onRemoveModulation = vm::removeModulation,
                        onAutoExtractPalette = vm::autoExtractPaletteForLayer,
                        onAutoSyncLyrics = vm::autoSyncLyrics,
                        onGenerateSectionLyrics = vm::generateSectionLyrics,
                        onSpreadLyricsEvenly = vm::spreadLyricsEvenly,
                        onShiftAllLyrics = vm::shiftAllLyrics,
                        onAddKeyframe = vm::addKeyframe,
                        onUpdateKeyframe = vm::updateKeyframe,
                        onDeleteKeyframe = vm::deleteKeyframe,
                        onUpdateLyricLine = vm::updateLyricLine,
                        onDeleteLyricLine = vm::deleteLyricLine,
                        gifSearchState = gifSearchState,
                        gifCaching = gifCaching,
                        onAddTextOverlay = vm::addTextOverlay,
                        onUpdateTextOverlay = vm::updateTextOverlay,
                        onDeleteTextOverlay = vm::deleteTextOverlay,
                        onAddEmojiSticker = vm::addEmojiSticker,
                        onLoadTrendingGifs = vm::loadTrendingGifs,
                        onSearchGifs = vm::searchGifs,
                        onSelectGif = vm::addStickerFromGif,
                        onImportLocalSticker = {
                            stickerPhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onUpdateSticker = vm::updateSticker,
                        onDeleteSticker = vm::deleteSticker,
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 84.dp),
        )
    }

    if (showExportModal) {
        val durMs = activeProject?.audio?.durationMs ?: DEFAULT_NIGHT_RADIO_DURATION_MS
        ExportModalSheet(
            config = exportConfig,
            durationSec = (durMs / 1000L).toInt(),
            trimStartMs = activeProject?.audio?.trimStartMs ?: 0L,
            trimEndMs = activeProject?.audio?.trimEndMs ?: durMs,
            onConfigChange = vm::updateExportConfig,
            onStartExport = { dispatchEnqueue(openQueueAfter = true) },
            onQueueExport = { dispatchEnqueue(openQueueAfter = false) },
            onOpenQueue = {
                showExportModal = false
                showExportQueue = true
            },
            activeQueueCount = exportJobs.count { it.isActive },
            onDismiss = { showExportModal = false },
        )
    }

    if (showExportQueue) {
        ExportQueueSheet(
            jobs = exportJobs,
            onCancelJob = vm::cancelExportJob,
            onRetryJob = vm::retryExportJob,
            onDeleteJob = vm::deleteExportJob,
            onOpenOutput = ::openExportOutput,
            onShareOutput = ::shareExportOutput,
            onCancelAll = vm::cancelAllExports,
            onClearFinished = vm::clearFinishedExports,
            onDismiss = { showExportQueue = false },
        )
    }

    if (showSettings) {
        SettingsDialog(
            preferences = preferences,
            onUpdateHaptics = vm::updateHaptics,
            onUpdateAutoSave = vm::updateAutoSave,
            onUpdateDefaultFps = vm::updateDefaultFps,
            onUpdateDefaultResolution = vm::updateDefaultResolution,
            onUpdateDefaultBitrate = vm::updateDefaultBitrate,
            onUpdateDefaultBackgroundExport = vm::updateDefaultBackgroundExport,
            onDismiss = { showSettings = false },
        )
    }

    if (showTemplateGallery) {
        TemplateGallerySheet(
            templates = templates,
            onApplyTemplate = { tpl ->
                showTemplateGallery = false
                vm.applyTemplate(tpl) {
                    navController.navigate(ROUTE_EDITOR)
                }
            },
            onExportTemplate = { tpl ->
                pendingTemplateExport = tpl
                templateExporter.launch("${tpl.name.replace(' ', '_')}.sntpl.json")
            },
            onDeleteTemplate = vm::deleteTemplate,
            onImportBundle = {
                bundleImporter.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
            },
            onDismiss = { showTemplateGallery = false },
        )
    }

    if (showTapToSync) {
        val currentProj = activeProject
        if (currentProj != null) {
            TapToSyncSheet(
                project = currentProj,
                positionMs = positionMs,
                isPlaying = isPlaying,
                hapticsEnabled = preferences.hapticsEnabled,
                onTogglePlay = vm::togglePlay,
                onSeek = vm::seekTo,
                onUpdateLyricsLines = vm::updateLyricsLines,
                onUpdateTrim = { startMs, endMs ->
                    vm.updateActiveProject(
                        currentProj.copy(
                            audio = currentProj.audio.copy(trimStartMs = startMs, trimEndMs = endMs),
                        ),
                    )
                },
                onUpdateSpeed = vm::updatePlaybackSpeed,
                onAlignWordsOffline = { vm.alignLyricsWithWordSync(retimeLines = false) },
                onDismiss = { showTapToSync = false },
            )
        }
    }
}
