package com.example.model

import androidx.compose.ui.graphics.Color
import java.util.UUID

enum class AspectRatioPreset(
    val label: String,
    val widthRatio: Float,
    val heightRatio: Float,
    val baseWidth: Int,
    val baseHeight: Int,
    val platformHint: String,
) {
    RATIO_16_9("16:9", 16f, 9f, 1920, 1080, "YouTube"),
    RATIO_9_16("9:16", 9f, 16f, 1080, 1920, "Reels / Shorts"),
    RATIO_1_1("1:1", 1f, 1f, 1080, 1080, "Square"),
    RATIO_4_5("4:5", 4f, 5f, 1080, 1350, "Instagram Feed"),
    RATIO_4_3("4:3", 4f, 3f, 1440, 1080, "Classic"),
}

enum class SpectrumType(val label: String, val shortTag: String) {
    LINEAR_BARS("Linear Bars", "BAR"),
    MIRRORED_BARS("Mirrored Bars", "MIR"),
    CIRCULAR_RING("Circular Ring", "CIR"),
    RADIAL_HALO("Radial Halo", "HLO"),
    BEZIER_WAVE("Bezier Wave", "WAV"),
    DOT_MATRIX("Dot Matrix", "DOT"),
    LED_VU("LED VU Meter", "VU"),
    PARTICLE_ORBITALS("Orbitals", "ORB"),
    OSCILLOSCOPE("Oscilloscope", "OSC"),
    LINE_ART("Minimal Line", "LIN"),
    FLUID_BLOBS("Fluid Blobs", "FLD"),
    WIREFRAME_TERRAIN("3D Terrain", "3D"),
}

enum class LayerBlendMode(val label: String, val badge: String) {
    NORMAL("Normal", "NRM"),
    ADD("Add", "ADD"),
    SCREEN("Screen", "SCR"),
    OVERLAY("Overlay", "OVL"),
    MULTIPLY("Multiply", "MUL"),
}

enum class FrequencyBand(val label: String, val hzRange: String) {
    SUB("Sub", "20–60 Hz"),
    BASS("Bass", "60–250 Hz"),
    MID("Mid", "250–4k Hz"),
    HIGH("High", "4–20 kHz"),
}

enum class ModTarget(val label: String) {
    SPECTRUM_SCALE("Spectrum Pulse"),
    BG_SCALE("Beat Zoom"),
    SHAKE("Camera Shake"),
    BLOOM("Bloom Glow"),
    PARTICLE_SPEED("Particle Speed"),
    CHROMATIC("Chromatic Shift"),
    ALBUM_PULSE("Album Art Pulse"),
}

enum class ParticleType(val label: String) {
    NONE("Off"),
    BOKEH("Bokeh Orbs"),
    DUST("Dust Motes"),
    RAIN("Rain Streaks"),
    SNOW("Snowfall"),
    EMBERS("Embers"),
    PETALS("Petals"),
    SMOKE("Rising Mist"),
}

enum class LutPreset(val label: String, val tintHex: Long, val contrast: Float, val saturation: Float) {
    NONE("Natural", 0x00000000, 1.0f, 1.0f),
    OBSIDIAN("Obsidian", 0x227C5CFF, 1.16f, 0.92f),
    TEAL_ORANGE("Cinema T&O", 0x2800A8B5, 1.14f, 1.18f),
    NOIR("Silver Noir", 0x18FFFFFF, 1.25f, 0.15f),
    LOFI_WARM("Lo-Fi Tape", 0x2CF5A623, 0.96f, 0.88f),
    CYBER_ROSE("Cyber Rose", 0x26FF4D6A, 1.18f, 1.24f),
    MIDNIGHT("Midnight", 0x2E1A3B6E, 1.10f, 0.85f),
}

enum class LyricAnimationStyle(val label: String) {
    FADE("Fade"),
    SLIDE("Slide Up"),
    KARAOKE("Karaoke"),
    TYPEWRITER("Typewriter"),
    BLUR_IN("Blur In"),
}

enum class LyricFontChoice(val label: String) {
    INTER("Inter"),
    SPACE_GROTESK("Space Grotesk"),
    PLAYFAIR("Playfair Serif"),
    JETBRAINS_MONO("JetBrains Mono"),
}

enum class ProgressBarStyle(val label: String) {
    NONE("Hidden"),
    THIN_LINE("Thin Line"),
    PILL("Pill Bar"),
    CIRCULAR_ARC("Arc Ring"),
}

