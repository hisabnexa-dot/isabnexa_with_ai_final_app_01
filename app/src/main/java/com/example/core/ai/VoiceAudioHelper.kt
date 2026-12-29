package com.example.core.ai

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val AUDIO_TAG = "VoiceAudioHelper"
private const val PREFERRED_SAMPLE_RATE = 16_000
private const val FALLBACK_SAMPLE_RATE = 8_000

/**
 * Raw 16kHz (with 8kHz fallback) 16-bit Mono PCM recorder using Android AudioRecord.
 * Never auto-stops on silence — records continuously until stop() is called by the user.
 */
class PcmVoiceRecorder {
    private var audioRecord: AudioRecord? = null
    private var captureThread: Thread? = null
    @Volatile
    private var recording = false
    @Volatile
    private var activeSampleRate = PREFERRED_SAMPLE_RATE
    @Volatile
    var currentAmplitudeNorm: Float = 0f
        private set

    private val pcmStream = ByteArrayOutputStream()
    private val lock = Any()
    private var peakSample: Int = 0

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        stopAndDiscard()
        synchronized(lock) {
            pcmStream.reset()
            peakSample = 0
        }
        currentAmplitudeNorm = 0f

        val sources = listOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT
        )
        val rates = listOf(PREFERRED_SAMPLE_RATE, FALLBACK_SAMPLE_RATE)

        var created: AudioRecord? = null
        var chosenRate = PREFERRED_SAMPLE_RATE
        for (rate in rates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) continue
            val bufferSize = (minBuf * 2).coerceAtLeast(8192)
            for (src in sources) {
                val candidate = runCatching {
                    AudioRecord(
                        src,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                    )
                }.getOrNull()
                if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                    created = candidate
                    chosenRate = rate
                    break
                } else {
                    runCatching { candidate?.release() }
                }
            }
            if (created != null) break
        }

        if (created == null) {
            Log.e(AUDIO_TAG, "Failed to initialize AudioRecord on any source/rate")
            return false
        }
        activeSampleRate = chosenRate

        val startOk = runCatching { created.startRecording() }.isSuccess
        if (!startOk || created.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            runCatching { created.release() }
            Log.e(AUDIO_TAG, "AudioRecord failed to enter RECORDSTATE_RECORDING")
            return false
        }

        audioRecord = created
        recording = true

        captureThread = Thread({
            val shortBuf = ShortArray(1024)
            val byteBuf = ByteArray(shortBuf.size * 2)
            while (recording) {
                val readCount = runCatching {
                    created.read(shortBuf, 0, shortBuf.size)
                }.getOrDefault(-1)
                if (readCount > 0) {
                    var sumSq = 0.0
                    var localPeak = 0
                    for (i in 0 until readCount) {
                        val s = shortBuf[i].toInt()
                        val a = abs(s)
                        if (a > localPeak) localPeak = a
                        sumSq += (s * s).toDouble()
                        byteBuf[i * 2] = (s and 0xFF).toByte()
                        byteBuf[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                    }
                    val rms = sqrt(sumSq / readCount).toFloat()
                    currentAmplitudeNorm = (rms / 5500f).coerceIn(0f, 1f)
                    synchronized(lock) {
                        if (localPeak > peakSample) peakSample = localPeak
                        // Cap max raw PCM buffer at ~2 minutes
                        if (pcmStream.size() < activeSampleRate * 2 * 120) {
                            pcmStream.write(byteBuf, 0, readCount * 2)
                        }
                    }
                } else if (readCount < 0) {
                    break
                }
            }
        }, "HisabVoiceCapture").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        return true
    }

    fun stopAndDiscard() {
        recording = false
        runCatching { audioRecord?.stop() }
        runCatching { captureThread?.join(350) }
        runCatching { audioRecord?.release() }
        audioRecord = null
        captureThread = null
        currentAmplitudeNorm = 0f
        synchronized(lock) {
            pcmStream.reset()
            peakSample = 0
        }
    }

    /**
     * Non-blocking snapshot of recent audio (downsampled to compact 8kHz mono WAV)
     * for live word-by-word transcription while the user is still holding the mic button.
     */
    fun snapshotRecentWavForLivePreview(maxSeconds: Int = 8): ByteArray {
        val rawSlice: ByteArray
        val observedPeak: Int
        val rate = activeSampleRate
        synchronized(lock) {
            if (!recording || pcmStream.size() < rate) return ByteArray(0)
            val all = pcmStream.toByteArray()
            val maxBytes = rate * 2 * maxSeconds
            rawSlice = if (all.size > maxBytes) {
                val offset = ((all.size - maxBytes) / 2) * 2
                all.copyOfRange(offset, all.size)
            } else {
                all
            }
            observedPeak = peakSample
        }
        if (observedPeak < 80 || rawSlice.size < 1600) return ByteArray(0)
        val normalized = normalizePcmAmplitude(rawSlice, observedPeak)
        return if (rate == 16_000) {
            val downsampled = downsamplePcm16Mono2x(normalized)
            wrapPcmAsWav(downsampled, 8_000, 1, 16)
        } else {
            wrapPcmAsWav(normalized, rate, 1, 16)
        }
    }

    /**
     * Stops recording and returns normalized 16kHz Mono WAV bytes + observed peak PCM level.
     */
    fun stopAndGetWav(): Pair<ByteArray, Int> {
        recording = false
        runCatching { audioRecord?.stop() }
        runCatching { captureThread?.join(350) }
        runCatching { audioRecord?.release() }
        audioRecord = null
        captureThread = null
        currentAmplitudeNorm = 0f

        val rawPcm: ByteArray
        val observedPeak: Int
        synchronized(lock) {
            rawPcm = pcmStream.toByteArray()
            observedPeak = peakSample
            pcmStream.reset()
            peakSample = 0
        }

        if (rawPcm.size < 800) {
            return ByteArray(0) to observedPeak
        }

        // Trim leading and trailing quiet silence (>200 amplitude) with ~80ms padding to cut upload bytes
        val trimmedPcm = run {
            val totalSamples = rawPcm.size / 2
            var firstVoiced = -1
            var lastVoiced = -1
            for (sIdx in 0 until totalSamples) {
                val bIdx = sIdx * 2
                val lo = rawPcm[bIdx].toInt() and 0xFF
                val hi = rawPcm[bIdx + 1].toInt()
                val amp = abs(((hi shl 8) or lo).toShort().toInt())
                if (amp >= 200) {
                    if (firstVoiced == -1) firstVoiced = sIdx
                    lastVoiced = sIdx
                }
            }
            if (firstVoiced != -1 && lastVoiced > firstVoiced) {
                val padSamples = (activeSampleRate * 8) / 100 // 80ms padding
                val startSample = (firstVoiced - padSamples).coerceAtLeast(0)
                val endSample = (lastVoiced + padSamples).coerceAtMost(totalSamples - 1)
                val startByte = startSample * 2
                val endByteExclusive = ((endSample + 1) * 2).coerceAtMost(rawPcm.size)
                if (endByteExclusive - startByte >= 800) {
                    rawPcm.copyOfRange(startByte, endByteExclusive)
                } else {
                    rawPcm
                }
            } else {
                rawPcm
            }
        }

        val normalizedPcm = normalizePcmAmplitude(trimmedPcm, observedPeak)
        return wrapPcmAsWav(normalizedPcm, activeSampleRate, 1, 16) to observedPeak
    }

    companion object {
        internal fun normalizePcmAmplitude(pcm: ByteArray, observedPeak: Int): ByteArray {
            if (observedPeak !in 15 until 14_000) return pcm
            val gain = (20_000f / observedPeak.toFloat()).coerceAtMost(24f)
            val out = ByteArray(pcm.size)
            var i = 0
            while (i + 1 < pcm.size) {
                val lo = pcm[i].toInt() and 0xFF
                val hi = pcm[i + 1].toInt()
                val sample = ((hi shl 8) or lo).toShort().toInt()
                val boosted = (sample * gain).roundToInt().coerceIn(-32_767, 32_767)
                out[i] = (boosted and 0xFF).toByte()
                out[i + 1] = ((boosted shr 8) and 0xFF).toByte()
                i += 2
            }
            return out
        }

        internal fun downsamplePcm16Mono2x(pcm: ByteArray): ByteArray {
            val outSamples = pcm.size / 4
            if (outSamples <= 0) return pcm
            val out = ByteArray(outSamples * 2)
            for (s in 0 until outSamples) {
                val srcByte = s * 4
                out[s * 2] = pcm[srcByte]
                out[s * 2 + 1] = pcm[srcByte + 1]
            }
            return out
        }
    }
}

