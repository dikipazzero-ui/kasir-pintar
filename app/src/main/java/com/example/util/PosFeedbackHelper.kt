package com.example.util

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

    init {
        PaymentVoiceAnnouncer.warmup(appContext)
    }

    fun playSuccessFeedback(soundEnabled: Boolean) {
        if (soundEnabled) {
            playBeepSequence(
                tones = listOf(2350.0 to 95),
                fallbackTone = ToneGenerator.TONE_PROP_BEEP,
            )
        }
        vibrate(longArrayOf(0, 70))
    }

    fun playWarningFeedback(soundEnabled: Boolean) {
        if (soundEnabled) {
            playBeepSequence(
                tones = listOf(420.0 to 160, 320.0 to 180),
                fallbackTone = ToneGenerator.TONE_PROP_NACK,
            )
        }
        vibrate(longArrayOf(0, 120, 60, 120))
    }

    fun playCheckoutFeedback(soundEnabled: Boolean) {
        if (soundEnabled) {
            playBeepSequence(
                tones = listOf(1567.98 to 95, 2093.0 to 145),
                fallbackTone = ToneGenerator.TONE_PROP_ACK,
            )
        }
        vibrate(longArrayOf(0, 100, 50, 100))
    }

    fun announceIncomingPayment(channelLabel: String, totalAmount: Long, soundEnabled: Boolean) {
        PaymentVoiceAnnouncer.isVoiceEnabled = soundEnabled
        if (soundEnabled) {
            PaymentVoiceAnnouncer.announcePayment(
                context = appContext,
                channelLabel = channelLabel,
                totalAmount = totalAmount,
                delayMs = 280L,
            )
        }
    }

    private fun playBeepSequence(
        tones: List<Pair<Double, Int>>,
        fallbackTone: Int,
    ) {
        thread(isDaemon = true) {
            val playedViaTrack = runCatching {
                val sampleRate = 44100
                val gapSamples = (25 * sampleRate) / 1000
                val totalSamples = tones.sumOf { (_, ms) -> (ms * sampleRate) / 1000 } +
                    gapSamples * (tones.size - 1).coerceAtLeast(0)
                val buffer = ShortArray(totalSamples)
                var offset = 0

                tones.forEachIndexed { idx, (freqHz, durationMs) ->
                    val count = (durationMs * sampleRate) / 1000
                    val fadeSamples = (6 * sampleRate) / 1000
                    for (i in 0 until count) {
                        val env = when {
                            i < fadeSamples -> i.toDouble() / fadeSamples
                            i > count - fadeSamples -> (count - i).toDouble() / fadeSamples
                            else -> 1.0
                        }.coerceIn(0.0, 1.0)
                        val angle = 2.0 * PI * i * freqHz / sampleRate
                        buffer[offset + i] = (sin(angle) * Short.MAX_VALUE * 0.88 * env).toInt().toShort()
                    }
                    offset += count
                    if (idx < tones.lastIndex) {
                        offset += gapSamples
                    }
                }

                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(4096)

                // Route via USAGE_MEDIA so POS scanner beep remains clearly audible even if ringer is muted
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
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
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.setVolume(AudioTrack.getMaxVolume())
                track.play()
                track.write(buffer, 0, buffer.size)
                val totalMs = tones.sumOf { it.second.toLong() } + (tones.size - 1).coerceAtLeast(0) * 25L
                Thread.sleep(totalMs + 60L)
                runCatching { track.stop() }
                track.release()
                true
            }.getOrDefault(false)

            if (!playedViaTrack) {
                runCatching {
                    val generator = ToneGenerator(AudioManager.STREAM_MUSIC, 95)
                    generator.startTone(fallbackTone, 160)
                    Thread.sleep(200L)
                    generator.release()
                }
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
