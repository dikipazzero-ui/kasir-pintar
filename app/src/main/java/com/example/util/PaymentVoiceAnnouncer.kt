package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

object IndonesianNumberFormatter {
    private val units = arrayOf(
        "", "satu", "dua", "tiga", "empat", "lima",
        "enam", "tujuh", "delapan", "sembilan", "sepuluh", "sebelas",
    )

    fun amountToWords(amount: Long): String {
        if (amount <= 0L) return "nol"
        return convertPositive(amount).trim().replace(Regex("\\s+"), " ")
    }

    fun buildIncomingPaymentSpeech(channelLabel: String, totalAmount: Long): String {
        val nominalWords = amountToWords(totalAmount)
        val cleanChannel = channelLabel.trim().ifBlank { "Tunai" }
        return if (cleanChannel.equals("Tunai", ignoreCase = true)) {
            "Pembayaran tunai masuk sebesar $nominalWords rupiah"
        } else {
            "Dana masuk lewat $cleanChannel sebesar $nominalWords rupiah"
        }
    }

    private fun convertPositive(n: Long): String = when {
        n < 12L -> units[n.toInt()]
        n < 20L -> "${units[(n - 10L).toInt()]} belas"
        n < 100L -> "${units[(n / 10L).toInt()]} puluh ${convertPositive(n % 10L)}"
        n < 200L -> "seratus ${convertPositive(n - 100L)}"
        n < 1000L -> "${units[(n / 100L).toInt()]} ratus ${convertPositive(n % 100L)}"
        n < 2000L -> "seribu ${convertPositive(n - 1000L)}"
        n < 1_000_000L -> "${convertPositive(n / 1000L)} ribu ${convertPositive(n % 1000L)}"
        n < 1_000_000_000L -> "${convertPositive(n / 1_000_000L)} juta ${convertPositive(n % 1_000_000L)}"
        n < 1_000_000_000_000L -> "${convertPositive(n / 1_000_000_000L)} miliar ${convertPositive(n % 1_000_000_000L)}"
        else -> n.toString()
    }
}

object PaymentVoiceAnnouncer {
    private val lock = Any()
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private val pendingQueue = ArrayDeque<String>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var isVoiceEnabled: Boolean = true

    fun warmup(context: Context) {
        ensureTts(context.applicationContext)
    }

    fun announcePayment(
        context: Context,
        channelLabel: String,
        totalAmount: Long,
        delayMs: Long = 280L,
        forceSpeak: Boolean = false,
    ) {
        if (!forceSpeak && !isVoiceEnabled) return
        val appContext = context.applicationContext
        val speechText = IndonesianNumberFormatter.buildIncomingPaymentSpeech(channelLabel, totalAmount)
        mainHandler.postDelayed({
            speakInternal(appContext, speechText)
        }, delayMs.coerceAtLeast(0L))
    }

    private fun speakInternal(appContext: Context, speechText: String) {
        synchronized(lock) {
            ensureTts(appContext)
            val engine = tts ?: return
            if (!isInitialized) {
                if (pendingQueue.size >= 4) pendingQueue.removeFirst()
                pendingQueue.addLast(speechText)
                return
            }
            speakNow(engine, speechText)
        }
    }

    private fun ensureTts(appContext: Context) {
        if (tts != null) return
        tts = TextToSpeech(appContext) { status ->
            synchronized(lock) {
                val engine = tts ?: return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    isInitialized = false
                    pendingQueue.clear()
                    return@TextToSpeech
                }
                val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()
                val langResult = engine.setLanguage(idLocale)
                if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                    langResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    engine.setLanguage(Locale.Builder().setLanguage("id").build())
                }
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                engine.setSpeechRate(0.96f)
                engine.setPitch(1.02f)
                isInitialized = true
                while (pendingQueue.isNotEmpty()) {
                    speakNow(engine, pendingQueue.removeFirst())
                }
            }
        }
    }

    private fun speakNow(engine: TextToSpeech, speechText: String) {
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        runCatching {
            engine.speak(
                speechText,
                TextToSpeech.QUEUE_ADD,
                params,
                "kasir_pay_${System.currentTimeMillis()}",
            )
        }
    }
}
