package com.smarttradehub.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val prefs = BtcScanEngine.prefs(context)
        if (prefs.getBoolean("scanner_running", false)) {
            try {
                BtcScannerService.start(context)
            } catch (_: Exception) {
                // Fall back to the WorkManager safety net if the foreground service can't start.
                BtcScanEngine.prefs(context).edit().putBoolean("service_alive", false).apply()
            }
        }
    }
}
