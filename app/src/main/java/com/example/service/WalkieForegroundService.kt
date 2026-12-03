package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.network.BrokerConnectionState
import com.example.ui.RadioStatus
import com.example.ui.WalkieConsoleUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Foreground service keeping WalkieNet connected and playing incoming group audio
 * even after the user leaves the app or locks the screen.
 */
class WalkieForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateObserverJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            WalkieRadioRuntime.getInstance(applicationContext).disableBackgroundStandbyFromService()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val runtime = WalkieRadioRuntime.getInstance(applicationContext)
        runtime.ensureStarted()

        val initialNotification = buildNotification(runtime.uiState.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        observeRuntimeForNotification(runtime)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val runtime = WalkieRadioRuntime.getInstance(applicationContext)
        if (!runtime.shouldKeepRunningInBackground()) {
            stopForegroundCompat()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stateObserverJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun observeRuntimeForNotification(runtime: WalkieRadioRuntime) {
        if (stateObserverJob != null) return
        stateObserverJob = serviceScope.launch {
            runtime.uiState
                .map { state ->
                    NotificationSnapshot(
                        groupName = state.activeGroup?.name.orEmpty(),
                        groupCode = state.activeGroup?.channelCode.orEmpty(),
                        status = state.radioStatus,
                        connection = state.connectionState,
                        speaker = state.activeSpeakerCallsign,
                        onlineMembers = state.groupMembers.count { it.online }.coerceAtLeast(1),
                        keepAlive = state.backgroundStandbyEnabled && state.activeGroup != null
                    )
                }
                .distinctUntilChanged()
                .collect { snap ->
                    if (!snap.keepAlive) {
                        stopForegroundCompat()
                        stopSelf()
                    } else if (
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(
                            this@WalkieForegroundService,
                            android.Manifest.permission.POST_NOTIFICATIONS
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        val manager = getSystemService(NotificationManager::class.java)
                        manager?.notify(NOTIFICATION_ID, buildNotification(runtime.uiState.value))
                    }
                }
        }
    }

    private fun buildNotification(state: WalkieConsoleUiState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            101,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val turnOffIntent = Intent(this, WalkieForegroundService::class.java).apply {
            action = ACTION_TURN_OFF
        }
        val turnOffPendingIntent = PendingIntent.getService(
            this,
            102,
            turnOffIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val group = state.activeGroup
        val title = if (group != null) {
            "WalkieNet ON • ${group.name}"
        } else {
            "WalkieNet • Siaga Radio"
        }

        val onlineCount = state.groupMembers.count { it.online }.coerceAtLeast(1)
        val body = when {
            state.radioStatus == RadioStatus.RECEIVING ->
                "Menerima suara dari ${state.activeSpeakerCallsign}…"
            state.radioStatus == RadioStatus.BUSY ->
                "${state.activeSpeakerCallsign} sedang berbicara…"
            state.connectionState == BrokerConnectionState.CONNECTED && group != null ->
                "Tetap aktif di latar • Kode ${group.channelCode} • $onlineCount online"
            state.connectionState == BrokerConnectionState.CONNECTING ->
                "Menyambung ke jaringan internet…"
            else ->
                "Siaga koneksi grup di latar belakang"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_walkie)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPendingIntent)
            .addAction(
                0,
                getString(R.string.notif_action_turn_off),
                turnOffPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WalkieNet::RadioStandbyLock").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    companion object {
        private const val CHANNEL_ID = "walkienet_standby_channel"
        private const val NOTIFICATION_ID = 4091
        private const val ACTION_TURN_OFF = "com.example.action.TURN_OFF_STANDBY"

        fun start(context: Context) {
            val intent = Intent(context, WalkieForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WalkieForegroundService::class.java)
            context.stopService(intent)
        }
    }
}

private data class NotificationSnapshot(
    val groupName: String,
    val groupCode: String,
    val status: RadioStatus,
    val connection: BrokerConnectionState,
    val speaker: String,
    val onlineMembers: Int,
    val keepAlive: Boolean
)
