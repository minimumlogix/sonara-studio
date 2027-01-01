package com.example.audio

import com.example.model.LyricLine
import com.example.model.LyricWord
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class WhisperModelInfo(
    val fileName: String,
    val sizeBytes: Long,
    val modelTier: String,
    val isValidGgmlHeader: Boolean,
    val statusNote: String,
)

/**
 * Offline Word-Level Lyric Alignment & Open-Source Whisper Bridge.
 *
 * 1. Computes accurate syllable-weighted + vocal-band (mid/high formant energy) word timings
 *    entirely on-device from the pre-analyzed [SpectrumTimeline] so karaoke tracking hugs vocals.
 * 2. Validates user-supplied open-source Whisper GGML `.bin` model files (magic header + tier)
 *    without fabricating fake transcripts.
 */
object WordSyncAligner {

    /**
     * Generates accurate word-level timestamps for a single [LyricLine].
     * Uses real vocal-band energy weighting from [timeline] when available, otherwise falls back
     * to vowel/syllable-weighted timing with natural punctuation pauses.
     */
    fun alignWordsForLine(
        line: LyricLine,
        lineEndMs: Long,
        timeline: SpectrumTimeline? = null,
    ): List<LyricWord> {
        val rawWords = line.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (rawWords.isEmpty()) return emptyList()

        val startMs = line.timestampMs.coerceAtLeast(0L)
        val safeEndMs = lineEndMs.coerceAtLeast(startMs + (rawWords.size * 140L))
        val totalSpan = (safeEndMs - startMs).coerceAtLeast(200L)

        // Reserve tiny breath gap at the end of a line so karaoke finishes crisp before line switches
        val usableSpan = (totalSpan * 0.92f).toLong().coerceAtLeast(rawWords.size * 90L)

        // Syllable + punctuation weight for natural vocal cadence
        val weights = rawWords.map { word ->
            val syllables = estimateSyllables(word)
            val pauseBonus = when {
                word.endsWith('.') || word.endsWith('?') || word.endsWith('!') -> 0.55f
                word.endsWith(',') || word.endsWith(';') || word.endsWith('—') -> 0.32f
                else -> 0f
            }
            (syllables.toFloat() * 0.72f + (word.length.coerceAtLeast(2) * 0.08f) + pauseBonus)
                .coerceAtLeast(0.45f)
        }

        // Optional vocal-band energy refinement using real audio mid+high energy frames
        val energyBiased = if (timeline != null && timeline.frameCount > 4) {
            val fps = timeline.fps
            val fStart = ((startMs / 1000f) * fps).toInt().coerceIn(0, timeline.frameCount - 1)
            val fEnd = (((startMs + usableSpan) / 1000f) * fps).toInt().coerceIn(fStart, timeline.frameCount - 1)
            val framesPerWord = max(1, (fEnd - fStart + 1) / rawWords.size)
            weights.mapIndexed { idx, w ->
                val a = (fStart + idx * framesPerWord).coerceIn(0, timeline.frameCount - 1)
                val b = (a + framesPerWord).coerceIn(a + 1, timeline.frameCount)
                var vocalSum = 0f
                for (f in a until b) {
                    vocalSum += timeline.mid[f] * 0.75f + timeline.high[f] * 0.25f
                }
                val avgVocal = vocalSum / (b - a).coerceAtLeast(1)
                // Boost sustained loud vocal words slightly; keep quiet/breath words slightly shorter
                w * (0.82f + avgVocal.coerceIn(0f, 1f) * 0.36f)
            }
        } else {
            weights
        }

        val weightSum = energyBiased.sum().coerceAtLeast(1f)
        var cursorMs = startMs
        return rawWords.mapIndexed { idx, word ->
            val rawDur = ((energyBiased[idx] / weightSum) * usableSpan).toLong().coerceAtLeast(80L)
            val end = if (idx == rawWords.lastIndex) {
                (startMs + usableSpan).coerceAtLeast(cursorMs + 80L)
            } else {
                (cursorMs + rawDur).coerceAtMost(startMs + usableSpan)
            }
            val lyricWord = LyricWord(text = word, startMs = cursorMs, endMs = end.coerceAtLeast(cursorMs + 80L))
            cursorMs = end
            lyricWord
        }
    }

