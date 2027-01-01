package com.smarttradehub.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Backup scheduler: the foreground service is the primary scanner. If the alarm fires while
 * the service is alive it only re-arms the next alarm (no duplicate scan). If the service
 * died it restarts it (which scans immediately); if Android blocks the FGS start from the
 * background, it falls back to one direct scan.
 */
class ScanAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = BtcScanEngine.prefs(context)
                if (!prefs.getBoolean("scanner_running", false)) return@launch
                if (!prefs.getBoolean("service_alive", false)) {
                    try {
                        BtcScannerService.start(context)
                    } catch (_: Exception) {
                        BtcScanEngine.runOnce(context)
                        BtcScannerService.scheduleNextAlarm(context)
                    }
                } else {
                    BtcScannerService.scheduleNextAlarm(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
