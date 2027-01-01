package com.example.model

object LrcSrtParser {
    private val lrcRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?](.*)""")
    private val srtTimeRegex = Regex("""(\d{2}):(\d{2}):(\d{2})[,.](\d{3})\s*-->""")

    fun parse(raw: String): List<LyricLine> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()

        return if (trimmed.contains("-->")) {
            parseSrt(trimmed)
        } else if (trimmed.contains(Regex("""\[\d{1,2}:\d{2}"""))) {
            parseLrc(trimmed)
        } else {
            parsePlainLines(trimmed)
        }
    }

    fun parseLrc(raw: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val matches = lrcRegex.findAll(line).toList()
            if (matches.isNotEmpty()) {
                val text = matches.last().groupValues[4].trim()
                if (text.isNotEmpty()) {
                    matches.forEach { m ->
                        val min = m.groupValues[1].toLongOrNull() ?: 0L
                        val sec = m.groupValues[2].toLongOrNull() ?: 0L
                        val fracStr = m.groupValues[3]
                        val ms = when (fracStr.length) {
                            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                            3 -> fracStr.toLongOrNull() ?: 0L
                            else -> 0L
                        }
                        lines.add(LyricLine(timestampMs = min * 60_000L + sec * 1000L + ms, text = text))
                    }
                }
            }
        }
        return lines.sortedBy { it.timestampMs }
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

    fun parsePlainLines(raw: String, stepMs: Long = 4000L): List<LyricLine> {
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapIndexed { idx, text -> LyricLine(timestampMs = idx * stepMs, text = text) }
            .toList()
    }

    fun toLrc(lines: List<LyricLine>): String = lines
        .sortedBy { it.timestampMs }
        .joinToString("\n") { line ->
            val min = line.timestampMs / 60_000L
            val sec = (line.timestampMs % 60_000L) / 1000L
            val centi = (line.timestampMs % 1000L) / 10L
            "[%02d:%02d.%02d]%s".format(min, sec, centi, line.text)
        }
}
