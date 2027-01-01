package com.smarttradehub.app

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

/**
 * WorkManager safety net. Does nothing while the foreground service is alive so scans are
 * not duplicated. When the service is dead it scans directly, then tries to restart the
 * service (Android 12+ may reject a background FGS start, in which case the periodic
 * worker keeps scanning on its own).
 */
class BtcScannerWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = BtcScanEngine.prefs(applicationContext)
        if (!prefs.getBoolean("scanner_running", false)) return Result.success()
        if (prefs.getBoolean("service_alive", false)) return Result.success()

        val ok = BtcScanEngine.runOnce(applicationContext, Asset.entries)
        if (prefs.getBoolean("scanner_running", false) && !prefs.getBoolean("service_alive", false)) {
            try {
                BtcScannerService.start(applicationContext)
            } catch (_: Exception) {
                // Background FGS start not allowed on Android 12+; keep scanning via WorkManager.
            }
        }
        return if (ok) Result.success() else Result.retry()
    }
}
