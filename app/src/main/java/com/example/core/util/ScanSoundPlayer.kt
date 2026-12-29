package com.example.core.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.sin

/**
 * Reliable, permission-light scan feedback helper:
 * - When ringer is NORMAL: plays a crisp, loud single "tit" beep (2200 Hz PCM tone with ToneGenerator fallback).
 * - When ringer is VIBRATE: triggers vibration only (no beep sound).
 * - When ringer is SILENT: stays silent.
 */
object ScanSoundPlayer {
    private val audioExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var lastFeedbackMs: Long = 0L

    private val beepPcm: ShortArray by lazy {
        val sampleRate = 44100
        val durationMs = 120
        val count = (sampleRate * durationMs) / 1000
        val fadeSamples = (sampleRate * 6) / 1000
        val freqHz = 2200.0
        ShortArray(count) { i ->
            val env = when {
                i < fadeSamples -> i.toFloat() / fadeSamples.toFloat()
                i > count - fadeSamples -> (count - i).toFloat() / fadeSamples.toFloat()
                else -> 1f
            }.coerceIn(0f, 1f)
            val angle = 2.0 * PI * i * freqHz / sampleRate
            (sin(angle) * env * Short.MAX_VALUE * 0.92).toInt().toShort()
        }
    }

    fun playScanFeedback(context: Context, view: View? = null) {
        val now = System.currentTimeMillis()
        if (now - lastFeedbackMs < 180L) return
        lastFeedbackMs = now

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        when (ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> {
                triggerVibration(context, view)
            }
            AudioManager.RINGER_MODE_SILENT -> {
                // Keep quiet when phone is explicitly set to Silent
            }
            else -> {
                // Normal mode: play crisp unmistakable "tit" beep
                audioExecutor.execute { playCrispBeep() }
            }
        }
    }

    fun playSuccessBeep() {
        val now = System.currentTimeMillis()
        if (now - lastFeedbackMs < 180L) return
        lastFeedbackMs = now
        audioExecutor.execute { playCrispBeep() }
    }

    private fun triggerVibration(context: Context, view: View?) {
        val vibrated = runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(90L)
                }
                true
            } else {
                false
            }
        }.getOrDefault(false)

        if (!vibrated) {
            view?.post { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
        }
    }

    private fun playCrispBeep() {
        var played = false
        var track: AudioTrack? = null
        try {
            val sampleRate = 44100
            val pcm = beepPcm
            val byteLen = pcm.size * 2
            // Ringer mode is already strictly verified as NORMAL before entering here;
            // USAGE_MEDIA ensures the beep is audible even on devices where STREAM_SYSTEM is muted.
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(byteLen)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                val written = track.write(pcm, 0, pcm.size)
                if (written > 0) {
                    track.play()
                    Thread.sleep(200L)
                    played = true
                }
            }
        } catch (_: Throwable) {
            played = false
        } finally {
            runCatching { track?.stop() }
            runCatching { track?.release() }
        }

        if (!played) {
            var toneGen: ToneGenerator? = null
            try {
                toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
                toneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 140)
                Thread.sleep(190L)
            } catch (_: Throwable) {
                // Ignore safely on devices without audio output
            } finally {
                runCatching { toneGen?.release() }
            }
        }
    }
}
