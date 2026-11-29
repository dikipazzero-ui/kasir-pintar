package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.text.NumberFormat
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

private val indonesiaLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()

fun formatRupiah(amount: Long): String {
    val formatter = NumberFormat.getNumberInstance(indonesiaLocale)
    return "Rp ${formatter.format(amount)}"
}

class PosFeedbackHelper(context: Context) {
    private val appContext = context.applicationContext

    fun playSuccessFeedback(soundEnabled: Boolean) {
        if (soundEnabled) {
            playTone(freqHz = 1046.5, durationMs = 110)
        }
        vibrate(longArrayOf(0, 70))
    }

    fun playWarningFeedback(soundEnabled: Boolean) {
        if (soundEnabled) {
            playTone(freqHz = 320.0, durationMs = 220)
        }
        vibrate(longArrayOf(0, 120, 60, 120))
    }

    fun playCheckoutFeedback(soundEnabled: Boolean) {
        if (soundEnabled) {
            playTone(freqHz = 1174.66, durationMs = 140)
        }
        vibrate(longArrayOf(0, 100, 50, 100))
    }

    private fun playTone(freqHz: Double, durationMs: Int) {
        thread(isDaemon = true) {
            try {
                val sampleRate = 44100
                val numSamples = (durationMs * sampleRate) / 1000
                val buffer = ShortArray(numSamples)
                for (i in 0 until numSamples) {
                    val angle = 2.0 * PI * i * freqHz / sampleRate
                    val fade = if (i > numSamples - 400) (numSamples - i) / 400.0 else 1.0
                    buffer[i] = (sin(angle) * Short.MAX_VALUE * 0.35 * fade).toInt().toShort()
                }
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(maxOf(minBuf, buffer.size * 2))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(buffer, 0, buffer.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 40L)
                track.release()
            } catch (_: Throwable) {
                // Ignore audio errors on headless/muted devices
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate(timings: LongArray) {
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() != true) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (timings.size <= 2) {
                    vibrator.vibrate(VibrationEffect.createOneShot(timings.last(), VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
                }
            } else {
                vibrator.vibrate(timings, -1)
            }
        } catch (_: Throwable) {
            // Ignore vibration errors
        }
    }
}
