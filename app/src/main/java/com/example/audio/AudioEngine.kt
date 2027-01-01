package com.example.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import com.example.R
import com.example.model.AudioSettings
import com.example.model.DEFAULT_NIGHT_RADIO_DURATION_MS
import com.example.model.DEFAULT_NIGHT_RADIO_URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

data class ExtractedAudioMetadata(
    val title: String?,
    val artist: String?,
    val durationMs: Long,
    val coverFilePath: String?,
)

/**
 * Offline Audio Engine supporting:
 * 1. Real-time streaming PCM decode -> shared AudioDspProcessor -> AudioTrack
 *    (live 10-band EQ, Fade In/Out curves, ambient texture beds, LUFS normalization, A/B bypass, speed/pitch).
 * 2. Automatic MediaPlayer fallback for unsupported codecs.
 * 3. Synthesized lo-fi ambient preview track with live DSP when no audio URI is loaded.
 * 4. Offline ID3 metadata + album artwork extraction via MediaMetadataRetriever.
 */
class AudioEngine(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val fftAnalyzer = FftAnalyzer()
    private val dspProcessor = AudioDspProcessor(sampleRate = 44_100, channels = 2)

    private var mediaPlayer: MediaPlayer? = null
    private var synthTrack: AudioTrack? = null
    private var dspTrack: AudioTrack? = null
    private var playbackJob: Job? = null
    private var analyzeJob: Job? = null
    private var currentUriString: String? = null
    private var usingRealFile = false
    private var currentAudioSettings = AudioSettings()
    private var dspBypass = false

    @Volatile
    private var pendingSeekMs: Long = -1L

    @Volatile
    private var currentSpeed: Float = 1.0f

    @Volatile
    private var currentPitchSemitones: Int = 0

    @Volatile
    private var currentLoopEnabled: Boolean = true

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(DEFAULT_NIGHT_RADIO_DURATION_MS)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _fft = MutableStateFlow(FftSnapshot())
    val fft: StateFlow<FftSnapshot> = _fft.asStateFlow()

    private val _spectrumTimeline = MutableStateFlow<SpectrumTimeline?>(null)
    val spectrumTimeline: StateFlow<SpectrumTimeline?> = _spectrumTimeline.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _isDspActive = MutableStateFlow(false)
    val isDspActive: StateFlow<Boolean> = _isDspActive.asStateFlow()

    private val liveBinsBuf = FloatArray(64)
    private val liveWaveBuf = FloatArray(64)

    @Volatile
    private var isScrubbing = false

    @Volatile
    private var lastSeekTargetMs = -1L

    @Volatile
    private var lastSeekWallMs = 0L

    private val synthSampleRate = 22050

    fun setScrubbing(scrubbing: Boolean) {
        isScrubbing = scrubbing
    }

    fun updateAudioDsp(audio: AudioSettings, bypass: Boolean = dspBypass) {
        currentAudioSettings = audio
        dspBypass = bypass
        currentSpeed = audio.speed.coerceIn(0.25f, 4.0f)
        currentPitchSemitones = audio.pitchSemitones.coerceIn(-12, 12)
        dspProcessor.updateFromAudioSettings(
            audio = audio,
            durationMsOverride = _durationMs.value,
            bypass = bypass,
        )
        _isDspActive.value = !bypass && AudioDspProcessor.hasActiveDsp(audio)
        applyPlaybackParams(currentSpeed, currentPitchSemitones)
    }

    fun loadAudioUri(uriString: String?, durationFallbackMs: Long = DEFAULT_NIGHT_RADIO_DURATION_MS) {
        if (uriString == currentUriString && (usingRealFile || mediaPlayer != null)) return
        stop()
        currentUriString = uriString
        _spectrumTimeline.value = null
        analyzeJob?.cancel()
        if (uriString.isNullOrBlank()) {
            usingRealFile = false
            _durationMs.value = durationFallbackMs
            _positionMs.value = 0L
            return
        }

        // Probe duration & availability offline
        val probedDuration = probeDurationMs(uriString)
        if (probedDuration != null) {
            usingRealFile = true
            _durationMs.value = probedDuration.coerceAtLeast(1000L)
            _positionMs.value = 0L
        } else {
            usingRealFile = false
            _durationMs.value = durationFallbackMs
            _positionMs.value = 0L
        }
        dspProcessor.updateFromAudioSettings(
            audio = currentAudioSettings,
            durationMsOverride = _durationMs.value,
            bypass = dspBypass,
        )

        // Decode real PCM spectrogram offline for frame-accurate Sub/Bass/Mid/High reactivity!
        analyzeJob = scope.launch {
            _isAnalyzing.value = true
            try {
                val analyzed = AudioSpectrumCache.getOrAnalyze(context, uriString, _durationMs.value)
                if (currentUriString == uriString && analyzed != null) {
                    _spectrumTimeline.value = analyzed
                    previewScrubFft(_positionMs.value)
                }
            } finally {
                if (currentUriString == uriString) _isAnalyzing.value = false
            }
        }
    }

    private fun probeDurationMs(uriString: String): Long? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            if (uriString == DEFAULT_NIGHT_RADIO_URI) {
                val afd = context.resources.openRawResourceFd(R.raw.night_radio)
                try {
                    retriever.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                } finally {
                    afd.close()
                }
            } else {
                retriever.setDataSource(context, Uri.parse(uriString))
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    fun applyPlaybackParams(speed: Float, pitchSemitones: Int) {
        currentSpeed = speed.coerceIn(0.25f, 4.0f)
        currentPitchSemitones = pitchSemitones.coerceIn(-12, 12)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pitchFactor = 2.0.pow(currentPitchSemitones / 12.0).toFloat().coerceIn(0.5f, 2.0f)
            val params = PlaybackParams().setSpeed(currentSpeed).setPitch(pitchFactor)
            runCatching { mediaPlayer?.playbackParams = params }
            runCatching { dspTrack?.playbackParams = params }
            runCatching { synthTrack?.playbackParams = params }
        }
    }

    fun setLooping(loop: Boolean) {
        currentLoopEnabled = loop
        runCatching { mediaPlayer?.isLooping = loop }
    }

    fun play(loop: Boolean = true, ambientNoiseMix: Float = 0.0f) {
        if (_isPlaying.value) return
        currentLoopEnabled = loop
        if (ambientNoiseMix > 0f && currentAudioSettings.ambientNoiseMix <= 0f) {
            currentAudioSettings = currentAudioSettings.copy(ambientNoiseMix = ambientNoiseMix)
            dspProcessor.updateFromAudioSettings(currentAudioSettings, _durationMs.value, dspBypass)
        }
        _isPlaying.value = true
        playbackJob?.cancel()

        val uriStr = currentUriString
        if (usingRealFile && !uriStr.isNullOrBlank()) {
            playbackJob = scope.launch {
                val streamedOk = runCatching {
                    streamRealAudioWithDsp(uriStr)
                }.getOrDefault(false)
                if (!streamedOk && isActive && _isPlaying.value) {
                    runMediaPlayerFallback(uriStr)
                }
            }
        } else {
            playbackJob = scope.launch {
                runSynthLoopWithDsp()
            }
        }
    }

    private suspend fun streamRealAudioWithDsp(uriString: String): Boolean {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var audioTrack: AudioTrack? = null
        try {
            if (uriString == DEFAULT_NIGHT_RADIO_URI) {
                val afd = context.resources.openRawResourceFd(R.raw.night_radio)
                try {
                    extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                } finally {
                    afd.close()
                }
            } else {
                extractor.setDataSource(context, Uri.parse(uriString), null)
            }

            var audioTrackIdx = -1
            var inFormat: MediaFormat? = null
            var inMime: String? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    inFormat = fmt
                    inMime = mime
                    break
                }
            }
            if (audioTrackIdx < 0 || inFormat == null || inMime == null) return false

            extractor.selectTrack(audioTrackIdx)
            var sampleRate = if (inFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8_000, 48_000)
            } else 44_100
            var channels = if (inFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 2
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            decoder = MediaCodec.createDecoderByType(inMime).apply {
                configure(inFormat, null, null, 0)
                start()
            }

            fun createTrack(sr: Int, ch: Int): AudioTrack {
                val mask = if (ch == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
                val minBuf = AudioTrack.getMinBufferSize(sr, mask, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
                return AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(mask)
                            .build(),
                    )
                    .setBufferSizeInBytes(minBuf * 3)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                    .also { tr ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            val pitchFactor = 2.0.pow(currentPitchSemitones / 12.0).toFloat().coerceIn(0.5f, 2.0f)
                            runCatching {
                                tr.playbackParams = PlaybackParams()
                                    .setSpeed(currentSpeed)
                                    .setPitch(pitchFactor)
                            }
                        }
                        tr.play()
                    }
            }

            val startSeekMs = _positionMs.value.coerceIn(0L, _durationMs.value.coerceAtLeast(1000L))
            if (startSeekMs > 0L) {
                extractor.seekTo(startSeekMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            dspProcessor.configure(sampleRate, channels)
            dspProcessor.reset()
            dspProcessor.updateFromAudioSettings(currentAudioSettings, _durationMs.value, dspBypass)
            audioTrack = createTrack(sampleRate, channels)
            dspTrack = audioTrack

            val bufInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var floatScratch = FloatArray(4096)
            var shortScratch = ShortArray(4096)
            val fftChunk = FloatArray(512)
            var fftFill = 0

            while (currentCoroutineContext().isActive && _isPlaying.value) {
                // Handle live seek cleanly
                val reqSeek = pendingSeekMs
                if (reqSeek >= 0L) {
                    pendingSeekMs = -1L
                    val clampedSeek = reqSeek.coerceIn(0L, _durationMs.value.coerceAtLeast(1000L))
                    extractor.seekTo(clampedSeek * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    runCatching { decoder.flush() }
                    runCatching {
                        audioTrack?.pause()
                        audioTrack?.flush()
                        audioTrack?.play()
                    }
                    dspProcessor.reset()
                    inputDone = false
                    outputDone = false
                    _positionMs.value = clampedSeek
                }

                if (isScrubbing) {
                    delay(16L)
                    continue
                }

                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(4_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val sz = extractor.readSampleData(inBuf, 0)
                            val pts = extractor.sampleTime
                            if (sz < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, sz, pts.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(bufInfo, 6_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = decoder.outputFormat
                        val newSr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8_000, 48_000)
                        } else sampleRate
                        val newCh = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        } else channels
                        if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        if (newSr != sampleRate || newCh != channels) {
                            sampleRate = newSr
                            channels = newCh
                            dspProcessor.configure(sampleRate, channels)
                            runCatching { audioTrack?.stop(); audioTrack?.release() }
                            audioTrack = createTrack(sampleRate, channels)
                            dspTrack = audioTrack
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufInfo.size > 0) {
                            outBuf.position(bufInfo.offset)
                            outBuf.limit(bufInfo.offset + bufInfo.size)
                            val framePosMs = (bufInfo.presentationTimeUs / 1000L).coerceIn(0L, _durationMs.value)
                            val totalSamples: Int
                            if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                val fb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                totalSamples = fb.remaining()
                                if (floatScratch.size < totalSamples) floatScratch = FloatArray(totalSamples)
                                fb.get(floatScratch, 0, totalSamples)
                            } else {
                                val sb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                totalSamples = sb.remaining()
                                if (shortScratch.size < totalSamples) shortScratch = ShortArray(totalSamples)
                                if (floatScratch.size < totalSamples) floatScratch = FloatArray(totalSamples)
                                sb.get(shortScratch, 0, totalSamples)
                                for (i in 0 until totalSamples) {
                                    floatScratch[i] = shortScratch[i] / 32768f
                                }
                            }
                            val frameCount = totalSamples / channels
                            dspProcessor.processInterleavedFloat(floatScratch, frameCount, framePosMs)

                            if (shortScratch.size < totalSamples) shortScratch = ShortArray(totalSamples)
                            for (i in 0 until totalSamples) {
                                shortScratch[i] = (floatScratch[i] * 32767f).toInt().coerceIn(-32767, 32767).toShort()
                            }
                            audioTrack?.write(shortScratch, 0, totalSamples, AudioTrack.WRITE_BLOCKING)

                            // Update live FFT from the actual processed mono mix
                            var i = 0
                            while (i < totalSamples) {
                                val mono = if (channels == 2 && i + 1 < totalSamples) {
                                    (floatScratch[i] + floatScratch[i + 1]) * 0.5f
                                } else floatScratch[i]
                                fftChunk[fftFill++] = mono
                                if (fftFill == fftChunk.size) {
                                    _fft.value = fftAnalyzer.processSamples(fftChunk)
                                    fftFill = 0
                                }
                                i += channels
                            }

                            val nowWall = System.currentTimeMillis()
                            if (nowWall - lastSeekWallMs > 160L && !isScrubbing) {
                                _positionMs.value = framePosMs
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                }

                if (outputDone) {
                    if (currentLoopEnabled && _isPlaying.value) {
                        extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                        runCatching { decoder.flush() }
                        dspProcessor.reset()
                        inputDone = false
                        outputDone = false
                        _positionMs.value = 0L
                    } else {
                        _isPlaying.value = false
                        break
                    }
                }
            }
            return true
        } finally {
            dspTrack = null
            runCatching { audioTrack?.pause(); audioTrack?.flush(); audioTrack?.stop(); audioTrack?.release() }
            runCatching { decoder?.stop(); decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private suspend fun runMediaPlayerFallback(uriString: String) {
        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                if (uriString == DEFAULT_NIGHT_RADIO_URI) {
                    val afd = context.resources.openRawResourceFd(R.raw.night_radio)
                    try {
                        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    } finally {
                        afd.close()
                    }
                } else {
                    setDataSource(context, Uri.parse(uriString))
                }
                isLooping = currentLoopEnabled
                prepare()
                if (_positionMs.value > 0L) seekTo(_positionMs.value.toInt())
                start()
            }
            mediaPlayer = player
            applyPlaybackParams(currentSpeed, currentPitchSemitones)
            val pcmFrame = FloatArray(512)
            while (_isPlaying.value) {
                val dur = _durationMs.value.coerceAtLeast(1000L)
                val nowWall = System.currentTimeMillis()
                var tMs = _positionMs.value
                if (!isScrubbing && nowWall - lastSeekWallMs > 180L) {
                    tMs = runCatching { player.currentPosition.toLong() }.getOrDefault(tMs)
                    if (!currentLoopEnabled && tMs >= dur - 80L) {
                        pause()
                        break
                    }
                    _positionMs.value = tMs.coerceIn(0L, dur)
                }
                val timeline = _spectrumTimeline.value
                if (timeline != null) {
                    val snap = timeline.sampleAt(tMs, liveBinsBuf, liveWaveBuf)
                    _fft.value = FftSnapshot(
                        bins = snap.bins.copyOf(),
                        waveform = snap.waveform.copyOf(),
                        sub = snap.sub,
                        bass = snap.bass,
                        mid = snap.mid,
                        high = snap.high,
                        beatPulse = snap.beatPulse,
                        peakDb = snap.peakDb,
                        isClipping = snap.isClipping,
                    )
                } else {
                    fillMusicalPreviewPcm(pcmFrame, tMs / 1000.0)
                    _fft.value = fftAnalyzer.processSamples(pcmFrame)
                }
                delay(16L)
            }
        } finally {
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
        }
    }

    private suspend fun runSynthLoopWithDsp() {
        initSynthTrack()
        dspProcessor.configure(synthSampleRate, 1)
        dspProcessor.reset()
        dspProcessor.updateFromAudioSettings(currentAudioSettings, _durationMs.value, dspBypass)
        runCatching { synthTrack?.play() }

        val pcmFrame = FloatArray(512)
        val shortOut = ShortArray(512)
        var tMs = _positionMs.value
        val startWall = System.currentTimeMillis()
        val startPos = tMs

        while (_isPlaying.value) {
            val dur = _durationMs.value.coerceAtLeast(1000L)
            if (!isScrubbing) {
                val elapsed = System.currentTimeMillis() - startWall
                val nextPos = startPos + elapsed
                tMs = if (currentLoopEnabled) nextPos % dur else nextPos.coerceAtMost(dur)
                if (!currentLoopEnabled && nextPos >= dur) {
                    pause()
                    break
                }
                _positionMs.value = tMs
            }
            fillMusicalPreviewPcm(pcmFrame, tMs / 1000.0)
            dspProcessor.processInterleavedFloat(pcmFrame, pcmFrame.size, tMs)
            for (i in pcmFrame.indices) {
                shortOut[i] = (pcmFrame[i] * 14000f).toInt().coerceIn(-32767, 32767).toShort()
            }
            runCatching { synthTrack?.write(shortOut, 0, shortOut.size, AudioTrack.WRITE_NON_BLOCKING) }
            _fft.value = fftAnalyzer.processSamples(pcmFrame)
            delay(16L)
        }
    }

    fun pause() {
        _isPlaying.value = false
        playbackJob?.cancel()
        runCatching { if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause() }
        runCatching { synthTrack?.pause() }
    }

    fun previewScrubFft(ms: Long) {
        val clamped = ms.coerceIn(0L, _durationMs.value.coerceAtLeast(1000L))
        val timeline = _spectrumTimeline.value
        if (timeline != null) {
            val snap = timeline.sampleAt(clamped, liveBinsBuf, liveWaveBuf)
            _fft.value = FftSnapshot(
                bins = snap.bins.copyOf(),
                waveform = snap.waveform.copyOf(),
                sub = snap.sub,
                bass = snap.bass,
                mid = snap.mid,
                high = snap.high,
                beatPulse = snap.beatPulse,
                peakDb = snap.peakDb,
                isClipping = snap.isClipping,
            )
        } else {
            val pcm = FloatArray(512)
            fillMusicalPreviewPcm(pcm, clamped / 1000.0)
            _fft.value = fftAnalyzer.processSamples(pcm, attack = 0.65f, release = 0.35f)
        }
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, _durationMs.value.coerceAtLeast(1000L))
        lastSeekTargetMs = clamped
        lastSeekWallMs = System.currentTimeMillis()
        pendingSeekMs = clamped
        _positionMs.value = clamped
        if (mediaPlayer != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    mediaPlayer?.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
                } else {
                    mediaPlayer?.seekTo(clamped.toInt())
                }
            }
        }
        previewScrubFft(clamped)
    }

    /** Computes an idle breathing FFT snapshot when paused so the canvas stays alive and tactile. */
    fun tickIdle(phaseSec: Double) {
        if (_isPlaying.value || isScrubbing) return
        val timeline = _spectrumTimeline.value
        if (timeline != null && _positionMs.value > 500L) {
            val snap = timeline.sampleAt(_positionMs.value, liveBinsBuf, liveWaveBuf)
            val breath = 0.90f + 0.10f * sin(phaseSec * 1.8).toFloat()
            val b = FloatArray(snap.bins.size) { (snap.bins[it] * breath).coerceIn(0f, 1f) }
            _fft.value = FftSnapshot(
                bins = b,
                waveform = snap.waveform.copyOf(),
                sub = (snap.sub * breath).coerceIn(0f, 1f),
                bass = (snap.bass * breath).coerceIn(0f, 1f),
                mid = (snap.mid * breath).coerceIn(0f, 1f),
                high = (snap.high * breath).coerceIn(0f, 1f),
                beatPulse = snap.beatPulse * 0.45f,
                peakDb = snap.peakDb,
                isClipping = false,
            )
            return
        }
        val pcm = FloatArray(512)
        for (i in pcm.indices) {
            val t = phaseSec + i.toDouble() / synthSampleRate
            pcm[i] = (
                0.24 * sin(2.0 * PI * 52.0 * t) * (0.65 + 0.35 * sin(phaseSec * 1.4)) +
                    0.18 * sin(2.0 * PI * 185.0 * t) * (0.6 + 0.4 * sin(phaseSec * 2.1 + 1.0)) +
                    0.15 * sin(2.0 * PI * 980.0 * t) * (0.5 + 0.5 * sin(phaseSec * 3.1 + 0.5)) +
                    0.12 * sin(2.0 * PI * 5200.0 * t) * (0.45 + 0.55 * sin(phaseSec * 4.3))
                ).toFloat()
        }
        _fft.value = fftAnalyzer.processSamples(pcm, attack = 0.18f, release = 0.14f)
    }

    fun stop() {
        pause()
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { synthTrack?.stop() }
        runCatching { synthTrack?.release() }
        synthTrack = null
        dspTrack = null
    }

    private fun initSynthTrack() {
        if (synthTrack != null) return
        val minBuf = AudioTrack.getMinBufferSize(
            synthSampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(2048)
        runCatching {
            synthTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(synthSampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }
    }

    /** Generates a real warm lo-fi ambient synth chord + kick/hihat pulse for offline preview. */
    private fun fillMusicalPreviewPcm(out: FloatArray, timeSec: Double) {
        val bpm = if (currentUriString == DEFAULT_NIGHT_RADIO_URI) 108.0 else 92.0
        val beatDur = 60.0 / bpm
        val barIdx = ((timeSec / (beatDur * 4.0)).toInt()) % 4
        val roots = doubleArrayOf(110.0, 87.31, 130.81, 98.0) // Am - F - C - G
        val root = roots[barIdx]
        val third = root * 1.2599
        val fifth = root * 1.4983
        val seventh = root * 1.8877

        val beatPos = (timeSec % beatDur) / beatDur
        val kickEnv = exp(-beatPos * 10.5)
        val halfBeatPos = ((timeSec + beatDur * 0.5) % beatDur) / beatDur
        val hatEnv = exp(-halfBeatPos * 28.0)

        for (i in out.indices) {
            val t = timeSec + i.toDouble() / synthSampleRate
            val kickFreq = 48.0 + 75.0 * exp(-beatPos * 18.0)
            val kick = sin(2.0 * PI * kickFreq * t) * kickEnv * 0.58
            val pad = (
                sin(2.0 * PI * root * t) * 0.20 +
                    sin(2.0 * PI * third * t) * 0.14 +
                    sin(2.0 * PI * fifth * t) * 0.12 +
                    sin(2.0 * PI * seventh * t) * 0.08
                )
            val hat = (Random.nextFloat() * 2f - 1f) * hatEnv * 0.14
            val shimmer = sin(2.0 * PI * (fifth * 4.0) * t) * 0.05 * (0.5 + 0.5 * sin(t * 2.5))
            out[i] = (kick + pad + hat + shimmer).toFloat().coerceIn(-0.98f, 0.98f)
        }
    }

    suspend fun extractMetadata(uriString: String): ExtractedAudioMetadata = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uriString))
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 64_000L
            val artBytes = retriever.embeddedPicture
            val coverPath = if (artBytes != null && artBytes.isNotEmpty()) {
                val file = File(context.filesDir, "covers/cover_${uriString.hashCode().toUInt()}.jpg")
                file.parentFile?.mkdirs()
                val bmp = BitmapFactory.decodeByteArray(artBytes, 0, artBytes.size)
                if (bmp != null) {
                    FileOutputStream(file).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    }
                    bmp.recycle()
                    file.absolutePath
                } else null
            } else null
            ExtractedAudioMetadata(title, artist, dur.coerceAtLeast(1000L), coverPath)
        } catch (_: Exception) {
            ExtractedAudioMetadata(null, null, 64_000L, null)
        } finally {
            runCatching { retriever.release() }
        }
    }
}
