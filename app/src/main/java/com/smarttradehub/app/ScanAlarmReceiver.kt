package com.smarttradehub.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScanAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = BtcScanEngine.prefs(context)
                if (prefs.getBoolean("scanner_running", false)) {
                    BtcScanEngine.runOnce(context)
                    BtcScannerService.scheduleNextAlarm(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