    /**
     * Aligns ALL lines to real vocal-band phrase onsets (when [retimeLines] is true)
     * and computes word-level timestamps for every line.
     */
    fun alignAllLines(
        lines: List<LyricLine>,
        durationMs: Long,
        timeline: SpectrumTimeline?,
        retimeLines: Boolean = true,
    ): List<LyricLine> {
        if (lines.isEmpty()) return emptyList()
        val safeDur = durationMs.coerceAtLeast(4_000L)

        val positioned = if (retimeLines) {
            val onsets = timeline?.detectPhraseOnsets(lines.size)
                ?.takeIf { it.size == lines.size }
            lines.mapIndexed { idx, line ->
                val ts = onsets?.get(idx) ?: run {
                    val startPad = (safeDur * 0.04f).toLong()
                    val endPad = (safeDur * 0.94f).toLong().coerceAtLeast(startPad + 1000L)
                    val step = (endPad - startPad) / lines.size.coerceAtLeast(1)
                    startPad + idx * step
                }
                line.copy(timestampMs = ts.coerceIn(0L, safeDur))
            }.sortedBy { it.timestampMs }
        } else {
            lines.sortedBy { it.timestampMs }
        }

        return positioned.mapIndexed { idx, line ->
            val nextStart = positioned.getOrNull(idx + 1)?.timestampMs ?: safeDur
            // Cap a single line's karaoke sweep to reasonable vocal phrasing (<= 7.5s) unless it's short
            val maxLineDur = min(nextStart - line.timestampMs, 7_500L).coerceAtLeast(450L)
            val lineEnd = (line.timestampMs + maxLineDur).coerceAtMost(safeDur)
            val words = alignWordsForLine(line, lineEnd, timeline)
            line.copy(words = words)
        }
    }

    /**
     * Inspects the currently active word and its intra-word progress [0f..1f] for karaoke sweep.
     */
    fun resolveWordSweep(
        line: LyricLine,
        lineEndMs: Long,
        positionMs: Long,
    ): Pair<List<LyricWord>, Int> {
        val words = if (line.words.isNotEmpty()) {
            line.words
        } else {
            alignWordsForLine(line, lineEndMs, timeline = null)
        }
        val activeWordIdx = words.indexOfLast { positionMs >= it.startMs }
        return words to activeWordIdx
    }

    /** Smoothly snaps a timestamp to the nearest beat marker when close. */
    fun snapToNearestVocalOrBeat(timeMs: Long, beats: List<Long>, toleranceMs: Long = 110L): Long {
        val nearest = beats.minByOrNull { abs(it - timeMs) } ?: return timeMs
        return if (abs(nearest - timeMs) <= toleranceMs) nearest else timeMs
    }

    /**
     * Reads the first 4 bytes of a user-selected open-source Whisper GGML `.bin` model
     * to verify it's a real GGML/GGUF file and detect its tier by byte size.
     */
    fun inspectWhisperModelHeader(fileName: String, sizeBytes: Long, firstBytes: ByteArray): WhisperModelInfo {
        val isGgml = firstBytes.size >= 4 &&
            firstBytes[0] == 0x6C.toByte() && firstBytes[1] == 0x6D.toByte() &&
            firstBytes[2] == 0x67.toByte() && firstBytes[3] == 0x67.toByte() // "lmgg" LE ("ggml")
        val isGguf = firstBytes.size >= 4 &&
            firstBytes[0] == 'G'.code.toByte() && firstBytes[1] == 'G'.code.toByte() &&
            firstBytes[2] == 'U'.code.toByte() && firstBytes[3] == 'F'.code.toByte()
        val mb = sizeBytes / (1024L * 1024L)
        val tier = when {
            mb in 30..100 -> "tiny (Q5/F16)"
            mb in 101..220 -> "base"
            mb in 221..600 -> "small"
            mb in 601..1700 -> "medium"
            mb > 1700 -> "large"
            else -> "custom (${mb} MB)"
        }
        val valid = isGgml || isGguf
        val note = if (valid) {
            "Verified Whisper $tier model (${mb} MB). Native libwhisper.so runtime isn't bundled in this APK yet — import Whisper .json output for instant word-level lyrics or run Vocal-Band Align offline."
        } else {
            "File selected (${mb} MB), but header is not GGML/GGUF. Pick a whisper.cpp .bin model or import Whisper .json transcripts."
        }
        return WhisperModelInfo(
            fileName = fileName,
            sizeBytes = sizeBytes,
            modelTier = tier,
            isValidGgmlHeader = valid,
            statusNote = note,
        )
    }

    private fun estimateSyllables(rawWord: String): Int {
        val w = rawWord.lowercase().replace(Regex("[^a-z]"), "")
        if (w.length <= 2) return 1
        var count = 0
        var prevVowel = false
        val vowels = "aeiouy"
        for (c in w) {
            val isV = c in vowels
            if (isV && !prevVowel) count++
            prevVowel = isV
        }
        if (w.endsWith("e") && count > 1 && !w.endsWith("le")) count--
        return count.coerceAtLeast(1)
    }
}
