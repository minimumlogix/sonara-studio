package com.example.model

import org.json.JSONArray
import org.json.JSONObject

object LrcSrtParser {
    private val lrcRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?](.*)""")
    private val wordTagRegex = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>([^<]+)""")
    private val srtTimeRegex = Regex("""(\d{2}):(\d{2}):(\d{2})[,.](\d{3})\s*-->""")
    private val vttTimeRegex = Regex("""(?:(\d{2}):)?(\d{2}):(\d{2})\.(\d{3})\s*-->""")

    fun parse(raw: String): List<LyricLine> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()

        return when {
            trimmed.startsWith("{") -> parseWhisperJson(trimmed)
            trimmed.contains("-->") && trimmed.startsWith("WEBVTT", ignoreCase = true) -> parseVtt(trimmed)
            trimmed.contains("-->") -> parseSrt(trimmed)
            trimmed.contains(Regex("""\[\d{1,2}:\d{2}""")) -> parseLrc(trimmed)
            else -> parsePlainLines(trimmed)
        }
    }

    /**
     * Parses standard LRC AND Enhanced Word-Level LRC:
     * `[00:12.34]<00:12.34>Eyes <00:12.70>up, <00:13.05>been <00:13.40>up`
     */
    fun parseLrc(raw: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val matches = lrcRegex.findAll(line).toList()
            if (matches.isNotEmpty()) {
                val payload = matches.last().groupValues[4].trim()
                if (payload.isNotEmpty()) {
                    val wordMatches = wordTagRegex.findAll(payload).toList()
                    val parsedWords = if (wordMatches.isNotEmpty()) {
                        wordMatches.mapIndexed { idx, wm ->
                            val start = tagToMs(wm.groupValues[1], wm.groupValues[2], wm.groupValues[3])
                            val nextStart = wordMatches.getOrNull(idx + 1)?.let {
                                tagToMs(it.groupValues[1], it.groupValues[2], it.groupValues[3])
                            } ?: (start + 450L)
                            LyricWord(
                                text = wm.groupValues[4].trim(),
                                startMs = start,
                                endMs = nextStart.coerceAtLeast(start + 120L),
                            )
                        }.filter { it.text.isNotEmpty() }
                    } else emptyList()

                    val cleanText = if (parsedWords.isNotEmpty()) {
                        parsedWords.joinToString(" ") { it.text }
                    } else payload

                    matches.forEach { m ->
                        val ts = tagToMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                        lines.add(LyricLine(timestampMs = ts, text = cleanText, words = parsedWords))
                    }
                }
            }
        }
        return lines.sortedBy { it.timestampMs }
    }

    /**
     * Parses open-source Whisper JSON output from `whisper.cpp --output-json-full`,
     * `openai-whisper`, `faster-whisper`, or `whisperx` (both segment and word-level timestamps).
     */
    fun parseWhisperJson(raw: String): List<LyricLine> = runCatching {
        val root = JSONObject(raw)
        val result = mutableListOf<LyricLine>()

        // Support both `segments` (openai-whisper / faster-whisper / whisperx)
        // and `transcription` (whisper.cpp --output-json)
        val segments: JSONArray? = root.optJSONArray("segments")
            ?: root.optJSONArray("transcription")

        if (segments != null) {
            for (i in 0 until segments.length()) {
                val seg = segments.optJSONObject(i) ?: continue
                val text = seg.optString("text", "").trim()
                if (text.isEmpty()) continue

                val segStartMs = when {
                    seg.has("offsets") -> seg.optJSONObject("offsets")?.optLong("from", 0L) ?: 0L
                    seg.has("start") -> (seg.optDouble("start", 0.0) * 1000.0).toLong()
                    else -> 0L
                }.coerceAtLeast(0L)

                val segEndMs = when {
                    seg.has("offsets") -> seg.optJSONObject("offsets")?.optLong("to", segStartMs + 2500L) ?: (segStartMs + 2500L)
                    seg.has("end") -> (seg.optDouble("end", segStartMs / 1000.0 + 2.5) * 1000.0).toLong()
                    else -> segStartMs + 2500L
                }.coerceAtLeast(segStartMs + 250L)

                val wordsArr = seg.optJSONArray("words") ?: seg.optJSONArray("tokens")
                val words = mutableListOf<LyricWord>()
                if (wordsArr != null) {
                    for (j in 0 until wordsArr.length()) {
                        val wObj = wordsArr.optJSONObject(j) ?: continue
                        val rawWord = (wObj.optString("word", "").ifEmpty { wObj.optString("text", "") }).trim()
                        if (rawWord.isEmpty() || (rawWord.startsWith("[_") && rawWord.endsWith("]"))) continue
                        val wStart = when {
                            wObj.has("offsets") -> wObj.optJSONObject("offsets")?.optLong("from", segStartMs) ?: segStartMs
                            wObj.has("start") -> (wObj.optDouble("start", segStartMs / 1000.0) * 1000.0).toLong()
                            else -> segStartMs
                        }.coerceAtLeast(0L)
                        val wEnd = when {
                            wObj.has("offsets") -> wObj.optJSONObject("offsets")?.optLong("to", wStart + 280L) ?: (wStart + 280L)
                            wObj.has("end") -> (wObj.optDouble("end", wStart / 1000.0 + 0.28) * 1000.0).toLong()
                            else -> wStart + 280L
                        }.coerceAtLeast(wStart + 80L)
                        words.add(LyricWord(text = rawWord, startMs = wStart, endMs = wEnd))
                    }
                }

                // Merge whisper.cpp sub-word tokens (no leading space) if needed
                val normalizedWords = if (words.isEmpty()) emptyList() else mergeWordsIfFragmented(words, segEndMs)
                result.add(
                    LyricLine(
                        timestampMs = segStartMs,
                        text = text,
                        words = normalizedWords,
                    ),
                )
            }
        }
        result.sortedBy { it.timestampMs }
    }.getOrDefault(emptyList())

    private fun mergeWordsIfFragmented(words: List<LyricWord>, fallbackEndMs: Long): List<LyricWord> {
        // Ensure monotonic, non-overlapping timestamps
        val sorted = words.sortedBy { it.startMs }
        return sorted.mapIndexed { idx, w ->
            val nextStart = sorted.getOrNull(idx + 1)?.startMs ?: maxOf(w.endMs, fallbackEndMs)
            val end = w.endMs.coerceIn(w.startMs + 80L, maxOf(w.startMs + 80L, nextStart))
            w.copy(endMs = end)
        }
    }

    fun parseSrt(raw: String): List<LyricLine> {
        val blocks = raw.split(Regex("""\r?\n\r?\n"""))
        val result = mutableListOf<LyricLine>()
        for (block in blocks) {
            val blockLines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (blockLines.size < 2) continue
            val timeLineIdx = blockLines.indexOfFirst { it.contains("-->") }
            if (timeLineIdx == -1 || timeLineIdx + 1 >= blockLines.size) continue
            val match = srtTimeRegex.find(blockLines[timeLineIdx]) ?: continue
            val h = match.groupValues[1].toLongOrNull() ?: 0L
            val m = match.groupValues[2].toLongOrNull() ?: 0L
            val s = match.groupValues[3].toLongOrNull() ?: 0L
            val ms = match.groupValues[4].toLongOrNull() ?: 0L
            val totalMs = h * 3_600_000L + m * 60_000L + s * 1000L + ms
            val text = blockLines.drop(timeLineIdx + 1).joinToString(" ")
            result.add(LyricLine(timestampMs = totalMs, text = text))
        }
        return result.sortedBy { it.timestampMs }
    }

    fun parseVtt(raw: String): List<LyricLine> {
        val blocks = raw.split(Regex("""\r?\n\r?\n"""))
        val result = mutableListOf<LyricLine>()
        for (block in blocks) {
            val blockLines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val timeLineIdx = blockLines.indexOfFirst { it.contains("-->") }
            if (timeLineIdx == -1 || timeLineIdx + 1 >= blockLines.size) continue
            val match = vttTimeRegex.find(blockLines[timeLineIdx]) ?: continue
            val h = match.groupValues[1].toLongOrNull() ?: 0L
            val m = match.groupValues[2].toLongOrNull() ?: 0L
            val s = match.groupValues[3].toLongOrNull() ?: 0L
            val ms = match.groupValues[4].toLongOrNull() ?: 0L
            val totalMs = h * 3_600_000L + m * 60_000L + s * 1000L + ms
            val text = blockLines.drop(timeLineIdx + 1).joinToString(" ").replace(Regex("<[^>]+>"), "")
            if (text.isNotBlank()) result.add(LyricLine(timestampMs = totalMs, text = text.trim()))
        }
        return result.sortedBy { it.timestampMs }
    }

    fun parsePlainLines(raw: String, stepMs: Long = 4000L): List<LyricLine> {
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapIndexed { idx, text -> LyricLine(timestampMs = idx * stepMs, text = text) }
            .toList()
    }

    fun toLrc(lines: List<LyricLine>, enhancedWords: Boolean = false): String = lines
        .sortedBy { it.timestampMs }
        .joinToString("\n") { line ->
            val header = "[${formatLrcStamp(line.timestampMs)}]"
            if (enhancedWords && line.words.isNotEmpty()) {
                val body = line.words.joinToString(" ") { w -> "<${formatLrcStamp(w.startMs)}>${w.text}" }
                "$header$body"
            } else {
                "$header${line.text}"
            }
        }

    private fun tagToMs(minStr: String, secStr: String, fracStr: String): Long {
        val min = minStr.toLongOrNull() ?: 0L
        val sec = secStr.toLongOrNull() ?: 0L
        val ms = when (fracStr.length) {
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            3 -> fracStr.toLongOrNull() ?: 0L
            else -> 0L
        }
        return min * 60_000L + sec * 1000L + ms
    }

    private fun formatLrcStamp(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val min = clamped / 60_000L
        val sec = (clamped % 60_000L) / 1000L
        val centi = (clamped % 1000L) / 10L
        return "%02d:%02d.%02d".format(min, sec, centi)
    }
}
