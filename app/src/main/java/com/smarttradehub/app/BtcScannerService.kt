package com.smarttradehub.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BtcScannerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null
    private lateinit var prefs: SharedPreferences

    override fun onCreate() {
        super.onCreate()
        prefs = BtcScanEngine.prefs(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs.edit().putBoolean("service_alive", false).apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        prefs.edit().putBoolean("service_alive", true).apply()
        startLoop()
        return START_STICKY
    }

    override fun onDestroy() {
        loopJob?.cancel()
        updateAlive(false)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateAlive(alive: Boolean) {
        if (::prefs.isInitialized) prefs.edit().putBoolean("service_alive", alive).apply()
    }

    private fun startLoop() {
        loopJob?.cancel()
        loopJob = scope.launch {
            while (isActive) {
                val interval = intervalMinutes(applicationContext)
                BtcScanEngine.runOnce(applicationContext, Asset.entries)
                scheduleNextAlarm(applicationContext)
                refreshNotification()
                delay(interval * 60_000L)
            }
        }
    }

    private fun startInForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(FOREGROUND_ID, notification)
        }
    }

    private fun refreshNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(FOREGROUND_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this, 0, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val interval = intervalMinutes(this)
        return NotificationCompat.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("SmartTrade Hub • 24/7 scanning")
            .setContentText("BTC, Gold & EUR every ${interval}min • Not financial advice")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pending)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_SERVICE, "Scanner service", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    companion object {
        const val ACTION_STOP = "com.smarttradehub.app.action.STOP_SCAN"
        const val ALARM_ACTION = "com.smarttradehub.app.action.SCAN_ALARM"
        private const val CHANNEL_SERVICE = "btc_scanner_service"
        private const val FOREGROUND_ID = 1002
        private const val ALARM_REQUEST_CODE = 42

        fun intervalMinutes(context: Context): Int =
            BtcScanEngine.prefs(context).getInt("interval_minutes", 15).coerceIn(5, 60)

        fun start(context: Context) {
            val intent = Intent(context, BtcScannerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            scheduleNextAlarm(context)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BtcScannerService::class.java))
            cancelAlarm(context)
            BtcScanEngine.prefs(context).edit().putBoolean("service_alive", false).apply()
        }

        fun scheduleNextAlarm(context: Context) {
            val minutes = intervalMinutes(context)
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val at = System.currentTimeMillis() + minutes * 60_000L
            try {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(context))
            } catch (_: Exception) {
                alarmManager.set(AlarmManager.RTC_WAKEUP, at, alarmIntent(context))
            }
        }

        fun cancelAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.cancel(alarmIntent(context))
        }

        private fun alarmIntent(context: Context): PendingIntent {
            val intent = Intent(context, ScanAlarmReceiver::class.java).setAction(ALARM_ACTION)
            return PendingIntent.getBroadcast(
                context, ALARM_REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