enum class TurntableStyle(val label: String) {
    NONE("Hidden"),
    VINYL("Vinyl Disc"),
    CASSETTE("Cassette"),
}

enum class NoiseType(val label: String) {
    NONE("Off"),
    VINYL_CRACKLE("Vinyl Crackle"),
    RAIN_SOFT("Soft Rain"),
    TAPE_HISS("Tape Hiss"),
}

enum class FadeCurve(val label: String) {
    LINEAR("Linear"),
    EXPONENTIAL("Exp"),
    S_CURVE("S-Curve"),
}

enum class KeyframeEasing(val label: String) {
    LINEAR("Linear"),
    EASE_IN_OUT("Ease I/O"),
    CUBIC_BEZIER("Bezier"),
    BOUNCE("Bounce"),
}

enum class BundledAsset(val id: String, val label: String, val category: String, val isPortrait: Boolean = false) {
    OBSIDIAN_AURORA("asset_aurora", "Obsidian Aurora", "Wallpaper"),
    SYNTH_HORIZON("asset_synth", "Synth Horizon", "Wallpaper"),
    LOFI_VINYL("asset_vinyl", "Lo-Fi Vinyl", "Cover Art"),
    MIDNIGHT_RAIN("asset_rain", "Midnight Rain", "Wallpaper", isPortrait = true),
    DARK_GRADIENT("asset_obsidian", "Pure Obsidian", "Minimal"),
}

enum class StudioTool(val label: String) {
    MEDIA("Media"),
    TEXT("Text"),
    STICKERS("Stickers"),
    SPECTRUM("Spectrum"),
    FX("FX"),
    LYRICS("Lyrics"),
    WIDGETS("Widgets"),
    AUDIO("Audio"),
    LAYERS("Layers"),
}

data class ModulationBinding(
    val id: String = UUID.randomUUID().toString(),
    val target: ModTarget,
    val band: FrequencyBand = FrequencyBand.BASS,
    val amount: Float = 0.55f, // -1f..1f
    val attack: Float = 0.35f, // 0..1 (higher = snappier)
    val release: Float = 0.22f, // 0..1 (higher = faster decay)
)

data class SpectrumLayer(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Spectrum 1",
    val type: SpectrumType = SpectrumType.CIRCULAR_RING,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val barCount: Int = 56,
    val barSpacing: Float = 0.35f, // 0..0.8
    val cornerRadius: Float = 0.8f,
    val thickness: Float = 0.55f, // 0.1..1
    val scale: Float = 1.0f, // 0.4..1.8
    val offsetX: Float = 0f, // -0.5..0.5
    val offsetY: Float = 0f, // -0.5..0.5
    val rotationDeg: Float = 0f,
    val opacity: Float = 0.95f,
    val glowIntensity: Float = 0.65f,
    val mirror: Boolean = true,
    val startColorHex: Long = 0xFF7C5CFF,
    val endColorHex: Long = 0xFF00E5C3,
    val blendMode: LayerBlendMode = LayerBlendMode.ADD,
    val reactiveBand: FrequencyBand = FrequencyBand.BASS,
    val reactivity: Float = 0.85f,
)

enum class BackgroundMediaKind(val label: String) {
    IMAGE("Image"),
    GIF("GIF"),
    VIDEO("Video"),
}

enum class BackgroundTransition(val label: String) {
    NONE("Cut"),
    CROSSFADE("Crossfade"),
    ZOOM_FADE("Zoom Fade"),
    SLIDE_LEFT("Slide"),
}

data class BackgroundClip(
    val id: String = UUID.randomUUID().toString(),
    val uri: String, // content://, file://, or asset://<BundledAsset.id>
    val kind: BackgroundMediaKind = BackgroundMediaKind.IMAGE,
    val durationMs: Long = 5000L, // Display duration on background layer (auto-probed for video)
    val muted: Boolean = true, // Video audio muted by default
    val volume: Float = 0f,
    val label: String = "Clip",
)

data class MediaSettings(
    val backgroundAssetId: String = BundledAsset.OBSIDIAN_AURORA.id,
    val customBackgroundUri: String? = null,
    val backgroundHidden: Boolean = false,
    val backgroundClips: List<BackgroundClip> = emptyList(),
    val backgroundLoopEnabled: Boolean = true,
    val backgroundLoopTransition: BackgroundTransition = BackgroundTransition.CROSSFADE,
    val backgroundTransitionMs: Long = 600L,
    val coverAssetId: String = BundledAsset.LOFI_VINYL.id,
    val customCoverUri: String? = null,
    val showCoverFrame: Boolean = true,
    val coverCornerRadius: Float = 24f,
    val coverScale: Float = 1.0f,
    val coverOffsetX: Float = 0f,
    val coverOffsetY: Float = 0f,
    val coverOpacity: Float = 1f,
    val backgroundBlur: Float = 0.32f,
    val backgroundDim: Float = 0.38f,
    val smartFitEnabled: Boolean = true,
    val ambientGlowEnabled: Boolean = true,
)