fun wrapPcmAsWav(
    pcmData: ByteArray,
    sampleRate: Int,
    channels: Int,
    bitsPerSample: Int
): ByteArray {
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val blockAlign = (channels * bitsPerSample / 8).toShort()
    val dataSize = pcmData.size
    val totalSize = 36 + dataSize

    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(totalSize)
        put("WAVE".toByteArray(Charsets.US_ASCII))
        put("fmt ".toByteArray(Charsets.US_ASCII))
        putInt(16) // PCM subchunk size
        putShort(1) // AudioFormat = 1 (PCM)
        putShort(channels.toShort())
        putInt(sampleRate)
        putInt(byteRate)
        putShort(blockAlign)
        putShort(bitsPerSample.toShort())
        put("data".toByteArray(Charsets.US_ASCII))
        putInt(dataSize)
    }.array()

    return header + pcmData
}

enum class VoiceGender(val key: String, val geminiVoiceName: String) {
    FEMALE("female", "Zephyr"),
    MALE("male", "Puck");

    companion object {
        fun fromKey(raw: String?): VoiceGender =
            if (raw?.trim().equals("male", ignoreCase = true)) MALE else FEMALE
    }
}

object VoiceAiMood {
    const val HIGH_SALES_THRESHOLD_COUNT = 5
    const val HIGH_SALES_THRESHOLD_AMOUNT = 50_000.0

    fun isGreatSales(todaySalesCount: Int, todaySalesTotal: Double): Boolean =
        todaySalesCount >= HIGH_SALES_THRESHOLD_COUNT || todaySalesTotal >= HIGH_SALES_THRESHOLD_AMOUNT
}

private const val TTS_FIRST_CHUNK_TIMEOUT_MS = 5_500L
private const val TTS_UNARY_LITE_TIMEOUT_MS = 9_500L
private const val TTS_UNARY_FLASH_TIMEOUT_MS = 12_000L
private const val TTS_PRIMARY_MODEL = "gemini-3.8-flash-lite-tts"
private const val TTS_FAILOVER_MODEL = "gemini-3.8-flash-tts"
private const val TTS_PREVIEW_MODEL = "gemini-3.1-flash-tts-preview"

/**
 * Natural human spoken audio generator via Firebase AI Logic TTS (`gemini-3.8-flash-lite-tts`,
 * `gemini-3.8-flash-tts`, and `gemini-3.1-flash-tts-preview` automatic failover) featuring
 * cheerful smiling Female ("Zephyr") and warm Male ("Puck") voices, `SpeechMetadata` style
 * delivery with automatic plain-text fallback, AudioTrack PCM streaming, unary failover,
 * mid-LLM prefetching, and LRU caching.
 */
