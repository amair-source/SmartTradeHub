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
            BtcScannerService.start(context)
        }
    }
}
