package com.barq.speedmeter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock

data class SpeedSnapshot(
    val isRunning: Boolean,
    val rxBytesPerSec: Long,
    val txBytesPerSec: Long,
    val sessionRxBytes: Long,
    val sessionTxBytes: Long,
    val todayRxBytes: Long,
    val todayTxBytes: Long,
    val peakBytesPerSec: Long,
    val networkLabel: String,
    val rxHistory: LongArray,
    val txHistory: LongArray
)

class SpeedMonitorService : Service() {

    companion object {
        private const val CHANNEL_ID = "barq_speed_channel_v1"
        private const val NOTIF_ID = 1001
        const val ACTION_STOP = "com.barq.speedmeter.ACTION_STOP"
        const val ACTION_REFRESH_PREFS = "com.barq.speedmeter.ACTION_REFRESH_PREFS"
        const val HISTORY_SIZE = 60

        // ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE (1 << 30) for Android 14+
        private const val FGS_TYPE_SPECIAL_USE = 0x40000000

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        @Volatile
        var latestSnapshot: SpeedSnapshot? = null
            private set

        private val listeners = mutableSetOf<(SpeedSnapshot) -> Unit>()

        fun addListener(listener: (SpeedSnapshot) -> Unit) {
            synchronized(listeners) {
                listeners.add(listener)
            }
            latestSnapshot?.let { listener(it) }
        }

        fun removeListener(listener: (SpeedSnapshot) -> Unit) {
            synchronized(listeners) {
                listeners.remove(listener)
            }
        }

        private fun notifyListeners(snapshot: SpeedSnapshot) {
            latestSnapshot = snapshot
            val copy = synchronized(listeners) { listeners.toList() }
            for (cb in copy) {
                cb(snapshot)
            }
        }

        fun start(context: Context) {
            BarqPrefs.setServiceEnabled(context, true)
            val intent = Intent(context, SpeedMonitorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            BarqPrefs.setServiceEnabled(context, false)
            context.stopService(Intent(context, SpeedMonitorService::class.java))
        }

        fun notifySettingsChanged(context: Context) {
            if (isServiceRunning) {
                val intent = Intent(context, SpeedMonitorService::class.java).apply {
                    action = ACTION_REFRESH_PREFS
                }
                context.startService(intent)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var notifManager: NotificationManager
    private lateinit var connManager: ConnectivityManager
    private val iconRenderer = SpeedIconRenderer()

    private var lastRxBytes: Long = -1L
    private var lastTxBytes: Long = -1L
    private var lastTickRealtimeMs: Long = 0L

    private var sessionRxBytes: Long = 0L
    private var sessionTxBytes: Long = 0L
    private var pendingPersistRx: Long = 0L
    private var pendingPersistTx: Long = 0L
    private var tickCounter: Int = 0

    private val rxRing = LongArray(HISTORY_SIZE)
    private val txRing = LongArray(HISTORY_SIZE)
    private var historyCount = 0

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!isServiceRunning) return
            performSampleAndUpdate()
            val interval = BarqPrefs.getIntervalMs(this@SpeedMonitorService).coerceIn(500L, 5000L)
            handler.postDelayed(this, interval)
        }
    }

    override fun onCreate() {
        super.onCreate()
        notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        connManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            BarqPrefs.setServiceEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_REFRESH_PREFS && isServiceRunning) {
            handler.removeCallbacks(tickRunnable)
            handler.post(tickRunnable)
            return START_STICKY
        }

        if (!isServiceRunning) {
            isServiceRunning = true
            sessionRxBytes = 0L
            sessionTxBytes = 0L
            lastRxBytes = TrafficStats.getTotalRxBytes()
            lastTxBytes = TrafficStats.getTotalTxBytes()
            lastTickRealtimeMs = SystemClock.elapsedRealtime()

            val initialNotif = buildSpeedNotification(0L, 0L, detectNetworkLabel())
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(NOTIF_ID, initialNotif, FGS_TYPE_SPECIAL_USE)
                } else {
                    startForeground(NOTIF_ID, initialNotif)
                }
            } catch (_: Throwable) {
                startForeground(NOTIF_ID, initialNotif)
            }