data class FxSettings(
    val bloom: Float = 0.55f,
    val filmGrain: Float = 0.16f,
    val vignette: Float = 0.42f,
    val chromaticAberration: Float = 0.12f,
    val vhsScanlines: Float = 0f,
    val cameraShake: Float = 0.18f,
    val beatZoom: Float = 0.25f,
    val kenBurnsEnabled: Boolean = true,
    val particleType: ParticleType = ParticleType.DUST,
    val particleDensity: Float = 0.55f,
    val particleSpeed: Float = 0.45f,
    val particleWind: Float = 0.1f,
    val lutPreset: LutPreset = LutPreset.NONE,
    val exposure: Float = 0f, // -1..1
    val contrast: Float = 1.0f, // 0.5..1.8
    val saturation: Float = 1.0f, // 0..2
    val temperature: Float = 0f, // -1..1
    val customLutName: String? = null,
)

data class LyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

data class LyricLine(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
)

data class LyricSettings(
    val enabled: Boolean = true,
    val lines: List<LyricLine> = defaultDemoLyrics(),
    val animation: LyricAnimationStyle = LyricAnimationStyle.KARAOKE,
    val font: LyricFontChoice = LyricFontChoice.SPACE_GROTESK,
    val fontSizeSp: Float = 22f,
    val letterSpacing: Float = 0.02f,
    val offsetX: Float = 0f, // relative to canvas width (-0.45..0.45)
    val offsetY: Float = 0.30f, // relative to canvas height (-0.45..0.45)
    val showPillBackground: Boolean = false,
    val textColorHex: Long = 0xFFF4F6FA,
    val highlightColorHex: Long = 0xFF00E5C3,
    val dropShadow: Boolean = true,
    val wordLevelKaraoke: Boolean = true,
)

const val DEFAULT_NIGHT_RADIO_URI = "raw://night_radio"
const val DEFAULT_NIGHT_RADIO_DURATION_MS = 164_184L

data class WidgetSettings(
    val showTrackCard: Boolean = true,
    val trackTitle: String = "Night Radio",
    val artistName: String = "Sonora Studio",
    val trackCardOffsetX: Float = 0f,
    val trackCardOffsetY: Float = -0.34f,
    val turntableOffsetX: Float = 0f,
    val turntableOffsetY: Float = 0f,
    val progressBarStyle: ProgressBarStyle = ProgressBarStyle.PILL,
    val showTimer: Boolean = true,
    val showRemainingTime: Boolean = false,
    val turntableStyle: TurntableStyle = TurntableStyle.NONE,
    val showWatermark: Boolean = false,
)

data class AudioSettings(
    val audioUri: String? = DEFAULT_NIGHT_RADIO_URI,
    val audioFileName: String = "Night Radio.mp3",
    val durationMs: Long = DEFAULT_NIGHT_RADIO_DURATION_MS,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = DEFAULT_NIGHT_RADIO_DURATION_MS,
    val fadeInMs: Long = 1500L,
    val fadeOutMs: Long = 2500L,
    val fadeCurve: FadeCurve = FadeCurve.S_CURVE,
    val speed: Float = 1.0f,
    val pitchSemitones: Int = 0,
    val normalizeLufs: Boolean = true,
    val eqPreset: String = "Lo-Fi",
    val eqBands: List<Float> = listOf(2f, 3f, 2f, 0f, -1f, -2f, 0f, 1f, -1f, -2f),
    val ambientNoise: NoiseType = NoiseType.NONE,
    val ambientNoiseMix: Float = 0.0f,
    val waveformPeaks: List<Float> = defaultWaveformPeaks(),
    val beatMarkersMs: List<Long> = defaultBeatMarkers(),
)

data class Keyframe(
    val id: String = UUID.randomUUID().toString(),
    val timeMs: Long,
    val property: String, // "Scale", "Opacity", "Blur", "Rotation"
    val value: Float,
    val easing: KeyframeEasing = KeyframeEasing.EASE_IN_OUT,
)

