package com.example.audio

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.R
import com.example.model.DEFAULT_NIGHT_RADIO_URI
import com.example.model.LyricLine
import com.example.model.LyricWord
import com.example.model.formatTimecode
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiLyricsTranscriber"
private const val MAX_INLINE_AUDIO_BYTES = 18 * 1024 * 1024 // Stay safely below 20MB inline limit
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface LyricsTranscriptionResult {
    data class Success(val lines: List<LyricLine>, val wordCount: Int) : LyricsTranscriptionResult
    data class Error(val message: String) : LyricsTranscriptionResult
}

/**
 * Real multimodal audio-to-lyrics transcriber powered by Firebase AI Logic (`Firebase.ai`).
 * Transcribes actual spoken/sung vocals with line-level and word-level timestamps directly from
 * the track audio — no API key, no Firestore, and no hardcoded placeholder lines.
 */
object AiLyricsTranscriber {

    private val lyricsResponseSchema = Schema.obj(
        properties = mapOf(
            "hasVocals" to Schema.boolean(
                description = "True if the audio contains sung or spoken vocals, false if purely instrumental",
            ),
            "lines" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "startMs" to Schema.integer(
                            description = "Start timestamp of the lyric line in milliseconds from audio start",
                        ),
                        "endMs" to Schema.integer(
                            description = "End timestamp of the lyric line in milliseconds from audio start",
                        ),
                        "text" to Schema.string(
                            description = "Exact transcribed words sung or spoken during this line",
                        ),
                        "words" to Schema.array(
                            items = Schema.obj(
                                properties = mapOf(
                                    "word" to Schema.string(description = "Single sung/spoken word"),
                                    "startMs" to Schema.integer(description = "Word start time in ms"),
                                    "endMs" to Schema.integer(description = "Word end time in ms"),
                                ),
                            ),
                            description = "Optional word-level timestamps for karaoke sync",
                        ),
                    ),
                    optionalProperties = listOf("endMs", "words"),
                ),
                description = "Chronologically ordered transcribed lyric lines",
            ),
        ),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = lyricsResponseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency safe.
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun transcribeAudio(
        context: Context,
        audioUri: String?,
        durationMs: Long,
        timeline: SpectrumTimeline? = null,
    ): LyricsTranscriptionResult {
        val loaded = withContext(Dispatchers.IO) {
            loadAudioBytes(context, audioUri)
        }
        val (audioBytes, mimeType) = loaded.getOrElse { err ->
            return LyricsTranscriptionResult.Error(err.message ?: "Could not read audio track.")
        }

        val durationFormatted = formatTimecode(durationMs.coerceAtLeast(1_000L))
        val prompt = content {
            inlineData(audioBytes, mimeType)
            text(
                "Transcribe the exact sung or spoken lyrics from this audio track ($durationFormatted, ${durationMs}ms total) " +
                    "with accurate millisecond timestamps matching when each line and word is actually sung. " +
                    "Order lines chronologically from 0 to ${durationMs}ms. Do not invent lyrics or section labels like 'Verse' or 'Chorus'. " +
                    "If the audio has no sung or spoken words, set hasVocals to false and return an empty lines array.",
            )
        }

        return try {
            val rawJson = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return LyricsTranscriptionResult.Error("Transcription returned an empty response.")
            }

            val parsed = parseLyricsJson(rawJson, durationMs, timeline)
            if (parsed.isEmpty()) {
                LyricsTranscriptionResult.Error("No clear vocals were detected in this track.")
            } else {
                val wordCount = parsed.sumOf { it.words.size }
                LyricsTranscriptionResult.Success(lines = parsed, wordCount = wordCount)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Audio lyrics transcription timed out after fallback", e)
            LyricsTranscriptionResult.Error("Transcription timed out. Try again or use a shorter clip.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Audio lyrics transcription failed", e)
            LyricsTranscriptionResult.Error(e.localizedMessage ?: "Auto lyrics failed.")
        }
    }

    private fun parseLyricsJson(
        rawJson: String,
        durationMs: Long,
        timeline: SpectrumTimeline?,
    ): List<LyricLine> {
        val root = JSONObject(rawJson)
        val hasVocals = root.optBoolean("hasVocals", true)
        val linesArray = root.optJSONArray("lines") ?: return emptyList()
        if (!hasVocals && linesArray.length() == 0) return emptyList()

        val safeDur = durationMs.coerceAtLeast(1_000L)
        val rawLines = mutableListOf<Pair<LyricLine, Long?>>()

        for (i in 0 until linesArray.length()) {
            val obj = linesArray.optJSONObject(i) ?: continue
            val text = obj.optString("text").trim()
            if (text.isEmpty()) continue

            val startMs = obj.optLong("startMs", 0L).coerceIn(0L, safeDur)
            val endMs = if (obj.has("endMs") && !obj.isNull("endMs")) {
                obj.optLong("endMs", startMs + 2500L).coerceIn(startMs + 200L, safeDur)
            } else null

            val wordsArray = obj.optJSONArray("words")
            val parsedWords = mutableListOf<LyricWord>()
            if (wordsArray != null) {
                for (w in 0 until wordsArray.length()) {
                    val wObj = wordsArray.optJSONObject(w) ?: continue
                    val wText = wObj.optString("word").trim()
                    if (wText.isEmpty()) continue
                    val wStart = wObj.optLong("startMs", startMs).coerceIn(startMs, safeDur)
                    val wEnd = wObj.optLong("endMs", wStart + 180L).coerceIn(wStart + 60L, safeDur)
                    parsedWords.add(LyricWord(text = wText, startMs = wStart, endMs = wEnd))
                }
            }

            rawLines.add(
                LyricLine(
                    timestampMs = startMs,
                    text = text,
                    words = parsedWords,
                ) to endMs,
            )
        }

        val sorted = rawLines.sortedBy { it.first.timestampMs }
        return sorted.mapIndexed { idx, (line, explicitEndMs) ->
            val inferredEnd = explicitEndMs
                ?: sorted.getOrNull(idx + 1)?.first?.timestampMs?.let { nextStart ->
                    (nextStart - 100L).coerceAtLeast(line.timestampMs + 400L)
                }
                ?: minOf(safeDur, line.timestampMs + 4_000L)
            val finalWords = if (line.words.isNotEmpty()) {
                line.words.sortedBy { it.startMs }
            } else {
                WordSyncAligner.alignWordsForLine(line, inferredEnd, timeline)
            }
            line.copy(words = finalWords)
        }
    }

    private fun loadAudioBytes(context: Context, audioUri: String?): Result<Pair<ByteArray, String>> {
        return runCatching {
            val isBundled = audioUri.isNullOrBlank() || audioUri == DEFAULT_NIGHT_RADIO_URI
            if (isBundled) {
                val bytes = context.resources.openRawResource(R.raw.night_radio).use { it.readBytes() }
                if (bytes.size > MAX_INLINE_AUDIO_BYTES) {
                    error("Audio file exceeds 18 MB limit for automatic transcription.")
                }
                bytes to "audio/mpeg"
            } else {
                val parsed = Uri.parse(audioUri)
                val mime = resolveAudioMime(context, parsed)
                val bytes = context.contentResolver.openInputStream(parsed)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_INLINE_AUDIO_BYTES) {
                            error("Audio file exceeds 18 MB limit for automatic transcription. Trim or pick a smaller clip.")
                        }
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                } ?: error("Could not open selected audio file.")
                bytes to mime
            }
        }
    }

    private fun resolveAudioMime(context: Context, uri: Uri): String {
        val reported = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!reported.isNullOrBlank() && reported.startsWith("audio/")) {
            return reported
        }
        val path = uri.toString().lowercase()
        return when {
            path.endsWith(".m4a") || path.endsWith(".mp4") -> "audio/mp4"
            path.endsWith(".wav") -> "audio/wav"
            path.endsWith(".ogg") || path.endsWith(".opus") -> "audio/ogg"
            path.endsWith(".flac") -> "audio/flac"
            path.endsWith(".aac") -> "audio/aac"
            else -> "audio/mpeg"
        }
    }
}
