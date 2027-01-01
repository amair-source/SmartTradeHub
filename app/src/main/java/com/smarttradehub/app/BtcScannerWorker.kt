package com.smarttradehub.app

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class BtcScannerWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = BtcScanEngine.prefs(applicationContext)
        val ok = BtcScanEngine.runOnce(applicationContext, Asset.entries)
        if (prefs.getBoolean("scanner_running", false) && !prefs.getBoolean("service_alive", false)) {
            BtcScannerService.start(applicationContext)
        }
        return if (ok) Result.success() else Result.retry()
    }
}