@OptIn(PublicPreviewAPI::class)
class GeminiCloudTtsHelper {
    private fun buildTtsModel(modelName: String, gender: VoiceGender): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(Voice(gender.geminiVoiceName))
            }
        )

    private val femaleLiteTtsModel by lazy { buildTtsModel(TTS_PRIMARY_MODEL, VoiceGender.FEMALE) }
    private val maleLiteTtsModel by lazy { buildTtsModel(TTS_PRIMARY_MODEL, VoiceGender.MALE) }
    private val femaleFlashTtsModel by lazy { buildTtsModel(TTS_FAILOVER_MODEL, VoiceGender.FEMALE) }
    private val maleFlashTtsModel by lazy { buildTtsModel(TTS_FAILOVER_MODEL, VoiceGender.MALE) }
    private val femalePreviewTtsModel by lazy { buildTtsModel(TTS_PREVIEW_MODEL, VoiceGender.FEMALE) }
    private val malePreviewTtsModel by lazy { buildTtsModel(TTS_PREVIEW_MODEL, VoiceGender.MALE) }

    @Volatile
    private var preferredWorkingModelName: String? = null
    @Volatile
    private var speechMetadataRejected: Boolean = false
    private val unsupportedModelsLock = Any()
    private val unsupportedModels = HashSet<String>()

    private fun modelForName(modelName: String, gender: VoiceGender): GenerativeModel = when (modelName) {
        TTS_FAILOVER_MODEL -> if (gender == VoiceGender.MALE) maleFlashTtsModel else femaleFlashTtsModel
        TTS_PREVIEW_MODEL -> if (gender == VoiceGender.MALE) malePreviewTtsModel else femalePreviewTtsModel
        else -> if (gender == VoiceGender.MALE) maleLiteTtsModel else femaleLiteTtsModel
    }

    private fun activeCandidateModelNames(): List<String> {
        val ordered = listOfNotNull(
            preferredWorkingModelName,
            TTS_PRIMARY_MODEL,
            TTS_FAILOVER_MODEL,
            TTS_PREVIEW_MODEL
        ).distinct()
        val filtered = synchronized(unsupportedModelsLock) {
            ordered.filterNot { it in unsupportedModels }
        }
        return filtered.ifEmpty { ordered }
    }

    private fun primaryModelName(): String = activeCandidateModelNames().first()

    private fun primaryModelFor(gender: VoiceGender): GenerativeModel =
        modelForName(primaryModelName(), gender)

    private fun isModelUnsupportedError(e: Throwable): Boolean =
        isModelUnsupportedMessage(e.message.orEmpty())

    private fun isMetadataRejectedError(e: Throwable): Boolean =
        isMetadataRejectedMessage(e.message.orEmpty())

    private fun recordModelSuccess(modelName: String) {
        preferredWorkingModelName = modelName
    }

    private fun ttsContentFor(cleanText: String, gender: VoiceGender, isGreatSalesMood: Boolean): Content {
        if (speechMetadataRejected) return plainTranscriptContentFor(cleanText)
        val styleNote = when {
            gender == VoiceGender.MALE && isGreatSalesMood ->
                "Cheerful, happy, warmly smiling, lively natural Bangladeshi male shop assistant speaking fluently in clear everyday Bengali"
            gender == VoiceGender.MALE ->
                "Warm, friendly, relaxed, gently smiling natural Bangladeshi male shop assistant speaking fluently in clear everyday Bengali"
            isGreatSalesMood ->
                "Radiant, joyful, warmly smiling sweet natural Bangladeshi woman speaking happily like a close friendly human in everyday Bengali with gentle smiling warmth, never robotic or stiff"
            else ->
                "Bright, cheerful, gently smiling sweet natural Bangladeshi woman speaking smoothly and expressively like a real warm human friend in everyday Bengali, never flat or robotic"
        }
        return content {
            text(cleanText, SpeechMetadata(speaker = null, style = styleNote))
        }
    }

    private fun plainTranscriptContentFor(cleanText: String): Content = content {
        text(cleanText)
    }

    private data class CachedAudio(
        val ext: String,
        val bytes: ByteArray,
        val isPcmWav: Boolean = false,
        val pcmSampleRate: Int = 24_000
    )

    private class PrefetchSession {
        val lock = Any()
        val chunks = ArrayList<ByteArray>()
        var detectedMime: String = ""
        var isPcmStream: Boolean = false
        var sampleRate: Int = 24_000
        var finished: Boolean = false
        var failed: Boolean = false
        private var waiter = CompletableDeferred<Unit>()

        fun notifyWaiters() {
            val prev: CompletableDeferred<Unit>
            synchronized(lock) {
                prev = waiter
                waiter = CompletableDeferred()
            }
            prev.complete(Unit)
        }

        suspend fun awaitNext() {
            val sig = synchronized(lock) {
                if (finished || failed) return
                waiter
            }
            sig.await()
        }
    }

    private val cacheLock = Any()
    private val audioCache = object : LinkedHashMap<String, CachedAudio>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAudio>?): Boolean = size > 20
    }
    private val inFlightPrefetches = HashMap<String, PrefetchSession>()

    private var activePlayer: MediaPlayer? = null
    private var activeTrack: AudioTrack? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    @Volatile
    private var playbackEpoch: Long = 0L
    @Volatile
    private var activeAllowedGender: VoiceGender? = null

    fun prewarm(gender: VoiceGender = VoiceGender.FEMALE) {
        primaryModelFor(gender)
        // Warm both lazy lite & failover builders so voice switching has zero local model init lag
        femaleLiteTtsModel
        maleLiteTtsModel
        femaleFlashTtsModel
        maleFlashTtsModel
    }

    fun setActiveGender(gender: VoiceGender) {
        activeAllowedGender = gender
        cancelPrefetchesExcept(gender)
    }

    fun cancelPrefetchesExcept(keepGender: VoiceGender) {
        val toFail = mutableListOf<PrefetchSession>()
        synchronized(cacheLock) {
            val prefix = "${keepGender.key}:"
            val it = inFlightPrefetches.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (!entry.key.startsWith(prefix)) {
                    toFail.add(entry.value)
                    it.remove()
                }
            }
        }
        toFail.forEach { session ->
            synchronized(session.lock) {
                session.failed = true
                session.finished = true
            }
            session.notifyWaiters()
        }
    }

    private fun requestSpeechAudioFocus(context: Context) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                activeFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    private fun abandonSpeechAudioFocus(context: Context) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                activeFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    private fun stopActiveOutputsOnly(context: Context? = null) {
        val player = activePlayer
        activePlayer = null
        runCatching { player?.stop() }
        runCatching { player?.release() }

        val track = activeTrack
        activeTrack = null
        runCatching {
            track?.pause()
            track?.flush()
            track?.stop()
        }
        runCatching { track?.release() }

        if (context != null) abandonSpeechAudioFocus(context)
    }

    fun stopPlayback(context: Context? = null) {
        playbackEpoch++
        stopActiveOutputsOnly(context)
    }

    private fun isSessionActive(myEpoch: Long, voiceGender: VoiceGender): Boolean {
        val allowed = activeAllowedGender
        return playbackEpoch == myEpoch && (allowed == null || allowed == voiceGender)
    }

    private fun parseSampleRate(mime: String): Int {
        val rateMatch = Regex("rate=(\\d+)").find(mime)
        return rateMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(8_000, 48_000) ?: 24_000
    }

    private fun createStreamingAudioTrack(sampleRate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    /**
     * Writes an arbitrary PCM16 chunk into AudioTrack while preserving 2-byte frame alignment
     * across chunk boundaries so no sample shifts or clicks ever happen. Returns updated pendingOddByte.
     */
    private fun writeAlignedPcm16(
        track: AudioTrack,
        chunk: ByteArray,
        pendingOddByte: Int,
        myEpoch: Long,
        onBytesWritten: (Int) -> Unit
    ): Int {
        if (chunk.isEmpty() || playbackEpoch != myEpoch) return pendingOddByte
        var nextOdd = pendingOddByte
        val payload: ByteArray
        if (nextOdd >= 0) {
            payload = ByteArray(1 + chunk.size)
            payload[0] = nextOdd.toByte()
            System.arraycopy(chunk, 0, payload, 1, chunk.size)
            nextOdd = -1
        } else {
            payload = chunk
        }
        val evenLen = if (payload.size % 2 == 1) {
            nextOdd = payload[payload.size - 1].toInt() and 0xFF
            payload.size - 1
        } else {
            payload.size
        }
        var offset = 0
        while (offset < evenLen && playbackEpoch == myEpoch) {
            val w = track.write(payload, offset, evenLen - offset, AudioTrack.WRITE_BLOCKING)
            if (w <= 0) break
            offset += w
            onBytesWritten(w)
        }
        return nextOdd
    }

    private suspend fun drainAndReleaseTrack(
        context: Context,
        track: AudioTrack,
        totalBytesWritten: Int,
        sampleRate: Int,
        myEpoch: Long,
        onCompleted: () -> Unit
    ) {
        val completedNaturally = try {
            val totalFrames = totalBytesWritten / 2
            if (playbackEpoch == myEpoch && totalFrames > 0) {
                val headNow = runCatching { track.playbackHeadPosition.coerceAtLeast(0) }.getOrDefault(0)
                val remainingFrames = (totalFrames - headNow).coerceAtLeast(0)
                val maxWaitMs = ((remainingFrames * 1000L) / sampleRate) + 700L
                val waitStart = System.currentTimeMillis()
                var lastHead = headNow
                var lastProgressAt = waitStart
                while (playbackEpoch == myEpoch) {
                    val currentHead = runCatching { track.playbackHeadPosition.coerceAtLeast(0) }.getOrDefault(totalFrames)
                    if (currentHead >= totalFrames) break
                    val now = System.currentTimeMillis()
                    if (currentHead > lastHead) {
                        lastHead = currentHead
                        lastProgressAt = now
                    } else if (now - lastProgressAt > 800L) {
                        val rem = ((totalFrames - currentHead) * 1000L) / sampleRate
                        if (rem > 0L) delay(rem.coerceAtMost(1000L))
                        break
                    }
                    if (now - waitStart >= maxWaitMs) break
                    delay(35L)
                }
                if (playbackEpoch == myEpoch) delay(140L)
            }
            playbackEpoch == myEpoch
        } finally {
            if (playbackEpoch != myEpoch) {
                runCatching {
                    track.pause()
                    track.flush()
                    track.stop()
                }
            } else {
                runCatching { track.stop() }
            }
            runCatching { track.release() }
            withContext(Dispatchers.Main) {
                if (activeTrack === track) {
                    activeTrack = null
                    if (activePlayer == null) {
                        abandonSpeechAudioFocus(context)
                    }
                }
            }
        }
        if (completedNaturally) {
            withContext(Dispatchers.Main) {
                if (playbackEpoch == myEpoch) onCompleted()
            }
        }
    }

    /**
     * Streams TTS audio into a shared live PrefetchSession while the LLM finishes streaming JSON.
     * speakText() attaches to this in-flight session on the exact frame the answer appears.
     */
    suspend fun prefetchAudio(
        text: String,
        voiceGender: VoiceGender = VoiceGender.FEMALE,
        isGreatSalesMood: Boolean = false
    ) {
        val allowed = activeAllowedGender
        if (allowed != null && allowed != voiceGender) return
        val clean = normalizeTextForSpeech(text)
        if (clean.isBlank()) return
        val moodKey = if (isGreatSalesMood) "happy" else "chill"
        val cacheKey = "${voiceGender.key}:$moodKey:$clean"

        val session: PrefetchSession
        synchronized(cacheLock) {
            if (audioCache.containsKey(cacheKey) || inFlightPrefetches.containsKey(cacheKey)) {
                return
            }
            session = PrefetchSession()
            inFlightPrefetches[cacheKey] = session
        }

        val prefetchModelName = primaryModelName()
        try {
            val built = withContext(Dispatchers.IO) {
                val pcmOut = ByteArrayOutputStream()
                var gotFirstChunk = false
                withTimeout(50_000L) {
                    coroutineScope {
                        val collectJob = launch {
                            modelForName(prefetchModelName, voiceGender)
                                .generateContentStream(ttsContentFor(clean, voiceGender, isGreatSalesMood))
                                .collect { chunk ->
                                    if (activeAllowedGender != null && activeAllowedGender != voiceGender) {
                                        throw CancellationException("GenderChanged")
                                    }
                                    val part = chunk.inlineDataParts.firstOrNull() ?: return@collect
                                    val rawBytes = part.inlineData
                                    if (rawBytes.isEmpty()) return@collect
                                    if (!gotFirstChunk) {
                                        gotFirstChunk = true
                                        recordModelSuccess(prefetchModelName)
                                    }
                                    var emitBytes = rawBytes
                                    synchronized(session.lock) {
                                        if (session.detectedMime.isEmpty()) {
                                            val mime = part.mimeType.lowercase()
                                            session.detectedMime = mime
                                            if (mime.contains("l16") || mime.contains("pcm")) {
                                                session.isPcmStream = true
                                                session.sampleRate = parseSampleRate(mime)
                                            } else if (mime.contains("wav")) {
                                                val wavStart = findWavPcmStreamStart(rawBytes)
                                                if (wavStart != null && wavStart.first < rawBytes.size) {
                                                    session.isPcmStream = true
                                                    session.sampleRate = wavStart.second
                                                    emitBytes = rawBytes.copyOfRange(wavStart.first, rawBytes.size)
                                                }
                                            }
                                        }
                                        if (emitBytes.isNotEmpty()) {
                                            session.chunks.add(emitBytes)
                                        }
                                    }
                                    if (emitBytes.isNotEmpty()) {
                                        session.notifyWaiters()
                                        pcmOut.write(emitBytes)
                                    }
                                }
                        }
                        val firstChunkWatchdog = launch {
                            delay(TTS_FIRST_CHUNK_TIMEOUT_MS)
                            if (!gotFirstChunk) {
                                collectJob.cancel(CancellationException("FirstChunkTimeout"))
                            }
                        }
                        try {
                            collectJob.join()
                        } finally {
                            firstChunkWatchdog.cancel()
                        }
                    }
                }
                val raw = pcmOut.toByteArray()
                if (raw.isNotEmpty()) {
                    val mime = synchronized(session.lock) { session.detectedMime }
                    val rate = synchronized(session.lock) { session.sampleRate }
                    val isPcm = synchronized(session.lock) { session.isPcmStream }
                    val wavPcm = if (!isPcm) extractMonoPcm16FromWav(raw) else null
                    when {
                        isPcm -> CachedAudio("wav", raw, isPcmWav = true, pcmSampleRate = rate)
                        wavPcm != null -> CachedAudio("wav", wavPcm.first, isPcmWav = true, pcmSampleRate = wavPcm.second)
                        mime.contains("wav") -> CachedAudio("wav", raw, isPcmWav = false)
                        else -> CachedAudio("mp3", raw, isPcmWav = false)
                    }
                } else {
                    // Immediate unary rescue inside prefetch if stream returned 0 bytes
                    val rescueModelName = primaryModelName()
                    val unaryResp = runCatching {
                        withTimeout(TTS_UNARY_LITE_TIMEOUT_MS) {
                            modelForName(rescueModelName, voiceGender).generateContent(plainTranscriptContentFor(clean))
                        }
                    }.onSuccess { resp ->
                        if (resp.inlineDataParts.any { it.inlineData.isNotEmpty() }) {
                            recordModelSuccess(rescueModelName)
                        }
                    }.onFailure { err ->
                        if (isModelUnsupportedError(err)) {
                            synchronized(unsupportedModelsLock) { unsupportedModels.add(rescueModelName) }
                        }
                    }.getOrNull()
                    val audioParts = unaryResp?.inlineDataParts?.filter { it.inlineData.isNotEmpty() }.orEmpty()
                    if (audioParts.isEmpty()) return@withContext null
                    val uMime = audioParts.first().mimeType.lowercase()
                    val isRawPcm = uMime.contains("l16") || uMime.contains("pcm")
                    val uPcmOut = ByteArrayOutputStream()
                    var uRate = if (isRawPcm) parseSampleRate(uMime) else 24_000
                    var allPcm = isRawPcm
                    if (isRawPcm) {
                        audioParts.forEach { uPcmOut.write(it.inlineData) }
                    } else {
                        for (part in audioParts) {
                            val extracted = extractMonoPcm16FromWav(part.inlineData)
                            if (extracted != null) {
                                uPcmOut.write(extracted.first)
                                uRate = extracted.second
                                allPcm = true
                            } else {
                                allPcm = false
                                break
                            }
                        }
                    }
                    if (allPcm && uPcmOut.size() > 0) {
                        CachedAudio("wav", uPcmOut.toByteArray(), isPcmWav = true, pcmSampleRate = uRate)
                    } else {
                        CachedAudio(if (uMime.contains("wav")) "wav" else "mp3", audioParts.first().inlineData, isPcmWav = false)
                    }
                }
            }
            if (built != null) {
                synchronized(cacheLock) { audioCache[cacheKey] = built }
            }
            synchronized(session.lock) {
                if (built == null) session.failed = true
                session.finished = true
            }
            session.notifyWaiters()
        } catch (e: CancellationException) {
            synchronized(session.lock) {
                session.failed = true
                session.finished = true
            }
            session.notifyWaiters()
            if (e.message == "FirstChunkTimeout" || e.message == "GenderChanged") return
            throw e
        } catch (e: Exception) {
            Log.w(AUDIO_TAG, "Prefetch TTS error ($prefetchModelName/${voiceGender.key})", e)
            if (isMetadataRejectedError(e)) speechMetadataRejected = true
            if (isModelUnsupportedError(e)) synchronized(unsupportedModelsLock) { unsupportedModels.add(prefetchModelName) }
            synchronized(session.lock) {
                session.failed = true
                session.finished = true
            }
            session.notifyWaiters()
        } finally {
            synchronized(cacheLock) {
                if (inFlightPrefetches[cacheKey] === session) {
                    inFlightPrefetches.remove(cacheKey)
                }
            }
        }
    }

    private suspend fun playPcmBytes(
        context: Context,
        pcmBytes: ByteArray,
        sampleRate: Int,
        myEpoch: Long,
        onAudioStarted: () -> Unit = {},
        onCompleted: () -> Unit
    ): Boolean {
        if (pcmBytes.isEmpty() || playbackEpoch != myEpoch) return false
        return withContext(Dispatchers.IO) {
            val track = createStreamingAudioTrack(sampleRate)
            var totalWritten = 0
            try {
                withContext(Dispatchers.Main) {
                    if (playbackEpoch != myEpoch) {
                        runCatching { track.release() }
                        throw CancellationException("Superseded")
                    }
                    stopActiveOutputsOnly(context)
                    requestSpeechAudioFocus(context)
                    activeTrack = track
                }
                track.play()
                onAudioStarted()
                val step = 2048
                var offset = 0
                val alignedLen = pcmBytes.size - (pcmBytes.size % 2)
                while (offset < alignedLen && playbackEpoch == myEpoch) {
                    val toWrite = minOf(step, alignedLen - offset)
                    val written = track.write(pcmBytes, offset, toWrite, AudioTrack.WRITE_BLOCKING)
                    if (written <= 0) break
                    offset += written
                    totalWritten += written
                }
                true
            } finally {
                drainAndReleaseTrack(context, track, totalWritten, sampleRate, myEpoch, onCompleted)
            }
        }
    }

    private suspend fun playEncodedViaMediaPlayer(
        context: Context,
        audio: CachedAudio,
        myEpoch: Long,
        onAudioStarted: () -> Unit = {},
        onCompleted: () -> Unit
    ): Boolean {
        val fileBytes = if (audio.isPcmWav) {
            wrapPcmAsWav(audio.bytes, audio.pcmSampleRate, 1, 16)
        } else {
            audio.bytes
        }
        val (playableFile, preparedPlayer) = withContext(Dispatchers.IO) {
            val f = File(context.cacheDir, "hn_tts_${System.currentTimeMillis()}.${audio.ext}")
            var mp: MediaPlayer? = null
            try {
                FileOutputStream(f).use { it.write(fileBytes) }
                mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(f.absolutePath)
                    prepare()
                }
                f to mp
            } catch (t: Throwable) {
                runCatching { mp?.release() }
                runCatching { f.delete() }
                throw t
            }
        }

        return withContext(Dispatchers.Main) {
            if (playbackEpoch != myEpoch) {
                runCatching { preparedPlayer.release() }
                runCatching { playableFile.delete() }
                return@withContext false
            }
            stopActiveOutputsOnly(context)
            requestSpeechAudioFocus(context)
            preparedPlayer.setOnCompletionListener {
                runCatching { it.release() }
                runCatching { playableFile.delete() }
                if (activePlayer === it) {
                    activePlayer = null
                    if (activeTrack == null) abandonSpeechAudioFocus(context)
                }
                if (playbackEpoch == myEpoch) onCompleted()
            }
            preparedPlayer.setOnErrorListener { mp, _, _ ->
                runCatching { mp.release() }
                runCatching { playableFile.delete() }
                if (activePlayer === mp) {
                    activePlayer = null
                    if (activeTrack == null) abandonSpeechAudioFocus(context)
                }
                if (playbackEpoch == myEpoch) onCompleted()
                true
            }
            try {
                activePlayer = preparedPlayer
                preparedPlayer.start()
                onAudioStarted()
                true
            } catch (t: Throwable) {
                if (activePlayer === preparedPlayer) activePlayer = null
                runCatching { preparedPlayer.release() }
                runCatching { playableFile.delete() }
                abandonSpeechAudioFocus(context)
                throw t
            }
        }
    }

    suspend fun speakText(
        context: Context,
        text: String,
        voiceGender: VoiceGender = VoiceGender.FEMALE,
        isGreatSalesMood: Boolean = false,
        onAudioStarted: () -> Unit = {},
        onCompleted: () -> Unit = {}
    ): Boolean {
        val allowed = activeAllowedGender
        if (allowed != null && allowed != voiceGender) return false

        val clean = normalizeTextForSpeech(text)
        if (clean.isBlank()) return false

        val moodKey = if (isGreatSalesMood) "happy" else "chill"
        val cacheKey = "${voiceGender.key}:$moodKey:$clean"
        val myEpoch = ++playbackEpoch
        var startedAudiblePlayback = false
        var startNotified = false
        fun notifyAudibleStarted() {
            startedAudiblePlayback = true
            if (!startNotified) {
                startNotified = true
                onAudioStarted()
            }
        }

        return try {
            val cached = synchronized(cacheLock) { audioCache[cacheKey] }
            if (cached != null) {
                if (!isSessionActive(myEpoch, voiceGender)) return false
                return if (cached.isPcmWav) {
                    playPcmBytes(context, cached.bytes, cached.pcmSampleRate, myEpoch, ::notifyAudibleStarted, onCompleted)
                } else {
                    playEncodedViaMediaPlayer(context, cached, myEpoch, ::notifyAudibleStarted, onCompleted)
                }
            }

            // Attach to active live PrefetchSession if already streaming! (Zero wasted wait, instant start)
            val activeSession = synchronized(cacheLock) { inFlightPrefetches[cacheKey] }
            var alreadyAttemptedStyledStream = false
            if (activeSession != null) {
                alreadyAttemptedStyledStream = true
                val playedFromPrefetch = withContext(Dispatchers.IO) {
                    var cursor = 0
                    var streamTrack: AudioTrack? = null
                    var sampleRate = 24_000
                    var isPcmStream = false
                    var initialized = false
                    var pendingOddByte = -1
                    var totalBytesWritten = 0
                    val fallbackAccum = ByteArrayOutputStream()
                    var detectedMime = ""

                    try {
                        withTimeout(50_000L) {
                            coroutineScope {
                                val readJob = launch {
                                    while (isSessionActive(myEpoch, voiceGender)) {
                                        var nextChunk: ByteArray? = null
                                        var sessionDone = false
                                        var sessionFailed = false
                                        synchronized(activeSession.lock) {
                                            if (cursor < activeSession.chunks.size) {
                                                nextChunk = activeSession.chunks[cursor++]
                                                if (!initialized && activeSession.detectedMime.isNotEmpty()) {
                                                    detectedMime = activeSession.detectedMime
                                                    isPcmStream = activeSession.isPcmStream
                                                    sampleRate = activeSession.sampleRate
                                                }
                                            } else {
                                                sessionDone = activeSession.finished
                                                sessionFailed = activeSession.failed
                                            }
                                        }

                                        val chunk = nextChunk
                                        if (chunk != null) {
                                            if (!initialized) {
                                                initialized = true
                                                if (isPcmStream) {
                                                    val createdTrack = createStreamingAudioTrack(sampleRate)
                                                    withContext(Dispatchers.Main) {
                                                        if (!isSessionActive(myEpoch, voiceGender)) {
                                                            runCatching { createdTrack.release() }
                                                            throw CancellationException("Superseded")
                                                        }
                                                        stopActiveOutputsOnly(context)
                                                        requestSpeechAudioFocus(context)
                                                        activeTrack = createdTrack
                                                    }
                                                    createdTrack.play()
                                                    streamTrack = createdTrack
                                                    notifyAudibleStarted()
                                                }
                                            }
                                            if (isPcmStream) {
                                                val track = streamTrack
                                                if (track != null && isSessionActive(myEpoch, voiceGender)) {
                                                    pendingOddByte = writeAlignedPcm16(track, chunk, pendingOddByte, myEpoch) { w ->
                                                        totalBytesWritten += w
                                                    }
                                                }
                                            } else {
                                                fallbackAccum.write(chunk)
                                            }
                                        } else if (sessionDone || sessionFailed) {
                                            break
                                        } else {
                                            activeSession.awaitNext()
                                        }
                                    }
                                }
                                val firstWait = launch {
                                    delay(TTS_FIRST_CHUNK_TIMEOUT_MS)
                                    if (!initialized) {
                                        readJob.cancel(CancellationException("PrefetchFirstChunkTimeout"))
                                    }
                                }
                                try {
                                    readJob.join()
                                } finally {
                                    firstWait.cancel()
                                }
                            }
                        }

                        if (isPcmStream && streamTrack != null) {
                            totalBytesWritten > 0
                        } else if (!isPcmStream && fallbackAccum.size() > 0 && isSessionActive(myEpoch, voiceGender)) {
                            val ext = if (detectedMime.contains("wav")) "wav" else "mp3"
                            val audio = CachedAudio(ext, fallbackAccum.toByteArray(), isPcmWav = false)
                            playEncodedViaMediaPlayer(context, audio, myEpoch, ::notifyAudibleStarted, onCompleted)
                        } else {
                            false
                        }
                    } finally {
                        val track = streamTrack
                        if (track != null) {
                            drainAndReleaseTrack(context, track, totalBytesWritten, sampleRate, myEpoch, onCompleted)
                        }
                    }
                }
                if (playedFromPrefetch || startedAudiblePlayback) return true
                val justCached = synchronized(cacheLock) { audioCache[cacheKey] }
                if (justCached != null && isSessionActive(myEpoch, voiceGender)) {
                    return if (justCached.isPcmWav) {
                        playPcmBytes(context, justCached.bytes, justCached.pcmSampleRate, myEpoch, ::notifyAudibleStarted, onCompleted)
                    } else {
                        playEncodedViaMediaPlayer(context, justCached, myEpoch, ::notifyAudibleStarted, onCompleted)
                    }
                }
                if (!isSessionActive(myEpoch, voiceGender)) return false
            }

            if (!isSessionActive(myEpoch, voiceGender)) return false

            // Stage 1: Direct real-time AudioTrack PCM streaming on active preferred model (skip if prefetch already tried it)
            val firstModelName = primaryModelName()
            val styledContent = ttsContentFor(clean, voiceGender, isGreatSalesMood)
            if (!alreadyAttemptedStyledStream) {
                val streamed = streamDirectTtsOnce(
                    context = context,
                    modelName = firstModelName,
                    ttsModel = modelForName(firstModelName, voiceGender),
                    promptContent = styledContent,
                    cacheKey = cacheKey,
                    voiceGender = voiceGender,
                    myEpoch = myEpoch,
                    onAudibleStarted = { notifyAudibleStarted() },
                    onCompleted = onCompleted
                )
                if (streamed || startedAudiblePlayback || !isSessionActive(myEpoch, voiceGender)) {
                    return streamed || startedAudiblePlayback
                }
            }

            // Stage 2: Resilient ordered unary failover across lite, flash, and preview TTS models
            val plainContent = plainTranscriptContentFor(clean)
            for (candidateName in activeCandidateModelNames()) {
                if (!isSessionActive(myEpoch, voiceGender)) return false
                val useStyledFirst = candidateName == TTS_FAILOVER_MODEL && !speechMetadataRejected
                val candidatePrompt = if (useStyledFirst) ttsContentFor(clean, voiceGender, isGreatSalesMood) else plainContent
                val timeout = if (candidateName == TTS_PRIMARY_MODEL) TTS_UNARY_LITE_TIMEOUT_MS else TTS_UNARY_FLASH_TIMEOUT_MS
                val ok = generateUnaryTtsOnce(
                    context = context,
                    modelName = candidateName,
                    ttsModel = modelForName(candidateName, voiceGender),
                    promptContent = candidatePrompt,
                    timeoutMs = timeout,
                    cacheKey = cacheKey,
                    voiceGender = voiceGender,
                    myEpoch = myEpoch,
                    onAudibleStarted = { notifyAudibleStarted() },
                    onCompleted = onCompleted
                )
                if (ok || startedAudiblePlayback || !isSessionActive(myEpoch, voiceGender)) {
                    return ok || startedAudiblePlayback
                }
                // If SpeechMetadata caused a 400 rejection during styled call, immediately retry plain text on same model
                if (useStyledFirst && speechMetadataRejected && candidateName !in synchronized(unsupportedModelsLock) { unsupportedModels.toSet() }) {
                    val plainRetryOk = generateUnaryTtsOnce(
                        context = context,
                        modelName = candidateName,
                        ttsModel = modelForName(candidateName, voiceGender),
                        promptContent = plainContent,
                        timeoutMs = timeout,
                        cacheKey = cacheKey,
                        voiceGender = voiceGender,
                        myEpoch = myEpoch,
                        onAudibleStarted = { notifyAudibleStarted() },
                        onCompleted = onCompleted
                    )
                    if (plainRetryOk || startedAudiblePlayback || !isSessionActive(myEpoch, voiceGender)) {
                        return plainRetryOk || startedAudiblePlayback
                    }
                }
            }
            false
        } catch (e: CancellationException) {
            if (e.message == "Superseded" || e.message == "GenderChanged") return true
            if (e.message == "FirstChunkTimeout" || e.message == "PrefetchFirstChunkTimeout") return startedAudiblePlayback
            throw e
        } catch (e: Exception) {
            Log.w(AUDIO_TAG, "Gemini cloud TTS failed (${voiceGender.key})", e)
            startedAudiblePlayback
        }
    }

    private suspend fun streamDirectTtsOnce(
        context: Context,
        modelName: String,
        ttsModel: GenerativeModel,
        promptContent: Content,
        cacheKey: String,
        voiceGender: VoiceGender,
        myEpoch: Long,
        onAudibleStarted: () -> Unit,
        onCompleted: () -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val accum = ByteArrayOutputStream()
        var detectedMime = ""
        var isPcmStream = false
        var sampleRate = 24_000
        var streamTrack: AudioTrack? = null
        var totalBytesWritten = 0
        var pendingOddByte = -1
        var started = false

        try {
            withTimeout(50_000L) {
                coroutineScope {
                    val collectJob = launch {
                        ttsModel
                            .generateContentStream(promptContent)
                            .collect { chunk ->
                                if (!isSessionActive(myEpoch, voiceGender)) throw CancellationException("Superseded")
                                val part = chunk.inlineDataParts.firstOrNull() ?: return@collect
                                val rawBytes = part.inlineData
                                if (rawBytes.isEmpty()) return@collect
                                recordModelSuccess(modelName)

                                if (detectedMime.isEmpty()) {
                                    detectedMime = part.mimeType.lowercase()
                                    if (detectedMime.contains("l16") || detectedMime.contains("pcm")) {
                                        isPcmStream = true
                                        sampleRate = parseSampleRate(detectedMime)
                                    } else if (detectedMime.contains("wav")) {
                                        val wavStart = findWavPcmStreamStart(rawBytes)
                                        if (wavStart != null && wavStart.first < rawBytes.size) {
                                            isPcmStream = true
                                            sampleRate = wavStart.second
                                        }
                                    }
                                    if (isPcmStream) {
                                        val createdTrack = createStreamingAudioTrack(sampleRate)
                                        withContext(Dispatchers.Main) {
                                            if (!isSessionActive(myEpoch, voiceGender)) {
                                                runCatching { createdTrack.release() }
                                                throw CancellationException("Superseded")
                                            }
                                            stopActiveOutputsOnly(context)
                                            requestSpeechAudioFocus(context)
                                            activeTrack = createdTrack
                                        }
                                        createdTrack.play()
                                        streamTrack = createdTrack
                                        started = true
                                        onAudibleStarted()
                                    }
                                }

                                val emitBytes = if (isPcmStream && detectedMime.contains("wav") && accum.size() == 0) {
                                    val wavStart = findWavPcmStreamStart(rawBytes)
                                    if (wavStart != null && wavStart.first < rawBytes.size) {
                                        rawBytes.copyOfRange(wavStart.first, rawBytes.size)
                                    } else rawBytes
                                } else {
                                    rawBytes
                                }

                                accum.write(emitBytes)
                                if (isPcmStream) {
                                    val track = streamTrack
                                    if (track != null && isSessionActive(myEpoch, voiceGender) && emitBytes.isNotEmpty()) {
                                        pendingOddByte = writeAlignedPcm16(track, emitBytes, pendingOddByte, myEpoch) { w ->
                                            totalBytesWritten += w
                                        }
                                    }
                                }
                            }
                    }
                    val firstChunkWatchdog = launch {
                        delay(TTS_FIRST_CHUNK_TIMEOUT_MS)
                        if (detectedMime.isEmpty()) {
                            collectJob.cancel(CancellationException("FirstChunkTimeout"))
                        }
                    }
                    try {
                        collectJob.join()
                    } finally {
                        firstChunkWatchdog.cancel()
                    }
                }
            }

            val fullBytes = accum.toByteArray()
            if (fullBytes.isEmpty()) {
                return@withContext started
            }

            val wavPcm = if (!isPcmStream) extractMonoPcm16FromWav(fullBytes) else null
            val ext = if (isPcmStream || wavPcm != null || detectedMime.contains("wav")) "wav" else "mp3"
            val entry = if (wavPcm != null) {
                CachedAudio("wav", wavPcm.first, isPcmWav = true, pcmSampleRate = wavPcm.second)
            } else {
                CachedAudio(ext, fullBytes, isPcmWav = isPcmStream, pcmSampleRate = sampleRate)
            }
            synchronized(cacheLock) { audioCache[cacheKey] = entry }

            if (isPcmStream && streamTrack != null) {
                true
            } else if (wavPcm != null) {
                started = true
                playPcmBytes(context, wavPcm.first, wavPcm.second, myEpoch, onAudibleStarted, onCompleted)
            } else {
                started = true
                playEncodedViaMediaPlayer(context, entry, myEpoch, onAudibleStarted, onCompleted)
            }
        } catch (e: CancellationException) {
            if (e.message == "Superseded" || e.message == "GenderChanged") return@withContext true
            if (e.message == "FirstChunkTimeout") return@withContext started
            throw e
        } catch (e: Exception) {
            Log.w(AUDIO_TAG, "Cloud TTS streaming failed ($modelName/${voiceGender.key})", e)
            if (isMetadataRejectedError(e)) speechMetadataRejected = true
            if (isModelUnsupportedError(e)) synchronized(unsupportedModelsLock) { unsupportedModels.add(modelName) }
            started
        } finally {
            val track = streamTrack
            if (track != null) {
                drainAndReleaseTrack(context, track, totalBytesWritten, sampleRate, myEpoch, onCompleted)
            }
        }
    }

    private suspend fun generateUnaryTtsOnce(
        context: Context,
        modelName: String,
        ttsModel: GenerativeModel,
        promptContent: Content,
        timeoutMs: Long,
        cacheKey: String,
        voiceGender: VoiceGender,
        myEpoch: Long,
        onAudibleStarted: () -> Unit,
        onCompleted: () -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            if (!isSessionActive(myEpoch, voiceGender)) return@withContext false
            val response = withTimeout(timeoutMs) {
                ttsModel.generateContent(promptContent)
            }
            if (!isSessionActive(myEpoch, voiceGender)) return@withContext false

            val audioParts = response.inlineDataParts.filter { it.inlineData.isNotEmpty() }
            if (audioParts.isEmpty()) return@withContext false
            recordModelSuccess(modelName)

            val mime = audioParts.first().mimeType.lowercase()
            val isRawPcm = mime.contains("l16") || mime.contains("pcm")
            val pcmOut = ByteArrayOutputStream()
            var detectedSampleRate = if (isRawPcm) parseSampleRate(mime) else 24_000
            var allPartsExtractedPcm = isRawPcm

            if (isRawPcm) {
                audioParts.forEach { pcmOut.write(it.inlineData) }
            } else {
                for (part in audioParts) {
                    val extracted = extractMonoPcm16FromWav(part.inlineData)
                    if (extracted != null) {
                        pcmOut.write(extracted.first)
                        detectedSampleRate = extracted.second
                        allPartsExtractedPcm = true
                    } else {
                        allPartsExtractedPcm = false
                        break
                    }
                }
            }

            if (allPartsExtractedPcm && pcmOut.size() > 0) {
                val pcmBytes = pcmOut.toByteArray()
                val entry = CachedAudio("wav", pcmBytes, isPcmWav = true, pcmSampleRate = detectedSampleRate)
                synchronized(cacheLock) { audioCache[cacheKey] = entry }
                return@withContext playPcmBytes(context, pcmBytes, detectedSampleRate, myEpoch, onAudibleStarted, onCompleted)
            }

            val firstBytes = audioParts.first().inlineData
            if (firstBytes.isEmpty()) return@withContext false
            val ext = if (mime.contains("wav")) "wav" else "mp3"
            val entry = CachedAudio(ext, firstBytes, isPcmWav = false, pcmSampleRate = 24_000)
            synchronized(cacheLock) { audioCache[cacheKey] = entry }

            playEncodedViaMediaPlayer(context, entry, myEpoch, onAudibleStarted, onCompleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(AUDIO_TAG, "Cloud TTS unary failed ($modelName/${voiceGender.key})", e)
            if (isMetadataRejectedError(e)) speechMetadataRejected = true
            if (isModelUnsupportedError(e)) synchronized(unsupportedModelsLock) { unsupportedModels.add(modelName) }
            false
        }
    }

    companion object {
        /**
         * Detects a mono PCM16 WAV header inside an initial streaming audio chunk and returns
         * `(pcmDataStartOffset, sampleRate)` even if the RIFF chunkSize field is 0 or streaming-unknown.
         */
        internal fun findWavPcmStreamStart(bytes: ByteArray): Pair<Int, Int>? {
            if (bytes.size < 44) return null
            if (
                bytes[0] != 'R'.code.toByte() ||
                bytes[1] != 'I'.code.toByte() ||
                bytes[2] != 'F'.code.toByte() ||
                bytes[3] != 'F'.code.toByte() ||
                bytes[8] != 'W'.code.toByte() ||
                bytes[9] != 'A'.code.toByte() ||
                bytes[10] != 'V'.code.toByte() ||
                bytes[11] != 'E'.code.toByte()
            ) {
                return null
            }
            var pos = 12
            var audioFormat = -1
            var channels = -1
            var sampleRate = 24_000
            var bitsPerSample = -1
            while (pos + 8 <= bytes.size) {
                val id0 = bytes[pos].toInt() and 0xFF
                val id1 = bytes[pos + 1].toInt() and 0xFF
                val id2 = bytes[pos + 2].toInt() and 0xFF
                val id3 = bytes[pos + 3].toInt() and 0xFF
                val chunkSize = ((bytes[pos + 4].toInt() and 0xFF)) or
                    ((bytes[pos + 5].toInt() and 0xFF) shl 8) or
                    ((bytes[pos + 6].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 7].toInt() and 0xFF) shl 24)
                val dataStart = pos + 8
                val isFmt = id0 == 'f'.code && id1 == 'm'.code && id2 == 't'.code && id3 == ' '.code
                val isData = id0 == 'd'.code && id1 == 'a'.code && id2 == 't'.code && id3 == 'a'.code
                if (isFmt && chunkSize >= 16 && dataStart + 16 <= bytes.size) {
                    val bb = ByteBuffer.wrap(bytes, dataStart, 16).order(ByteOrder.LITTLE_ENDIAN)
                    audioFormat = bb.short.toInt() and 0xFFFF
                    channels = bb.short.toInt() and 0xFFFF
                    sampleRate = bb.int.coerceIn(8_000, 48_000)
                    bb.int
                    bb.short
                    bitsPerSample = bb.short.toInt() and 0xFFFF
                } else if (isData) {
                    if (audioFormat != 1 || channels != 1 || bitsPerSample != 16) return null
                    return dataStart to sampleRate
                }
                if (chunkSize < 0 || dataStart > bytes.size) break
                val padded = chunkSize + (chunkSize and 1)
                pos = dataStart + padded
            }
            return null
        }

        /**
         * Parses a standard RIFF PCM16 mono WAV container into raw PCM16 bytes + sampleRate.
         * Returns null if bytes are not uncompressed mono 16-bit PCM WAV so MediaPlayer handles it.
         */
        internal fun extractMonoPcm16FromWav(bytes: ByteArray): Pair<ByteArray, Int>? {
            if (bytes.size < 44) return null
            if (
                bytes[0] != 'R'.code.toByte() ||
                bytes[1] != 'I'.code.toByte() ||
                bytes[2] != 'F'.code.toByte() ||
                bytes[3] != 'F'.code.toByte() ||
                bytes[8] != 'W'.code.toByte() ||
                bytes[9] != 'A'.code.toByte() ||
                bytes[10] != 'V'.code.toByte() ||
                bytes[11] != 'E'.code.toByte()
            ) {
                return null
            }
            var pos = 12
            var audioFormat = -1
            var channels = -1
            var sampleRate = 24_000
            var bitsPerSample = -1
            while (pos + 8 <= bytes.size) {
                val id0 = bytes[pos].toInt() and 0xFF
                val id1 = bytes[pos + 1].toInt() and 0xFF
                val id2 = bytes[pos + 2].toInt() and 0xFF
                val id3 = bytes[pos + 3].toInt() and 0xFF
                val chunkSize = ((bytes[pos + 4].toInt() and 0xFF)) or
                    ((bytes[pos + 5].toInt() and 0xFF) shl 8) or
                    ((bytes[pos + 6].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 7].toInt() and 0xFF) shl 24)
                val dataStart = pos + 8
                if (chunkSize < 0 || dataStart > bytes.size) break
                val isFmt = id0 == 'f'.code && id1 == 'm'.code && id2 == 't'.code && id3 == ' '.code
                val isData = id0 == 'd'.code && id1 == 'a'.code && id2 == 't'.code && id3 == 'a'.code
                if (isFmt && chunkSize >= 16 && dataStart + 16 <= bytes.size) {
                    val bb = ByteBuffer.wrap(bytes, dataStart, 16).order(ByteOrder.LITTLE_ENDIAN)
                    audioFormat = bb.short.toInt() and 0xFFFF
                    channels = bb.short.toInt() and 0xFFFF
                    sampleRate = bb.int.coerceIn(8_000, 48_000)
                    bb.int // byteRate
                    bb.short // blockAlign
                    bitsPerSample = bb.short.toInt() and 0xFFFF
                } else if (isData) {
                    if (audioFormat != 1 || channels != 1 || bitsPerSample != 16) return null
                    val available = (bytes.size - dataStart).coerceAtLeast(0)
                    val pcmLen = if (chunkSize == 0 || chunkSize > available) available else chunkSize
                    if (pcmLen < 2) return null
                    return bytes.copyOfRange(dataStart, dataStart + pcmLen) to sampleRate
                }
                val padded = chunkSize + (chunkSize and 1)
                pos = dataStart + padded
            }
            return null
        }

        internal fun isModelUnsupportedMessage(raw: String): Boolean {
            val msg = raw.lowercase()
            return ("not found" in msg || "404" in msg || "not supported for" in msg || "deprecated" in msg || "unknown model" in msg)
        }

        internal fun isMetadataRejectedMessage(raw: String): Boolean {
            val msg = raw.lowercase()
            return ("400" in msg || "invalid_argument" in msg || "invalid argument" in msg) &&
                ("speech" in msg || "metadata" in msg || "style" in msg || "speaker" in msg || "field" in msg)
        }

        /**
         * Selects the best Android device TTS voice name for the requested gender while allowing
         * standard unnamed Bengali engine voices (e.g. `bn-bd-x-ban-local`, `bn-BD-language`)
         * for Female mode so device TTS never falsely refuses to speak.
         */
        internal fun selectDeviceTtsVoiceName(
            voices: List<Pair<String, Boolean>>,
            gender: VoiceGender
        ): String? {
            val offline = voices.filter { !it.second }
            val maleKeywords = listOf(
                "male", "-bnm", "-bdm", "-iom", "-x-iom", "-x-bdm", "-x-bnm",
                "-x-end", "-end-", "sfm", "#male", "achird", "charon", "puck", "fenrir"
            )
            val maleManWordRegex = Regex("(^|[^a-z])man([^a-z]|$)")
            val femaleKeywords = listOf(
                "female", "-bnf", "-bdf", "-iof", "-x-iof", "-x-bdf", "-x-bnf",
                "-x-ene", "-ene-", "sfg", "#female", "woman", "aoede", "zephyr", "kore", "leda", "sulafat"
            )
            fun matchesMaleTag(lowerName: String): Boolean =
                femaleKeywords.none { it in lowerName } &&
                    (maleKeywords.any { it in lowerName } || maleManWordRegex.containsMatchIn(lowerName))

            fun findExplicit(pool: List<Pair<String, Boolean>>): String? =
                if (gender == VoiceGender.MALE) {
                    pool.firstOrNull { (name, _) -> matchesMaleTag(name.lowercase()) }?.first
                } else {
                    pool.firstOrNull { (name, _) ->
                        val n = name.lowercase()
                        femaleKeywords.any { it in n }
                    }?.first
                }
            val explicit = findExplicit(offline) ?: findExplicit(voices)
            if (explicit != null) return explicit
            if (gender == VoiceGender.FEMALE) {
                fun findNonMale(pool: List<Pair<String, Boolean>>): String? =
                    pool.firstOrNull { (name, _) -> !matchesMaleTag(name.lowercase()) }?.first
                return findNonMale(offline) ?: findNonMale(voices)
            }
            return null
        }

        fun normalizeTextForSpeech(raw: String): String {
            return raw
                .replace("৳", " টাকা ")
                .replace("%", " শতাংশ ")
                .replace("🎙️", "")
                .replace("✅", "")
                .replace("⚠️", "")
                .replace("📄", "")
                .replace(Regex("[─━═_]{2,}"), ", ")
                .replace("×", " গুন ")
                .replace("|", ", ")
                .replace("•", ", ")
                .replace(Regex("#[A-Za-z0-9\\-]+"), "")
                .replace(Regex("\\s*\\n+\\s*"), ", ")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
                .trim(',', ' ')
        }
    }
}