data class TextOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "Your Text",
    val font: LyricFontChoice = LyricFontChoice.SPACE_GROTESK,
    val fontSizeSp: Float = 26f,
    val colorHex: Long = 0xFFF4F6FA,
    val bgPill: Boolean = false,
    val bgColorHex: Long = 0xCC111319,
    val bold: Boolean = true,
    val letterSpacing: Float = 0.02f,
    val offsetX: Float = 0f, // -0.45..0.45
    val offsetY: Float = -0.14f, // -0.45..0.45
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val shadow: Boolean = true,
)

enum class StickerKind { EMOJI, GIF_URL, LOCAL_URI }

data class StickerOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val kind: StickerKind = StickerKind.EMOJI,
    val value: String,
    val label: String = "",
    val scale: Float = 1.0f, // 0.3..3.0
    val offsetX: Float = 0.22f, // -0.45..0.45
    val offsetY: Float = -0.18f, // -0.45..0.45
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
)

data class SonoraProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Untitled Session",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_16_9,
    val media: MediaSettings = MediaSettings(),
    val spectrumLayers: List<SpectrumLayer> = listOf(SpectrumLayer()),
    val fx: FxSettings = FxSettings(),
    val lyrics: LyricSettings = LyricSettings(),
    val widgets: WidgetSettings = WidgetSettings(),
    val audio: AudioSettings = AudioSettings(),
    val textOverlays: List<TextOverlayItem> = emptyList(),
    val stickers: List<StickerOverlayItem> = emptyList(),
    val modulations: List<ModulationBinding> = defaultModulations(),
    val keyframes: List<Keyframe> = listOf(
        Keyframe(timeMs = 0L, property = "Scale", value = 1.0f),
        Keyframe(timeMs = 16000L, property = "Scale", value = 1.08f),
        Keyframe(timeMs = 32000L, property = "Scale", value = 1.02f),
    ),
)

data class TemplatePreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val aspectRatio: AspectRatioPreset,
    val previewAssetId: String,
    val projectJson: String,
)

enum class ExportResolution(val label: String, val shortSide: Int) {
    RES_480P("480p", 480),
    RES_720P("720p", 720),
    RES_1080P("1080p", 1080),
    RES_1440P("2K", 1440),
    RES_2160P("4K", 2160),
}

enum class ExportCodec(val label: String, val mimeType: String) {
    H264("H.264", "video/avc"),
    HEVC("H.265 / HEVC", "video/hevc"),
}

enum class ExportFormat(val label: String, val extension: String, val mimeType: String, val category: String) {
    VIDEO_MP4("Video MP4", "mp4", "video/mp4", "VIDEO"),
    AUDIO_M4A("Audio M4A", "m4a", "audio/mp4", "AUDIO"),
    IMAGE_PNG("Image PNG", "png", "image/png", "IMAGE"),
    IMAGE_JPG("Image JPG", "jpg", "image/jpeg", "IMAGE"),
}

enum class RenderQualityPreset(
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val defaultShortSide: Int,
    val defaultFps: Int,
    val defaultBitrateMbps: Int,
) {
    DRAFT("Draft Fast", "FAST", "720p · 24fps · Quick share", 720, 24, 6),
    BALANCED("Balanced HD", "HD", "1080p · 30fps · Sharp & fast", 1080, 30, 12),
    STUDIO_MASTER("Studio Master", "PRO", "1080p/4K · 60fps · Max detail", 1080, 60, 20),
}

enum class PreviewQuality(val label: String, val particleFactor: Float, val grainFactor: Float, val blurScale: Float) {
    DRAFT("Draft", 0.35f, 0.0f, 0.5f),
    HALF("Half", 0.65f, 0.45f, 0.78f),
    FULL("Full", 1.0f, 1.0f, 1.0f),
}

data class ExportConfig(
    val format: ExportFormat = ExportFormat.VIDEO_MP4,
    val ratios: Set<AspectRatioPreset> = setOf(AspectRatioPreset.RATIO_16_9),
    val resolution: ExportResolution = ExportResolution.RES_1080P,
    val fps: Int = 30,
    val codec: ExportCodec = ExportCodec.H264,
    val bitrateMbps: Int = 16,
    val audioBitrateKbps: Int = 192,
    val audioSampleRateHz: Int = 44100,
    val runInBackground: Boolean = true,
    val useTrimRange: Boolean = false,
    val qualityPreset: RenderQualityPreset = RenderQualityPreset.BALANCED,
    val preferGpuSurface: Boolean = true,
    val previewDurationSec: Int = (DEFAULT_NIGHT_RADIO_DURATION_MS / 1000L).toInt(),
)

