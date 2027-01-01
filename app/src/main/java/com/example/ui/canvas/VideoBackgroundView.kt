package com.example.ui.canvas

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.abs

/**
 * Lightweight muted-by-default TextureView + MediaPlayer video background surface.
 * Applies CENTER_CROP matrix scaling so any video aspect ratio cleanly fills 16:9, 9:16, or 1:1.
 */
@Composable
fun VideoBackgroundView(
    uriString: String,
    targetLocalMs: Long,
    muted: Boolean,
    volume: Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var player by remember(uriString) { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(uriString) { mutableStateOf(false) }
    var videoWidth by remember(uriString) { mutableIntStateOf(0) }
    var videoHeight by remember(uriString) { mutableIntStateOf(0) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

    fun applyCenterCrop(tv: TextureView, vw: Int, vh: Int) {
        if (vw <= 0 || vh <= 0 || tv.width <= 0 || tv.height <= 0) return
        val viewW = tv.width.toFloat()
        val viewH = tv.height.toFloat()
        val scaleX = viewW / vw.toFloat()
        val scaleY = viewH / vh.toFloat()
        val scale = maxOf(scaleX, scaleY)
        val scaledW = vw * scale
        val scaledH = vh * scale
        val dx = (viewW - scaledW) / 2f
        val dy = (viewH - scaledH) / 2f
        val matrix = Matrix().apply {
            setScale(scaledW / viewW, scaledH / viewH)
            postTranslate(dx, dy)
        }
        tv.setTransform(matrix)
    }

    // Update mute / volume live without recreating player
    LaunchedEffect(player, isPrepared, muted, volume) {
        val mp = player ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        val v = if (muted) 0f else volume.coerceIn(0f, 1f)
        runCatching { mp.setVolume(v, v) }
    }

    // Play/pause & drift correction against background timeline position
    LaunchedEffect(player, isPrepared, isPlaying, targetLocalMs) {
        val mp = player ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        runCatching {
            val dur = mp.duration.takeIf { it > 0 } ?: 1
            val safeTarget = (targetLocalMs % dur).toInt().coerceAtLeast(0)
            val drift = abs(mp.currentPosition - safeTarget)
            if (isPlaying) {
                if (!mp.isPlaying) {
                    mp.seekTo(safeTarget)
                    mp.start()
                } else if (drift > 650) {
                    mp.seekTo(safeTarget)
                }
            } else {
                if (mp.isPlaying) mp.pause()
                if (drift > 140) {
                    mp.seekTo(safeTarget)
                }
            }
        }
    }

    DisposableEffect(uriString) {
        onDispose {
            runCatching {
                player?.stop()
                player?.release()
            }
            player = null
            isPrepared = false
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                textureViewRef = this
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        val mp = MediaPlayer()
                        runCatching {
                            mp.setSurface(Surface(surface))
                            mp.setDataSource(ctx, Uri.parse(uriString))
                            mp.isLooping = true
                            val initVol = if (muted) 0f else volume.coerceIn(0f, 1f)
                            mp.setVolume(initVol, initVol)
                            mp.setOnVideoSizeChangedListener { _, vw, vh ->
                                videoWidth = vw
                                videoHeight = vh
                                applyCenterCrop(this@apply, vw, vh)
                            }
                            mp.setOnPreparedListener { prepared ->
                                isPrepared = true
                                videoWidth = prepared.videoWidth
                                videoHeight = prepared.videoHeight
                                applyCenterCrop(this@apply, prepared.videoWidth, prepared.videoHeight)
                                val dur = prepared.duration.takeIf { it > 0 } ?: 1
                                prepared.seekTo((targetLocalMs % dur).toInt().coerceAtLeast(0))
                                if (isPlaying) prepared.start()
                            }
                            mp.prepareAsync()
                            player = mp
                        }.onFailure {
                            runCatching { mp.release() }
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                        applyCenterCrop(this@apply, videoWidth, videoHeight)
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        runCatching {
                            player?.stop()
                            player?.release()
                        }
                        player = null
                        isPrepared = false
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        },
        update = { tv ->
            textureViewRef = tv
            if (videoWidth > 0 && videoHeight > 0) {
                applyCenterCrop(tv, videoWidth, videoHeight)
            }
        },
    )
}
