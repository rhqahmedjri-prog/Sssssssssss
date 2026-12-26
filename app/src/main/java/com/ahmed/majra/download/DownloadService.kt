package com.ahmed.majra.download

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.ahmed.majra.MajraApp

/**
 * Foreground service (type dataSync) that keeps the process alive while the queue works.
 * It is only ever started while the app is visible or from a notification button (both are allowed on Android 12+).
 */
class DownloadService : Service() {
    private val app get() = application as MajraApp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this, Notifier.SUMMARY_ID, app.notifier.summary(0, 0, false, false),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        app.queue.service = this
        app.queue.pump()
        return START_NOT_STICKY
    }

    /** Android 15+: called when the dataSync time budget is used up. We must stop quickly. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        app.queue.onFgsTimeout()
        stopSafely()
    }

    fun stopSafely() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (ignored: Exception) { }
        stopSelf()
    }

    override fun onDestroy() {
        app.queue.onServiceDestroyed(this)
        super.onDestroy()
    }
}