            handler.removeCallbacks(tickRunnable)
            handler.post(tickRunnable)
        }

        return START_STICKY
    }

    override fun onDestroy() {
        isServiceRunning = false
        handler.removeCallbacks(tickRunnable)
        flushPendingTodayUsage()

        val (todayRx, todayTx) = BarqPrefs.getTodayUsage(this)
        notifyListeners(
            SpeedSnapshot(
                isRunning = false,
                rxBytesPerSec = 0L,
                txBytesPerSec = 0L,
                sessionRxBytes = sessionRxBytes,
                sessionTxBytes = sessionTxBytes,
                todayRxBytes = todayRx,
                todayTxBytes = todayTx,
                peakBytesPerSec = BarqPrefs.getPeakSpeed(this),
                networkLabel = detectNetworkLabel(),
                rxHistory = rxRing.copyOf(),
                txHistory = txRing.copyOf()
            )
        )
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun performSampleAndUpdate() {
        val nowMs = SystemClock.elapsedRealtime()
        val curRx = TrafficStats.getTotalRxBytes()
        val curTx = TrafficStats.getTotalTxBytes()

        var rxPerSec = 0L
        var txPerSec = 0L

        if (curRx != TrafficStats.UNSUPPORTED.toLong() &&
            curTx != TrafficStats.UNSUPPORTED.toLong() &&
            lastRxBytes >= 0L && lastTxBytes >= 0L
        ) {
            val deltaRx = (curRx - lastRxBytes).coerceAtLeast(0L)
            val deltaTx = (curTx - lastTxBytes).coerceAtLeast(0L)
            val elapsedMs = (nowMs - lastTickRealtimeMs).coerceAtLeast(100L)

            // Guard against first-tick spikes if service slept
            if (elapsedMs <= 10_000L) {
                rxPerSec = (deltaRx * 1000L) / elapsedMs
                txPerSec = (deltaTx * 1000L) / elapsedMs
                sessionRxBytes += deltaRx
                sessionTxBytes += deltaTx
                pendingPersistRx += deltaRx
                pendingPersistTx += deltaTx
            }
        }

        lastRxBytes = curRx
        lastTxBytes = curTx
        lastTickRealtimeMs = nowMs

        pushHistorySample(rxPerSec, txPerSec)

        tickCounter++
        if (tickCounter % 10 == 0) {
            flushPendingTodayUsage()
        }

        val (savedTodayRx, savedTodayTx) = BarqPrefs.getTodayUsage(this)
        val liveTodayRx = savedTodayRx + pendingPersistRx
        val liveTodayTx = savedTodayTx + pendingPersistTx
        val peak = BarqPrefs.updatePeakSpeedIfHigher(this, rxPerSec + txPerSec)
        val netLabel = detectNetworkLabel()

        val notif = buildSpeedNotification(
            rxPerSec = rxPerSec,
            txPerSec = txPerSec,
            networkLabel = netLabel,
            todayTotalBytes = liveTodayRx + liveTodayTx
        )
        notifManager.notify(NOTIF_ID, notif)

        notifyListeners(
            SpeedSnapshot(
                isRunning = true,
                rxBytesPerSec = rxPerSec,
                txBytesPerSec = txPerSec,
                sessionRxBytes = sessionRxBytes,
                sessionTxBytes = sessionTxBytes,
                todayRxBytes = liveTodayRx,
                todayTxBytes = liveTodayTx,
                peakBytesPerSec = peak,
                networkLabel = netLabel,
                rxHistory = rxRing.copyOf(),
                txHistory = txRing.copyOf()
            )
        )
    }

    private fun pushHistorySample(rx: Long, tx: Long) {
        if (historyCount < HISTORY_SIZE) {
            rxRing[historyCount] = rx
            txRing[historyCount] = tx
            historyCount++
        } else {
            System.arraycopy(rxRing, 1, rxRing, 0, HISTORY_SIZE - 1)
            System.arraycopy(txRing, 1, txRing, 0, HISTORY_SIZE - 1)
            rxRing[HISTORY_SIZE - 1] = rx
            txRing[HISTORY_SIZE - 1] = tx
        }
    }

    private fun flushPendingTodayUsage() {
        if (pendingPersistRx > 0L || pendingPersistTx > 0L) {
            BarqPrefs.addTodayUsage(this, pendingPersistRx, pendingPersistTx)
            pendingPersistRx = 0L
            pendingPersistTx = 0L
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notifManager.createNotificationChannel(channel)
        }
    }

    private fun buildSpeedNotification(
        rxPerSec: Long,
        txPerSec: Long,
        networkLabel: String,
        todayTotalBytes: Long = 0L
    ): Notification {
        val displayMode = BarqPrefs.getDisplayMode(this)
        val unitMode = BarqPrefs.getUnitMode(this)

        val smallIcon = iconRenderer.renderIcon(rxPerSec, txPerSec, displayMode, unitMode)
        val downStr = SpeedFormatter.formatSpeed(rxPerSec, unitMode).fullText
        val upStr = SpeedFormatter.formatSpeed(txPerSec, unitMode).fullText
        val todayStr = SpeedFormatter.formatBytesTotal(todayTotalBytes)

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SpeedMonitorService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopAction = Notification.Action.Builder(
            smallIcon,
            "إيقاف المؤشر",
            stopIntent
        ).build()

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle("↓ $downStr   •   ↑ $upStr")
            .setContentText("استهلاك اليوم: $todayStr  •  $networkLabel")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(stopAction)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        return builder.build()
    }

    fun detectNetworkLabel(): String {
        return try {
            val activeNet = connManager.activeNetwork ?: return "غير متصل"
            val caps = connManager.getNetworkCapabilities(activeNet) ?: return "غير متصل"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "بيانات الهاتف"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN متصل"
                else -> "متصل"
            }
        } catch (_: Throwable) {
            "متصل"
        }
    }
}
