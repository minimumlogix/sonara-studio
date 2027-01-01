package com.example.data

import android.content.Context
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class GifStickerResult(
    val id: String,
    val title: String,
    val previewUrl: String,
    val gifUrl: String,
    val width: Int,
    val height: Int,
)

sealed interface GifSearchState {
    data object Idle : GifSearchState
    data object Loading : GifSearchState
    data object MissingApiKey : GifSearchState
    data class Success(val items: List<GifStickerResult>, val query: String) : GifSearchState
    data class Error(val message: String) : GifSearchState
}

/**
 * Lightweight client for GIPHY public GIF endpoints using HttpURLConnection + org.json.
 * Zero third-party networking bloat; reads GIPHY_API_KEY securely from BuildConfig.
 * Downloads selected GIFs into cacheDir/stickers so both live preview and MP4 export stay fast and reliable.
 */
object GifLibraryClient {

    private const val BASE_URL = "https://api.giphy.com/v1/gifs"
    private const val TIMEOUT_MS = 10_000

    fun apiKey(): String {
        val raw = runCatching { BuildConfig.GIPHY_API_KEY }.getOrDefault("").trim()
        if (raw.isEmpty() || raw.equals("YOUR_GIPHY_API_KEY", ignoreCase = true) || raw.equals("MY_GIPHY_API_KEY", ignoreCase = true)) {
            return ""
        }
        return raw
    }

    fun hasConfiguredApiKey(): Boolean = apiKey().isNotEmpty()

    suspend fun fetchTrending(limit: Int = 24): GifSearchState = withContext(Dispatchers.IO) {
        val key = apiKey()
        if (key.isEmpty()) return@withContext GifSearchState.MissingApiKey
        val endpoint = "$BASE_URL/trending?api_key=${encode(key)}&limit=$limit&rating=g"
        executeSearch(endpoint, query = "")
    }

    suspend fun search(query: String, limit: Int = 24): GifSearchState = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext fetchTrending(limit)
        val key = apiKey()
        if (key.isEmpty()) return@withContext GifSearchState.MissingApiKey
        val endpoint = "$BASE_URL/search?api_key=${encode(key)}&q=${encode(clean)}&limit=$limit&rating=g&lang=en"
        executeSearch(endpoint, query = clean)
    }

    private fun executeSearch(endpoint: String, query: String): GifSearchState {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = when (code) {
                    401, 403 -> "Invalid GIPHY API key. Check GIPHY_API_KEY in AI Studio Secrets."
                    429 -> "GIPHY rate limit reached. Try again in a moment."
                    else -> "GIF search failed (HTTP $code)."
                }
                return GifSearchState.Error(msg)
            }
            val items = parseGiphyResponse(body)
            GifSearchState.Success(items = items, query = query)
        } catch (e: Exception) {
            GifSearchState.Error(e.localizedMessage?.take(96) ?: "Network unavailable. Try emoji or local GIF import.")
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseGiphyResponse(json: String): List<GifStickerResult> {
        val root = JSONObject(json)
        val data = root.optJSONArray("data") ?: return emptyList()
        val list = ArrayList<GifStickerResult>(data.length())
        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            val title = obj.optString("title").ifBlank { "GIF Sticker" }
            val images = obj.optJSONObject("images") ?: continue
            val preview = images.optJSONObject("fixed_width_small_still")
                ?: images.optJSONObject("fixed_width_still")
                ?: images.optJSONObject("fixed_width_small")
                ?: images.optJSONObject("downsized")
                ?: continue
            val full = images.optJSONObject("fixed_width")
                ?: images.optJSONObject("downsized")
                ?: images.optJSONObject("original")
                ?: preview
            val previewUrl = preview.optString("url")
            val gifUrl = full.optString("url")
            if (id.isNotEmpty() && gifUrl.isNotEmpty()) {
                list.add(
                    GifStickerResult(
                        id = id,
                        title = title,
                        previewUrl = previewUrl.ifEmpty { gifUrl },
                        gifUrl = gifUrl,
                        width = full.optInt("width", 200).coerceAtLeast(1),
                        height = full.optInt("height", 200).coerceAtLeast(1),
                    ),
                )
            }
        }
        return list
    }

    /** Downloads a remote GIF into app cacheDir/stickers and returns its local file:// URI string. */
    suspend fun cacheGifLocally(context: Context, urlString: String): String? = withContext(Dispatchers.IO) {
        val cacheFolder = File(context.filesDir, "stickers").apply { mkdirs() }
        val fileName = "${sha1Short(urlString)}.gif"
        val dest = File(cacheFolder, fileName)
        if (dest.exists() && dest.length() > 128L) {
            return@withContext Uri.fromFile(dest).toString()
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = 15_000
                instanceFollowRedirects = true
            }
            if (conn.responseCode !in 200..299) return@withContext null
            val tmp = File(cacheFolder, "$fileName.tmp")
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (tmp.length() > 0L) {
                if (dest.exists()) dest.delete()
                tmp.renameTo(dest)
                Uri.fromFile(dest).toString()
            } else {
                tmp.delete()
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Copies a picked local GIF/image URI into app filesDir/stickers so persistent reopen and export never lose URI grants. */
    suspend fun copyLocalSticker(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val ext = when {
                mime.contains("gif", ignoreCase = true) -> "gif"
                mime.contains("png", ignoreCase = true) -> "png"
                mime.contains("webp", ignoreCase = true) -> "webp"
                else -> "jpg"
            }
            val folder = File(context.filesDir, "stickers").apply { mkdirs() }
            val dest = File(folder, "local_${System.currentTimeMillis()}_${sha1Short(uri.toString())}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null
            if (dest.length() > 0L) Uri.fromFile(dest).toString() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
