package com.ahmed.majra.download

import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ahmed.majra.R
import com.ahmed.majra.data.DState
import com.ahmed.majra.data.Settings
import com.ahmed.majra.engine.ErrorCode
import com.ahmed.majra.ui.MainActivity
import com.ahmed.majra.ui.UiText
import com.ahmed.majra.util.Fmt
import java.util.Locale

@SuppressLint("MissingPermission")
class Notifier(private val app: Application, private val settings: Settings) {
    private val nm = NotificationManagerCompat.from(app)

    companion object {
        const val CH_PROGRESS = "downloads"
        const val CH_RESULT = "results"
        const val SUMMARY_ID = 1
        const val NOTICE_ID = 2
        const val GROUP = "majra_downloads"
        const val ACTION_PAUSE = "com.ahmed.majra.PAUSE"
        const val ACTION_CANCEL = "com.ahmed.majra.CANCEL"
        const val ACTION_RESUME = "com.ahmed.majra.RESUME"
        const val EXTRA_ID = "id"
        fun itemId(id: Long): Int = 1000 + (id % 100000).toInt()
    }

    /** Notifications are built with the language the user picked in the app (not the phone's language). */
    private fun ctx(): Context {
        val cfg = Configuration(app.resources.configuration)
        cfg.setLocale(Locale.forLanguageTag(settings.value.language))
        return app.createConfigurationContext(cfg)
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val c = ctx()
        val m = app.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, c.getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW)
        )
        m.createNotificationChannel(
            NotificationChannel(CH_RESULT, c.getString(R.string.channel_results), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun openApp(c: Context, extraRetryId: Long = -1): PendingIntent {
        val i = Intent(c, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (extraRetryId >= 0) putExtra(MainActivity.EXTRA_RETRY_ID, extraRetryId)
        }
        return PendingIntent.getActivity(
            c, if (extraRetryId >= 0) itemId(extraRetryId) + 7 else 0, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun action(c: Context, id: Long, act: String, k: Int): PendingIntent {
        val i = Intent(c, NotificationActionReceiver::class.java).setAction(act).putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(
            c, itemId(id) * 10 + k, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // ---------------------------------------------------------------- foreground-service summary

    fun summary(running: Int, queued: Int, waitingWifi: Boolean, offline: Boolean = false): android.app.Notification {
        val c = ctx()
        val text = when {
            offline -> c.getString(R.string.notif_waiting_net)
            waitingWifi -> c.getString(R.string.notif_waiting_wifi)
            running == 0 && queued == 0 -> c.getString(R.string.notif_preparing)
            else -> c.getString(R.string.notif_summary, running, queued)
        }
        return NotificationCompat.Builder(c, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(c.getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setContentIntent(openApp(c))
            .build()
    }

    fun updateSummary(running: Int, queued: Int, waitingWifi: Boolean, offline: Boolean = false) {
        nm.notify(SUMMARY_ID, summary(running, queued, waitingWifi, offline))
    }

    // ---------------------------------------------------------------- per download

    fun progress(id: Long, title: String, state: String, percent: Int, speed: Long, eta: Long) {
        val c = ctx()
        val parts = ArrayList<String>()
        parts += UiText.state(c, state)
        if (state == DState.DOWNLOADING && percent >= 0) parts += "$percent%"
        Fmt.speed(speed).takeIf { it.isNotEmpty() }?.let { parts += it }
        Fmt.eta(eta).takeIf { it.isNotEmpty() }?.let { parts += it }
        val b = NotificationCompat.Builder(c, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(parts.joinToString(" • "))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setGroup(GROUP)
            .setContentIntent(openApp(c))
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
        // The percentage is also shown in the notification header, so it is visible without expanding it.
        if (state == DState.DOWNLOADING && percent >= 0) b.setSubText("$percent%")
        if (state != DState.SAVING) {
            b.addAction(0, c.getString(R.string.action_pause), action(c, id, ACTION_PAUSE, 1))
            b.addAction(0, c.getString(R.string.action_cancel), action(c, id, ACTION_CANCEL, 2))
        }
        nm.notify(itemId(id), b.build())
    }

    fun paused(id: Long, title: String) {
        val c = ctx()
        val n = NotificationCompat.Builder(c, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(c.getString(R.string.state_paused))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp(c))
            .addAction(0, c.getString(R.string.action_resume), action(c, id, ACTION_RESUME, 3))
            .addAction(0, c.getString(R.string.action_cancel), action(c, id, ACTION_CANCEL, 2))
            .build()
        nm.notify(itemId(id), n)
    }

    fun done(id: Long, title: String, uri: String, mime: String) {
        val c = ctx()
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(
            c, itemId(id) + 3, view, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(c.getString(R.string.notif_done_tap))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(itemId(id), n)
    }

    fun failed(id: Long, title: String, code: ErrorCode) {
        val c = ctx()
        val n = NotificationCompat.Builder(c, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(UiText.error(c, code))
            .setStyle(NotificationCompat.BigTextStyle().bigText(UiText.error(c, code) + "\n" + c.getString(R.string.notif_failed_tap)))
            .setAutoCancel(true)
            .setContentIntent(openApp(c, id))
            .build()
        nm.notify(itemId(id), n)
    }

    fun cancel(id: Long) = nm.cancel(itemId(id))

    fun startBlocked() = notice(R.string.notif_start_blocked)
    fun timeoutNotice() = notice(R.string.notif_timeout)

    private fun notice(res: Int) {
        val c = ctx()
        val n = NotificationCompat.Builder(c, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(c.getString(R.string.app_name))
            .setContentText(c.getString(res))
            .setAutoCancel(true)
            .setContentIntent(openApp(c))
            .build()
        nm.notify(NOTICE_ID, n)
    }
}
