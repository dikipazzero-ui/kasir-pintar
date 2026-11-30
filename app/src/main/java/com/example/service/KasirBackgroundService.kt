package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.PosRepository
import com.example.model.TransactionRecord
import com.example.util.KasirNotificationHelper
import com.example.util.PaymentVoiceAnnouncer
import com.example.util.formatRupiah
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class KasirBackgroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var activeUserId: String = ""
    private var activeStoreName: String = "Kasir Pintar"
    private var seenTransactionIds = mutableSetOf<String>()
    private var initialSnapshotLoaded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                _isRunning.value = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_UPDATE_STATUS -> {
                val summary = intent.getStringExtra(EXTRA_STATUS_TEXT)
                val storeName = intent.getStringExtra(EXTRA_STORE_NAME)
                if (!storeName.isNullOrBlank()) activeStoreName = storeName
                if (!summary.isNullOrBlank()) {
                    val notification = buildForegroundNotification(summary)
                    startForeground(KasirNotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
                }
                return START_STICKY
            }

            else -> {
                val userId = intent?.getStringExtra(EXTRA_USER_ID).orEmpty()
                val storeName = intent?.getStringExtra(EXTRA_STORE_NAME)
                if (!storeName.isNullOrBlank()) activeStoreName = storeName

                KasirNotificationHelper.ensureChannels(this)
                PaymentVoiceAnnouncer.warmup(this)
                val notification = buildForegroundNotification("Sinkronisasi transaksi & notifikasi floating aktif")
                startForeground(KasirNotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
                _isRunning.value = true

                if (userId.isNotBlank() && userId != activeUserId) {
                    activeUserId = userId
                    startObservingTransactions(userId)
                }
                return START_STICKY
            }
        }
    }

    private fun startObservingTransactions(userId: String) {
        observerJob?.cancel()
        initialSnapshotLoaded = false
        seenTransactionIds.clear()

        val hasFirebase = FirebaseApp.getApps(this).isNotEmpty() ||
            runCatching { FirebaseApp.initializeApp(this) != null }.getOrDefault(false)
        if (!hasFirebase) return

        val databaseId = getString(R.string.firestore_database_id)
        val repository = PosRepository(FirebaseFirestore.getInstance(databaseId))

        observerJob = serviceScope.launch {
            repository.observeTransactions(userId)
                .catch { /* keep foreground service alive even if offline */ }
                .collect { transactions ->
                    val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    val todayTxs = transactions.filter { it.dayKey == todayKey }
                    val todayTotal = todayTxs.sumOf { it.total }
                    val summary = "Hari ini: ${todayTxs.size} transaksi • ${formatRupiah(todayTotal)}"

                    if (KasirNotificationHelper.hasNotificationPermission(this@KasirBackgroundService)) {
                        runCatching {
                            NotificationManagerCompat.from(this@KasirBackgroundService)
                                .notify(
                                    KasirNotificationHelper.FOREGROUND_NOTIFICATION_ID,
                                    buildForegroundNotification(summary),
                                )
                        }
                    }

                    if (!initialSnapshotLoaded) {
                        seenTransactionIds.addAll(transactions.map { it.id })
                        initialSnapshotLoaded = true
                    } else {
                        val newlyAdded = transactions.filter { it.id !in seenTransactionIds }
                        newlyAdded.forEach { tx ->
                            seenTransactionIds.add(tx.id)
                            if (!isAppInForeground) {
                                notifyIncomingTransaction(tx)
                            }
                        }
                    }
                }
        }
    }

    private fun notifyIncomingTransaction(tx: TransactionRecord) {
        val channel = tx.paymentChannelLabel.ifBlank { tx.paymentMethod }
        val account = if (tx.paymentAccountInfo.isNotBlank()) " (${tx.paymentAccountInfo})" else ""
        KasirNotificationHelper.showFloatingNotification(
            context = this,
            title = "Dana Masuk • $channel",
            message = "#${tx.receiptCode} sebesar ${formatRupiah(tx.total)}$account • $activeStoreName",
            notificationId = tx.receiptCode.hashCode(),
        )
        PaymentVoiceAnnouncer.announcePayment(
            context = this,
            channelLabel = channel,
            totalAmount = tx.total,
            delayMs = 150L,
        )
    }

    private fun buildForegroundNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, KasirBackgroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, KasirNotificationHelper.CHANNEL_BACKGROUND_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("$activeStoreName • Kasir Aktif")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "Buka Kasir", openPending)
            .addAction(0, "Matikan", stopPending)
            .build()
    }

    override fun onDestroy() {
        _isRunning.value = false
        observerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.example.service.ACTION_START"
        private const val ACTION_STOP = "com.example.service.ACTION_STOP"
        private const val ACTION_UPDATE_STATUS = "com.example.service.ACTION_UPDATE_STATUS"
        private const val EXTRA_USER_ID = "extra_user_id"
        private const val EXTRA_STORE_NAME = "extra_store_name"
        private const val EXTRA_STATUS_TEXT = "extra_status_text"

        @Volatile
        var isAppInForeground: Boolean = true

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context, userId: String, storeName: String) {
            if (!KasirNotificationHelper.hasNotificationPermission(context)) return
            KasirNotificationHelper.ensureChannels(context)
            val intent = Intent(context, KasirBackgroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_USER_ID, userId)
                putExtra(EXTRA_STORE_NAME, storeName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }

        fun updateStatus(context: Context, storeName: String, statusText: String) {
            if (!_isRunning.value) return
            val intent = Intent(context, KasirBackgroundService::class.java).apply {
                action = ACTION_UPDATE_STATUS
                putExtra(EXTRA_STORE_NAME, storeName)
                putExtra(EXTRA_STATUS_TEXT, statusText)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, KasirBackgroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