enum class ExportJobStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("Exporting"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
}

data class ExportJob(
    val id: String = UUID.randomUUID().toString(),
    val projectId: String,
    val projectName: String,
    val format: ExportFormat = ExportFormat.VIDEO_MP4,
    val ratioLabel: String = "16:9",
    val resolution: ExportResolution = ExportResolution.RES_1080P,
    val fps: Int = 30,
    val codec: ExportCodec = ExportCodec.H264,
    val bitrateMbps: Int = 16,
    val durationSec: Int = 30,
    val snapshotTimeMs: Long = 0L,
    val status: ExportJobStatus = ExportJobStatus.QUEUED,
    val progress: Float = 0f,
    val statusText: String = "Waiting in queue",
    val fpsMeasured: Float = 0f,
    val speedMultiplier: Float = 0f,
    val etaSeconds: Int = 0,
    val outputPath: String? = null,
    val outputUri: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val projectSnapshotJson: String,
    val configJson: String,
) {
    val isActive: Boolean get() = status == ExportJobStatus.QUEUED || status == ExportJobStatus.RUNNING
    val isFinished: Boolean get() = status == ExportJobStatus.COMPLETED || status == ExportJobStatus.FAILED || status == ExportJobStatus.CANCELLED
}

data class ExportProgressState(
    val isActive: Boolean = false,
    val isCompleted: Boolean = false,
    val isFailed: Boolean = false,
    val progress: Float = 0f,
    val currentRatioLabel: String = "16:9",
    val outputFormatLabel: String = "MP4",
    val fps: Float = 0f,
    val speedMultiplier: Float = 0f,
    val etaSeconds: Int = 0,
    val outputPath: String? = null,
    val errorMessage: String? = null,
)

object GradientPalettes {
    val presets: List<Pair<String, Pair<Long, Long>>> = listOf(
        "Aurora" to (0xFF7C5CFFL to 0xFF00E5C3L),
        "Sunset" to (0xFFFF4D6AL to 0xFFF5A623L),
        "Glacier" to (0xFF38BDF8L to 0xFF818CF8L),
        "Ember" to (0xFFF97316L to 0xFFEC4899L),
        "Mono" to (0xFFF4F6FAL to 0xFF949BA8L),
        "Acid" to (0xFFA3E635L to 0xFF00E5C3L),
    )
}

object EqPresets {
    val presets: Map<String, List<Float>> = mapOf(
        "Flat" to List(10) { 0f },
        "Lo-Fi" to listOf(2f, 3f, 2f, 0f, -1f, -2f, 0f, 1f, -1f, -2f),
        "Bass Boost" to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 1f, 2f, 2f),
        "Vocal Clarity" to listOf(-2f, -1f, 0f, 2f, 4f, 4f, 3f, 1f, 0f, -1f),
        "Vinyl Warmth" to listOf(3f, 3f, 2f, 1f, 0f, -1f, -2f, -3f, -4f, -4f),
        "Podcast" to listOf(-4f, -2f, 1f, 3f, 4f, 3f, 2f, 1f, -1f, -2f),
    )
}

