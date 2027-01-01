package com.example.model

const val BUNDLED_ASSET_URI_PREFIX = "asset://"

data class BackgroundFrameState(
    val currentClip: BackgroundClip,
    val currentClipIndex: Int,
    val currentLocalMs: Long,
    val nextClip: BackgroundClip? = null,
    val nextLocalMs: Long = 0L,
    val transitionProgress: Float = 0f, // 0f = fully currentClip, 1f = fully nextClip
    val activeTransition: BackgroundTransition = BackgroundTransition.NONE,
    val totalDurationMs: Long = 0L,
    val isLooping: Boolean = false,
)

/**
 * Duration-based CapCut-style Background Layer timeline evaluator.
 * Shared identically between LiveStudioCanvas (preview) and ExportRenderer (PNG/MP4 export).
 */
object BackgroundTimelineEvaluator {

    fun assetUri(assetId: String): String = "$BUNDLED_ASSET_URI_PREFIX$assetId"

    fun assetIdFromUri(uri: String): String? =
        if (uri.startsWith(BUNDLED_ASSET_URI_PREFIX)) uri.removePrefix(BUNDLED_ASSET_URI_PREFIX) else null

    /**
     * Resolves the ordered list of active background clips.
     * Falls back seamlessly to legacy single background fields when [MediaSettings.backgroundClips] is empty.
     */
    fun effectiveClips(media: MediaSettings, fallbackDurationMs: Long = 10_000L): List<BackgroundClip> {
        if (media.backgroundHidden) return emptyList()
        if (media.backgroundClips.isNotEmpty()) return media.backgroundClips

        val customUri = media.customBackgroundUri
        return if (!customUri.isNullOrBlank()) {
            val isGif = customUri.lowercase().endsWith(".gif")
            listOf(
                BackgroundClip(
                    id = "legacy_custom_bg",
                    uri = customUri,
                    kind = if (isGif) BackgroundMediaKind.GIF else BackgroundMediaKind.IMAGE,
                    durationMs = fallbackDurationMs.coerceAtLeast(1_000L),
                    muted = true,
                    label = "Background",
                ),
            )
        } else {
            val asset = BundledAsset.entries.find { it.id == media.backgroundAssetId }
            listOf(
                BackgroundClip(
                    id = "legacy_asset_${media.backgroundAssetId}",
                    uri = assetUri(media.backgroundAssetId),
                    kind = BackgroundMediaKind.IMAGE,
                    durationMs = fallbackDurationMs.coerceAtLeast(1_000L),
                    muted = true,
                    label = asset?.label ?: "Wallpaper",
                ),
            )
        }
    }

    fun totalDurationMs(clips: List<BackgroundClip>): Long =
        clips.sumOf { it.durationMs.coerceAtLeast(500L) }

    fun evaluate(
        media: MediaSettings,
        positionMs: Long,
        trackDurationMs: Long = DEFAULT_NIGHT_RADIO_DURATION_MS,
    ): BackgroundFrameState? {
        val clips = effectiveClips(media, fallbackDurationMs = trackDurationMs)
        if (clips.isEmpty()) return null

        val safeDurations = clips.map { it.durationMs.coerceAtLeast(500L) }
        val totalDur = safeDurations.sum().coerceAtLeast(500L)
        val rawPos = positionMs.coerceAtLeast(0L)
        val shouldLoop = media.backgroundLoopEnabled
        val isLooping = shouldLoop && (trackDurationMs > totalDur || rawPos >= totalDur)
        val pos = if (shouldLoop) rawPos % totalDur else rawPos.coerceAtMost(totalDur - 1L)

        var cursor = 0L
        var activeIdx = clips.lastIndex
        var localMs = 0L
        for (i in clips.indices) {
            val dur = safeDurations[i]
            if (pos < cursor + dur || i == clips.lastIndex) {
                activeIdx = i
                localMs = (pos - cursor).coerceIn(0L, dur - 1L)
                break
            }
            cursor += dur
        }

        val currentClip = clips[activeIdx]
        val currentDur = safeDurations[activeIdx]

        // Determine if we are inside a transition seam (either between slideshow clips or looping back to start)
        val hasNext = activeIdx < clips.lastIndex || (shouldLoop && (clips.size > 1 || currentClip.kind == BackgroundMediaKind.VIDEO))
        val transition = media.backgroundLoopTransition
        val maxTrans = (currentDur / 2L).coerceAtLeast(0L)
        val effectiveTransMs = media.backgroundTransitionMs.coerceIn(0L, maxTrans)

        if (hasNext && transition != BackgroundTransition.NONE && effectiveTransMs >= 100L) {
            val remaining = currentDur - localMs
            if (remaining <= effectiveTransMs) {
                val nextIdx = if (activeIdx < clips.lastIndex) activeIdx + 1 else 0
                val nextClip = clips[nextIdx]
                val progress = (1f - remaining.toFloat() / effectiveTransMs.toFloat()).coerceIn(0f, 1f)
                return BackgroundFrameState(
                    currentClip = currentClip,
                    currentClipIndex = activeIdx,
                    currentLocalMs = localMs,
                    nextClip = nextClip,
                    nextLocalMs = ((effectiveTransMs - remaining).coerceAtLeast(0L)),
                    transitionProgress = progress,
                    activeTransition = transition,
                    totalDurationMs = totalDur,
                    isLooping = isLooping,
                )
            }
        }

        return BackgroundFrameState(
            currentClip = currentClip,
            currentClipIndex = activeIdx,
            currentLocalMs = localMs,
            totalDurationMs = totalDur,
            isLooping = isLooping,
        )
    }
}
