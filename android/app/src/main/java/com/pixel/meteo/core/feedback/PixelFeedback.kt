package com.pixel.meteo.core.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class HapticStyle {
    LIGHT, MEDIUM, HEAVY
}

enum class SfxType {
    CLICK, SWITCH, REFRESH, ALERT
}

class PixelFeedback(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastSfxAtMs: Long = 0L

    private fun getVibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    fun triggerHaptic(style: HapticStyle = HapticStyle.LIGHT, enabled: Boolean) {
        if (!enabled) return
        try {
            val vibrator = getVibrator() ?: return
            if (!vibrator.hasVibrator()) return
            val ms = when (style) {
                HapticStyle.HEAVY -> 28L
                HapticStyle.MEDIUM -> 18L
                HapticStyle.LIGHT -> 10L
            }
            val amp = when (style) {
                HapticStyle.HEAVY -> 180
                HapticStyle.MEDIUM -> 120
                HapticStyle.LIGHT -> 70
            }
            vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
        } catch (_: Exception) {
            // ignore
        }
    }

    fun playSfx(type: SfxType = SfxType.CLICK, enabled: Boolean) {
        if (!enabled) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSfxAtMs < 35L) return
        lastSfxAtMs = now

        scope.launch {
            playSynthesizedTone(type)
        }
    }

    private fun playSynthesizedTone(type: SfxType) {
        val sampleRate = 22050
        val durationSec = when (type) {
            SfxType.CLICK -> 0.045
            SfxType.SWITCH -> 0.09
            SfxType.REFRESH -> 0.15
            SfxType.ALERT -> 0.16
        }
        val numSamples = (sampleRate * durationSec).toInt().coerceAtLeast(1)
        val pcm = ShortArray(numSamples)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            val env = exp(-t / (durationSec * 0.42))
            val sampleVal = when (type) {
                SfxType.SWITCH -> {
                    val freq = if (t < 0.035) 520.0 else 760.0
                    val sq = if (sin(2.0 * PI * freq * t) >= 0.0) 1.0 else -1.0
                    sq * 0.14 * env
                }
                SfxType.REFRESH -> {
                    val freq = if (t < 0.05) 587.0 else 880.0
                    val phase = (t * freq) % 1.0
                    val tri = 4.0 * kotlin.math.abs(phase - 0.5) - 1.0
                    tri * 0.22 * env
                }
                SfxType.ALERT -> {
                    val freq = if (t < 0.06) 440.0 else 330.0
                    val sq = if (sin(2.0 * PI * freq * t) >= 0.0) 1.0 else -1.0
                    sq * 0.16 * env
                }
                SfxType.CLICK -> {
                    val sq = if (sin(2.0 * PI * 680.0 * t) >= 0.0) 1.0 else -1.0
                    sq * 0.11 * env
                }
            }
            pcm[i] = (sampleVal * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }

        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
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
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((durationSec * 1000).toLong() + 30L)
        } catch (_: Exception) {
            // ignore
        } finally {
            runCatching {
                track?.stop()
                track?.release()
            }
        }
    }
}