fun Color.toArgbLong(): Long {
    val a = (alpha * 255f).toInt().coerceIn(0, 255)
    val r = (red * 255f).toInt().coerceIn(0, 255)
    val g = (green * 255f).toInt().coerceIn(0, 255)
    val b = (blue * 255f).toInt().coerceIn(0, 255)
    return (a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
}

fun defaultModulations(): List<ModulationBinding> = listOf(
    ModulationBinding(
        target = ModTarget.SPECTRUM_SCALE,
        band = FrequencyBand.BASS,
        amount = 0.72f,
        attack = 0.45f,
        release = 0.25f,
    ),
    ModulationBinding(
        target = ModTarget.BG_SCALE,
        band = FrequencyBand.SUB,
        amount = 0.28f,
        attack = 0.50f,
        release = 0.18f,
    ),
    ModulationBinding(
        target = ModTarget.SHAKE,
        band = FrequencyBand.SUB,
        amount = 0.22f,
        attack = 0.65f,
        release = 0.30f,
    ),
    ModulationBinding(
        target = ModTarget.BLOOM,
        band = FrequencyBand.HIGH,
        amount = 0.42f,
        attack = 0.40f,
        release = 0.20f,
    ),
)

fun defaultDemoLyrics(): List<LyricLine> = listOf(
    LyricLine(timestampMs = 8_500L, text = "Eyes up, been up, I got nowhere to go"),
    LyricLine(timestampMs = 12_800L, text = "Bouncing off the walls, I couldn't sleep it off"),
    LyricLine(timestampMs = 17_200L, text = "Moving at a pace that's kinda like I'm moving slow"),
    LyricLine(timestampMs = 21_500L, text = "Nothing on my mind, just what's on the radio"),
    LyricLine(timestampMs = 25_800L, text = "Drifting through the lights and out of conscious thoughts"),
    LyricLine(timestampMs = 30_200L, text = "Buildings in the night that form a city block"),
    LyricLine(timestampMs = 34_500L, text = "People everywhere that look like nobody you know"),
    LyricLine(timestampMs = 38_500L, text = "Nothing on my mind, just what's on the radio"),
    LyricLine(timestampMs = 42_500L, text = "Radio, radio, radio..."),
    LyricLine(timestampMs = 55_500L, text = "Nothing on my mind, just what's on the radio"),
    LyricLine(timestampMs = 76_000L, text = "I thought I felt somebody there watching over"),
    LyricLine(timestampMs = 80_000L, text = "I looked over my shoulder, that's when I noticed"),
    LyricLine(timestampMs = 84_200L, text = "That the thoughts were gone, but no, they only got displaced"),
    LyricLine(timestampMs = 88_800L, text = "Faded into a memory, it was only a moment"),
    LyricLine(timestampMs = 93_000L, text = "I came back to it, I couldn't hold it"),
    LyricLine(timestampMs = 97_200L, text = "In this state it's more like everything was open"),
    LyricLine(timestampMs = 101_500L, text = "Not knowing, not asking, it only happened once"),
    LyricLine(timestampMs = 106_000L, text = "Like it was meant to happen"),
    LyricLine(timestampMs = 109_500L, text = "Radio, radio, radio..."),
    LyricLine(timestampMs = 122_500L, text = "Nothing on my mind, just what's on the radio"),
    LyricLine(timestampMs = 127_000L, text = "Radio, radio, radio..."),
    LyricLine(timestampMs = 139_500L, text = "Nothing on my mind, just what's on the radio"),
)

fun defaultWaveformPeaks(count: Int = 96): List<Float> = listOf(
    0.16f, 0.21f, 0.21f, 0.15f, 0.53f, 0.85f, 0.96f, 0.97f, 0.8f, 0.96f, 0.87f, 1.0f,
    0.92f, 0.84f, 0.97f, 0.88f, 0.96f, 0.9f, 0.89f, 0.97f, 0.86f, 0.97f, 0.89f, 0.91f,
    0.74f, 0.88f, 0.89f, 0.92f, 0.89f, 0.88f, 0.89f, 0.94f, 0.86f, 0.89f, 0.89f, 0.93f,
    0.85f, 0.84f, 0.86f, 0.93f, 0.86f, 0.86f, 0.84f, 0.92f, 0.55f, 0.65f, 0.8f, 0.87f,
    0.94f, 0.92f, 0.89f, 1.0f, 0.81f, 0.95f, 0.88f, 0.95f, 0.93f, 0.81f, 0.94f, 0.94f,
    0.88f, 0.95f, 0.63f, 0.52f, 0.86f, 0.87f, 0.88f, 0.95f, 0.91f, 0.87f, 0.86f, 0.94f,
    0.88f, 0.89f, 0.89f, 0.91f, 0.9f, 0.89f, 0.89f, 0.94f, 0.87f, 0.87f, 0.88f, 0.84f,
    0.55f, 0.57f, 0.53f, 0.54f, 0.59f, 0.59f, 0.59f, 0.58f, 0.59f, 0.44f, 0.08f, 0.08f,
)

fun defaultBeatMarkers(durationMs: Long = DEFAULT_NIGHT_RADIO_DURATION_MS, bpm: Int = 108): List<Long> {
    val interval = (60_000f / bpm).toLong().coerceAtLeast(350L)
    val markers = mutableListOf<Long>()
    var t = 0L
    while (t < durationMs) {
        markers.add(t)
        t += interval
    }
    return markers
}

fun formatTimecode(ms: Long, showMillis: Boolean = false): String {
    val clamped = ms.coerceAtLeast(0L)
    val totalSec = clamped / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return if (showMillis) {
        val centi = (clamped % 1000L) / 10L
        "%02d:%02d.%02d".format(mins, secs, centi)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}
